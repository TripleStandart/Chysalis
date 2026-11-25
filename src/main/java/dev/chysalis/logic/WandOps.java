package dev.chysalis.logic;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.VoxelTransforms;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Chysalis Wand: building-wand extrusion with bits. Four modes:
 * <ol>
 *   <li>BLOCKS: every block of the clicked face's connected wall (chiseled or chiselable, open in front) gets
 *       a copy of itself in front: the pattern continues.</li>
 *   <li>MIRROR: the same, each copy mirrored across the face (patterns become symmetric).</li>
 *   <li>SURFACE: the connected surface of bits facing the clicked side (across block borders) grows by one bit,
 *       each bit copying the material under it.</li>
 *   <li>THICKEN: the clicked block's whole surface on that side grows by the chisel size (in bits), into
 *       the next block if needed.</li>
 * </ol>
 * Everything is worked out first; bits are paid all or nothing (refused with a message if any are missing).
 * Bits never overwrite bits; non-chiselable blocks in the way are skipped.
 */
public final class WandOps {
    public static final int BLOCKS = 0, MIRROR = 1, SURFACE = 2, THICKEN = 3, MODES = 4;

    private WandOps() {}

    /** World voxel coordinate helpers (16 voxels per block). */
    static long key(int x, int y, int z) {
        return ((long) (x + (1 << 25)) << 38) | ((long) (y + (1 << 12)) << 25) | (long) (z + (1 << 24));
    }

    /** Lazily read grids (copies) of the area: chiseled / chiselable blocks, air as empty, others null. */
    static final class Area {
        final BlockGetter level;
        final Map<BlockPos, VoxelGrid<BlockState>> grids = new HashMap<>();
        final Set<BlockPos> solid = new HashSet<>();

        Area(BlockGetter level) {
            this.level = level;
        }

        /** Grid at bp, empty for air / replaceable, null for blocks bits can't share. */
        VoxelGrid<BlockState> grid(BlockPos bp) {
            if (solid.contains(bp)) return null;
            VoxelGrid<BlockState> g = grids.get(bp);
            if (g != null) return g;
            BlockState st = level.getBlockState(bp);
            if (st.isAir() || st.canBeReplaced() && st.getFluidState().isEmpty()) g = VoxelGrid.empty();
            else if (level instanceof net.minecraft.world.level.Level l) g = ChiselOps.read(l, bp, true);
            else if (level.getBlockEntity(bp) instanceof dev.chysalis.block.ChiseledBlockEntity c) g = c.copyGrid();
            else if (ChiselRules.whyNot(level, bp, st, true) == null) g = ChiselRules.gridOf(level, bp, st);
            else g = null;
            if (g == null) {
                solid.add(bp.immutable());
                return null;
            }
            grids.put(bp.immutable(), g);
            return g;
        }

        /** Material at world voxel (x, y, z); for a block bits can't share, its own state (counts as filled). */
        BlockState at(int x, int y, int z) {
            BlockPos bp = new BlockPos(Math.floorDiv(x, 16), Math.floorDiv(y, 16), Math.floorDiv(z, 16));
            VoxelGrid<BlockState> g = grid(bp);
            if (g == null) return level.getBlockState(bp);
            return g.material(Voxels.index(Math.floorMod(x, 16), Math.floorMod(y, 16), Math.floorMod(z, 16)));
        }
    }

    /** The result of planning: new grids per block, the bits they cost, voxels added. */
    public record Plan(Map<BlockPos, VoxelGrid<BlockState>> grids, Map<BlockState, Integer> cost, int added) {}

    /**
     * Plans a wand use (server and client preview).
     * @param size the chisel size for THICKEN (bits)
     */
    public static Plan plan(BlockGetter level, BlockPos pos, int[] voxel, Direction face, int mode, int size) {
        Area area = new Area(level);
        Map<BlockPos, VoxelGrid<BlockState>> out = new LinkedHashMap<>();
        Map<BlockState, Integer> cost = new LinkedHashMap<>();
        int added = switch (mode) {
            case BLOCKS, MIRROR -> blocks(area, pos, face, mode == MIRROR, out, cost);
            case SURFACE -> surface(area, pos, voxel, face, 1, true, out, cost);
            default -> surface(area, pos, voxel, face, Math.max(1, Math.min(16, size)), false, out, cost);
        };
        return new Plan(out, cost, added);
    }

    // ------------------------------------------------------------------ block modes

    private static int blocks(Area area, BlockPos start, Direction face, boolean mirror,
                              Map<BlockPos, VoxelGrid<BlockState>> out, Map<BlockState, Integer> cost) {
        VoxelGrid<BlockState> first = area.grid(start);
        if (first == null || first.filledCount() == 0) return 0;
        int limit = ChysalisConfig.wandMaxBlocks;
        Direction[] plane = planeDirs(face);
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        int added = 0, blocks = 0;
        BlockState kind = area.level.getBlockState(start);
        boolean chiseledWall = ChiselRules.isChiseled(kind);
        while (!queue.isEmpty() && blocks < limit) {
            BlockPos bp = queue.poll();
            // like building wands: the wall of the same kind (chiseled blocks, or blocks of the clicked type)
            BlockState here = area.level.getBlockState(bp);
            if (chiseledWall ? !ChiselRules.isChiseled(here) : here != kind) continue;
            VoxelGrid<BlockState> src = area.grid(bp);
            if (src == null || src.filledCount() == 0) continue;
            BlockPos dst = bp.relative(face);
            VoxelGrid<BlockState> target = area.grid(dst);
            if (target == null || target.filledCount() > 0) continue; // only into open space
            byte[] raw = mirror ? VoxelTransforms.mirror(src.raw(), ChiselOps.axisOf(face)) : src.raw();
            VoxelGrid<BlockState> copy = VoxelGrid.of(src.palette(), raw.clone());
            if (Natural.active()) roughen(copy);
            int[] counts = copy.counts();
            for (int m = 1; m < counts.length; m++) {
                if (counts[m] > 0) cost.merge(copy.palette().get(m - 1), counts[m], Integer::sum);
                added += counts[m];
            }
            out.put(dst.immutable(), copy);
            blocks++;
            for (Direction d : plane) {
                BlockPos n = bp.relative(d);
                if (seen.add(n.immutable())) queue.add(n.immutable());
            }
        }
        return added;
    }

    static Direction[] planeDirs(Direction face) {
        Direction[] out = new Direction[4];
        int i = 0;
        for (Direction d : Direction.values()) if (d.getAxis() != face.getAxis()) out[i++] = d;
        return out;
    }

    // ------------------------------------------------------------------ bit modes

    /**
     * Grows the surface facing {@code face}. connected: the connected exposed surface from the clicked
     * voxel (across blocks), otherwise every exposed voxel of the clicked block on that side. Each column
     * gets {@code layers} bits of the material under it.
     */
    private static int surface(Area area, BlockPos pos, int[] voxel, Direction face, int layers, boolean connected,
                               Map<BlockPos, VoxelGrid<BlockState>> out, Map<BlockState, Integer> cost) {
        int nx = face.getStepX(), ny = face.getStepY(), nz = face.getStepZ();
        int sx = pos.getX() * 16 + voxel[0], sy = pos.getY() * 16 + voxel[1], sz = pos.getZ() * 16 + voxel[2];
        if (area.at(sx, sy, sz) == null || !exposed(area, sx, sy, sz, nx, ny, nz)) return 0;
        java.util.List<int[]> cells = new java.util.ArrayList<>();
        if (connected) {
            int limit = ChysalisConfig.wandMaxBits;
            int[][] steps = planeSteps(face);
            ArrayDeque<int[]> queue = new ArrayDeque<>();
            Set<Long> seen = new HashSet<>();
            queue.add(new int[]{sx, sy, sz});
            seen.add(key(sx, sy, sz));
            while (!queue.isEmpty() && cells.size() < limit) {
                int[] c = queue.poll();
                cells.add(c);
                for (int[] s : steps) {
                    int x = c[0] + s[0], y = c[1] + s[1], z = c[2] + s[2];
                    if (!seen.add(key(x, y, z))) continue;
                    BlockState m = area.at(x, y, z);
                    if (m == null || !isBits(area, x, y, z) || !exposed(area, x, y, z, nx, ny, nz)) continue;
                    queue.add(new int[]{x, y, z});
                }
            }
        } else {
            VoxelGrid<BlockState> g = area.grid(pos);
            if (g == null) return 0;
            for (int i = 0; i < Voxels.SIZE; i++) {
                if (g.isEmpty(i)) continue;
                int x = pos.getX() * 16 + Voxels.x(i), y = pos.getY() * 16 + Voxels.y(i), z = pos.getZ() * 16 + Voxels.z(i);
                if (exposed(area, x, y, z, nx, ny, nz)) cells.add(new int[]{x, y, z});
            }
        }
        int added = 0;
        for (int[] c : cells) {
            BlockState m = area.at(c[0], c[1], c[2]);
            if (m == null) continue;
            for (int k = 1; k <= layers; k++) {
                int x = c[0] + nx * k, y = c[1] + ny * k, z = c[2] + nz * k;
                BlockPos bp = new BlockPos(Math.floorDiv(x, 16), Math.floorDiv(y, 16), Math.floorDiv(z, 16));
                VoxelGrid<BlockState> g = out.containsKey(bp) ? out.get(bp) : area.grid(bp);
                if (g == null) break; // a block bits can't share stops this column
                int idx = Voxels.index(Math.floorMod(x, 16), Math.floorMod(y, 16), Math.floorMod(z, 16));
                if (!g.isEmpty(idx)) break; // never overwrite
                if (Natural.active() && Natural.skipFlat(k == 1 ? 0.15 : 0.3)) break; // unsteady: uneven layers
                int mi = g.materialIndex(m);
                if (mi < 0) break;
                g.set(idx, mi);
                out.put(bp.immutable(), g);
                cost.merge(m, 1, Integer::sum);
                added++;
            }
        }
        return added;
    }

    /** Natural chiseling: a copy loses some voxels on its outside (the more exposed, the likelier). */
    static void roughen(VoxelGrid<BlockState> g) {
        byte[] raw = g.raw();
        java.util.List<Integer> gone = new java.util.ArrayList<>();
        for (int i = 0; i < Voxels.SIZE; i++) {
            if (raw[i] == 0) continue;
            int x = Voxels.x(i), y = Voxels.y(i), z = Voxels.z(i), open = 0;
            int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (int[] d : n) {
                int a = x + d[0], b = y + d[1], c = z + d[2];
                if (!Voxels.inside(a, b, c) || raw[Voxels.index(a, b, c)] == 0) open++;
            }
            if (open > 0 && Natural.skip(Math.min(1, open / 3.0))) gone.add(i);
        }
        // ... and a few bits set down just beside it (same material as the neighbour)
        java.util.Map<Integer, Integer> grow = new java.util.HashMap<>();
        for (int i = 0; i < Voxels.SIZE; i++) {
            if (raw[i] != 0) continue;
            int x = Voxels.x(i), y = Voxels.y(i), z = Voxels.z(i);
            int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (int[] d : n) {
                int a = x + d[0], b = y + d[1], c = z + d[2];
                if (Voxels.inside(a, b, c) && raw[Voxels.index(a, b, c)] != 0) {
                    if (Natural.skipFlat(0.08)) grow.put(i, raw[Voxels.index(a, b, c)] & 0xFF);
                    break;
                }
            }
        }
        for (int i : gone) g.set(i, 0);
        for (var e : grow.entrySet()) g.set(e.getKey(), e.getValue());
    }

    /** True if the voxel holds bits of a chiseled / chiselable block (not a foreign block). */
    private static boolean isBits(Area area, int x, int y, int z) {
        return area.grid(new BlockPos(Math.floorDiv(x, 16), Math.floorDiv(y, 16), Math.floorDiv(z, 16))) != null;
    }

    private static boolean exposed(Area area, int x, int y, int z, int nx, int ny, int nz) {
        return area.at(x + nx, y + ny, z + nz) == null;
    }

    private static int[][] planeSteps(Direction face) {
        int[][] out = new int[4][];
        int i = 0;
        for (Direction d : Direction.values()) {
            if (d.getAxis() == face.getAxis()) continue;
            out[i++] = new int[]{d.getStepX(), d.getStepY(), d.getStepZ()};
        }
        return out;
    }

    // ------------------------------------------------------------------ server

    /** Applies a wand use: all or nothing on bits. */
    public static void use(ServerPlayer player, ServerLevel level, BlockPos pos, int[] voxel, Direction face, int mode, int size) {
        Plan plan = plan(level, pos, voxel, face, mode, size);
        if (plan.added() == 0) {
            ChiselOps.flash(player, Component.translatable("chysalis.msg.wand_nothing"));
            return;
        }
        for (BlockPos bp : plan.grids().keySet()) {
            if (!level.mayInteract(player, bp) || player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(bp)) > 32 * 32) {
                ChiselOps.flash(player, Component.translatable("chysalis.msg.protected"));
                return;
            }
        }
        boolean pays = BitInventory.pays(player);
        if (pays) {
            for (var e : plan.cost().entrySet()) {
                int have = BitInventory.count(player, e.getKey());
                if (have < e.getValue()) {
                    ChiselOps.flash(player, Component.translatable("chysalis.msg.not_enough_bits", e.getValue(),
                            e.getKey().getBlock().getName(), have));
                    level.playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.VILLAGER_NO,
                            net.minecraft.sounds.SoundSource.PLAYERS, 0.4f, 1.4f);
                    return;
                }
            }
        }
        BlockState first = plan.cost().keySet().iterator().next();
        ChiselOps.commit(level, plan.grids(), first, true);
        if (pays) for (var e : plan.cost().entrySet()) BitInventory.take(player, e.getKey(), e.getValue());
    }
}
