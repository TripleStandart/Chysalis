package dev.chysalis.logic;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Wrench on a box of blocks (or one block): slide the bits by any number of voxels, turn or mirror the
 * whole box. The box is read as one volume (air, chiseled blocks, plain or partial chiselable blocks),
 * changed, and written back block by block (only blocks whose content changed). Bits never leave the box
 * and nothing is created or destroyed, so it costs nothing.
 */
public final class RegionOps {
    private RegionOps() {}

    /** The box as one volume of material ids (0 = empty). */
    record Volume(BlockPos min, int bx, int by, int bz, int[] v, List<BlockState> mats, VoxelGrid<BlockState>[] before) {
        int sx() { return bx * 16; }
        int sy() { return by * 16; }
        int sz() { return bz * 16; }
        int idx(int x, int y, int z) { return x + sx() * (y + sy() * z); }
    }

    static BlockPos min(BlockPos a, BlockPos b) {
        return new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
    }

    static BlockPos max(BlockPos a, BlockPos b) {
        return new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
    }

    /** Reads the box, or tells the player why not and returns null. */
    @SuppressWarnings("unchecked")
    static Volume read(ServerPlayer player, ServerLevel level, BlockPos a, BlockPos b) {
        BlockPos lo = min(a, b), hi = max(a, b);
        int bx = hi.getX() - lo.getX() + 1, by = hi.getY() - lo.getY() + 1, bz = hi.getZ() - lo.getZ() + 1;
        int lim = ChysalisConfig.wrenchMaxBlocks;
        if (bx > lim || by > lim || bz > lim) {
            ChiselOps.flash(player, Component.translatable("chysalis.msg.region_too_big", lim));
            return null;
        }
        List<BlockState> mats = new ArrayList<>();
        int[] v = new int[bx * by * bz * 4096];
        VoxelGrid<BlockState>[] before = new VoxelGrid[bx * by * bz];
        Volume vol = new Volume(lo, bx, by, bz, v, mats, before);
        for (int k = 0; k < bz; k++) for (int j = 0; j < by; j++) for (int i = 0; i < bx; i++) {
            BlockPos p = lo.offset(i, j, k);
            if (!level.mayInteract(player, p)) {
                ChiselOps.flash(player, Component.translatable("chysalis.msg.protected"));
                return null;
            }
            BlockState st = level.getBlockState(p);
            VoxelGrid<BlockState> g;
            if (st.isAir()) {
                g = VoxelGrid.empty();
            } else {
                g = ChiselOps.read(level, p, true);
                if (g == null) {
                    if (st.canBeReplaced() && st.getFluidState().isEmpty()) {
                        g = null; // grass, snow layers ...: count as empty, only replaced if bits move in
                    } else {
                        ChiselOps.flash(player, Component.translatable("chysalis.msg.region_blocked", st.getBlock().getName()));
                        return null;
                    }
                }
            }
            before[i + bx * (j + by * k)] = g;
            if (g == null) continue;
            byte[] raw = g.raw();
            int[] map = new int[g.palette().size() + 1];
            for (int m = 0; m < g.palette().size(); m++) {
                int id = mats.indexOf(g.palette().get(m));
                if (id < 0) {
                    mats.add(g.palette().get(m));
                    id = mats.size() - 1;
                }
                map[m + 1] = id + 1;
            }
            for (int n = 0; n < Voxels.SIZE; n++) {
                int m = raw[n] & 0xFF;
                if (m != 0) v[vol.idx(i * 16 + Voxels.x(n), j * 16 + Voxels.y(n), k * 16 + Voxels.z(n))] = map[m];
            }
        }
        return vol;
    }

    /** Writes the changed volume back (only blocks whose voxels changed). */
    static void write(ServerLevel level, Volume vol, int[] nv) {
        for (int k = 0; k < vol.bz(); k++) for (int j = 0; j < vol.by(); j++) for (int i = 0; i < vol.bx(); i++) {
            VoxelGrid<BlockState> g = VoxelGrid.empty();
            for (int n = 0; n < Voxels.SIZE; n++) {
                int m = nv[vol.idx(i * 16 + Voxels.x(n), j * 16 + Voxels.y(n), k * 16 + Voxels.z(n))];
                if (m != 0) g.set(n, g.materialIndex(vol.mats().get(m - 1)));
            }
            VoxelGrid<BlockState> old = vol.before()[i + vol.bx() * (j + vol.by() * k)];
            if (same(old, g)) continue;
            if (old == null && g.filledCount() == 0) continue; // untouched grass stays
            ChiselOps.write(level, vol.min().offset(i, j, k), g);
        }
    }

    private static boolean same(VoxelGrid<BlockState> a, VoxelGrid<BlockState> b) {
        if (a == null) return b.filledCount() == 0;
        for (int n = 0; n < Voxels.SIZE; n++) {
            int ma = a.raw()[n] & 0xFF, mb = b.raw()[n] & 0xFF;
            BlockState sa = ma == 0 ? null : a.palette().get(ma - 1), sb = mb == 0 ? null : b.palette().get(mb - 1);
            if (sa != sb) return false;
        }
        return true;
    }

    /** Slides every bit in the box by (dx, dy, dz) voxels. Refused if any bit would leave the box. */
    public static boolean move(ServerPlayer player, ServerLevel level, BlockPos a, BlockPos b, int dx, int dy, int dz) {
        Volume vol = read(player, level, a, b);
        if (vol == null) return false;
        int sx = vol.sx(), sy = vol.sy(), sz = vol.sz();
        int[] nv = new int[vol.v().length];
        boolean any = false;
        for (int z = 0; z < sz; z++) for (int y = 0; y < sy; y++) for (int x = 0; x < sx; x++) {
            int m = vol.v()[vol.idx(x, y, z)];
            if (m == 0) continue;
            any = true;
            int nx = x + dx, ny = y + dy, nz = z + dz;
            if (nx < 0 || ny < 0 || nz < 0 || nx >= sx || ny >= sy || nz >= sz) {
                ChiselOps.flash(player, Component.translatable(a.equals(b) ? "chysalis.msg.move_edge_block" : "chysalis.msg.move_edge"));
                return false;
            }
            nv[vol.idx(nx, ny, nz)] = m;
        }
        if (!any) return false;
        write(level, vol, nv);
        ChiselOps.sound(level, a, vol.mats().get(0), true);
        return true;
    }

    /**
     * Turns the box a quarter (times 1 / 3) around an axis, or mirrors it (times 0, mirror true). A turn
     * needs the box to be square across the axis.
     */
    public static boolean turn(ServerPlayer player, ServerLevel level, BlockPos a, BlockPos b, int axis, int times, boolean mirror) {
        Volume vol = read(player, level, a, b);
        if (vol == null) return false;
        int sx = vol.sx(), sy = vol.sy(), sz = vol.sz();
        if (!mirror) {
            boolean square = switch (axis) {
                case Voxels.AXIS_X -> sy == sz;
                case Voxels.AXIS_Y -> sx == sz;
                default -> sx == sy;
            };
            if (!square) {
                ChiselOps.flash(player, Component.translatable("chysalis.msg.turn_square"));
                return false;
            }
        }
        int[] cur = vol.v();
        int turns = mirror ? 1 : Math.floorMod(times, 4);
        for (int t = 0; t < turns; t++) {
            int[] nv = new int[cur.length];
            for (int z = 0; z < sz; z++) for (int y = 0; y < sy; y++) for (int x = 0; x < sx; x++) {
                int m = cur[vol.idx(x, y, z)];
                if (m == 0) continue;
                int nx = x, ny = y, nz = z;
                if (mirror) {
                    if (axis == Voxels.AXIS_X) nx = sx - 1 - x;
                    else if (axis == Voxels.AXIS_Y) ny = sy - 1 - y;
                    else nz = sz - 1 - z;
                } else if (axis == Voxels.AXIS_X) { // same senses as the single-block wrench
                    ny = z;
                    nz = sy - 1 - y;
                } else if (axis == Voxels.AXIS_Y) {
                    nx = z;
                    nz = sx - 1 - x;
                } else {
                    nx = y;
                    ny = sx - 1 - x;
                }
                nv[vol.idx(nx, ny, nz)] = m;
            }
            cur = nv;
        }
        write(level, vol, cur);
        if (!vol.mats().isEmpty()) ChiselOps.sound(level, a, vol.mats().get(0), true);
        return true;
    }
}
