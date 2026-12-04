package dev.chysalis.logic;

import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;

/**
 * Grass on chiseled and shaped blocks, like vanilla grass blocks (random ticks): dirt bits whose top is open
 * to the sky-ish light turn into grass bits when grass is next to them (grass bits in the same block, a grass
 * block, or grass bits / shapes in a neighbouring block); grass bits with bits on top turn back into dirt.
 * Shaped dirt / grass blocks switch material the same way. Anything that counts as grass by
 * {@link #isGrass} spreads (vanilla grass blocks and add-on blocks of grass, e.g. Ripen's terrain).
 */
public final class GrassGrowth {
    private GrassGrowth() {}

    /** How many dirt bits one random tick turns green at most (a patch, so growth is visible). */
    private static final int PATCH = 24;

    private static BlockState grass() {
        return Blocks.GRASS_BLOCK.defaultBlockState();
    }

    private static BlockState dirt() {
        return Blocks.DIRT.defaultBlockState();
    }

    public static boolean isGrass(BlockState s) {
        if (s.is(Blocks.GRASS_BLOCK)) return true;
        BlockState base = dev.chysalis.api.ChysalisApi.blockBits(s) != null
                ? dev.chysalis.api.ChysalisApi.blockBits(s).material(s) : null;
        return base != null && base.is(Blocks.GRASS_BLOCK);
    }

    private static boolean lit(ServerLevel level, BlockPos pos) {
        return Math.max(level.getMaxLocalRawBrightness(pos), level.getMaxLocalRawBrightness(pos.above())) >= 9;
    }

    /** Is there grass in a neighbouring block (3x3x3 around pos, like vanilla's spread reach)? */
    private static boolean grassNear(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if (p.equals(pos)) continue;
            BlockState s = level.getBlockState(p);
            if (isGrass(s)) return true;
            if (ChiselRules.isChiseled(s) && level.getBlockEntity(p) instanceof ChiseledBlockEntity be && be.recipe() == null) {
                if (be.gridView().palette().contains(grass())) return true;
            }
            if (level.getBlockEntity(p) instanceof ShapedBlockEntity sb && sb.data().material().is(Blocks.GRASS_BLOCK)) return true;
        }
        return false;
    }

    public static void tickChiseled(ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof ChiseledBlockEntity be) || be.recipe() != null) return;
        VoxelGrid<BlockState> view = be.gridView();
        int gi = view.palette().indexOf(grass()) + 1, di = view.palette().indexOf(dirt()) + 1;
        if (gi == 0 && di == 0) return;
        VoxelGrid<BlockState> g = view.copy();
        byte[] raw = g.raw();
        boolean changed = false;
        BlockState above = level.getBlockState(pos.above());
        boolean roofed = above.isSolidRender();
        // grass under bits (or under a full block) dies back to dirt
        if (gi > 0) {
            int dIdx = g.materialIndex(dirt());
            for (int i = 0; i < Voxels.SIZE && dIdx > 0; i++) {
                if ((raw[i] & 0xFF) != gi) continue;
                if (covered(raw, i, roofed)) {
                    raw[i] = (byte) dIdx;
                    changed = true;
                }
            }
        }
        // dirt with an open top turns green next to grass
        if (di > 0 && lit(level, pos)) {
            boolean near = gi > 0 || grassNear(level, pos);
            if (near) {
                int seed = -1;
                // a dirt bit with an open top beside grass (in this block), or any open dirt top when grass is only outside
                for (int tries = 0; tries < 64 && seed < 0; tries++) {
                    int i = random.nextInt(Voxels.SIZE);
                    if ((raw[i] & 0xFF) != di || covered(raw, i, roofed)) continue;
                    if (gi == 0 || besideGrass(raw, i, gi) || random.nextInt(8) == 0) seed = i;
                }
                if (seed >= 0) {
                    int gIdx = g.materialIndex(grass());
                    if (gIdx > 0) changed |= spread(raw, seed, di, gIdx, roofed, 4 + random.nextInt(PATCH));
                }
            }
        }
        if (changed) ChiselOps.write(level, pos, g);
    }

    public static void tickShaped(ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof ShapedBlockEntity be)) return;
        ShapedBlockEntity.Data d = be.data();
        boolean isGrass = d.material().is(Blocks.GRASS_BLOCK), isDirt = d.material().is(Blocks.DIRT);
        if (!isGrass && !isDirt) return;
        boolean roofed = level.getBlockState(pos.above()).isSolidRender();
        if (isGrass && roofed) {
            be.setData(new ShapedBlockEntity.Data(dirt(), d.shape(), d.turn(), d.flip(), d.rough(), d.seed()));
        } else if (isDirt && !roofed && lit(level, pos) && grassNear(level, pos)) {
            be.setData(new ShapedBlockEntity.Data(grass(), d.shape(), d.turn(), d.flip(), d.rough(), d.seed()));
        }
    }

    /** A bit directly above in this block, or the block above is solid and this bit is in the top layer. */
    private static boolean covered(byte[] raw, int i, boolean roofed) {
        int x = Voxels.x(i), y = Voxels.y(i), z = Voxels.z(i);
        if (y == Voxels.M) return roofed;
        return raw[Voxels.index(x, y + 1, z)] != 0;
    }

    private static boolean besideGrass(byte[] raw, int i, int gi) {
        int x = Voxels.x(i), y = Voxels.y(i), z = Voxels.z(i);
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++) {
                    int a = x + dx, b = y + dy, c = z + dz;
                    if ((dx | dy | dz) != 0 && Voxels.inside(a, b, c) && (raw[Voxels.index(a, b, c)] & 0xFF) == gi) return true;
                }
        return false;
    }

    /** Turns up to max open-topped dirt bits connected to seed (through edges and corners, up / down one) green. */
    private static boolean spread(byte[] raw, int seed, int di, int gIdx, boolean roofed, int max) {
        ArrayDeque<Integer> q = new ArrayDeque<>();
        q.add(seed);
        int n = 0;
        while (!q.isEmpty() && n < max) {
            int i = q.poll();
            if ((raw[i] & 0xFF) != di || covered(raw, i, roofed)) continue;
            raw[i] = (byte) gIdx;
            n++;
            int x = Voxels.x(i), y = Voxels.y(i), z = Voxels.z(i);
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        int a = x + dx, b = y + dy, c = z + dz;
                        if ((dx | dy | dz) != 0 && Voxels.inside(a, b, c)) q.add(Voxels.index(a, b, c));
                    }
        }
        return n > 0;
    }
}
