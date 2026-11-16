package dev.chysalis.client.render;

import dev.chysalis.client.ClientCompat;
import dev.chysalis.logic.ChiselRules;
import dev.chysalis.voxel.FaceMesher;
import dev.chysalis.voxel.Voxels;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Does a block really look like its shape? Replays the block's model and compares it with the block's
 * outline on the bit grid: every face of the model must be flat, axis-aligned, on the 1/16 grid and sit
 * on solid matter, and every visible side of the shape must be covered by the model.
 * A plain cube, slab or stair passes; a 3D model (altar, lantern, plant, a full-cube hitbox around a
 * smaller object) does not - and such a block would turn into something else when chiseled.
 */
public final class ModelCheck {
    public enum Result { BOX, NOT_BOX, UNKNOWN }

    private record Entry(Object model, Result result) {}

    private static final Map<BlockState, Entry> CACHE = new ConcurrentHashMap<>();
    private static final float TOL = 0.16f; // in 1/16 block units

    private ModelCheck() {}

    public static Result check(BlockState state, Level level, BlockPos pos) {
        try {
            BlockStateModel model = ClientCompat.blockModel(state);
            Entry e = CACHE.get(state);
            if (e != null && e.model() == model) return e.result();
            Result r = compute(state, model, level, pos);
            CACHE.put(state, new Entry(model, r));
            return r;
        } catch (Throwable t) {
            return Result.UNKNOWN;
        }
    }

    private static Result compute(BlockState state, BlockStateModel model, Level level, BlockPos pos) {
        byte[] solid;
        if (ChiselRules.isFull(level, pos, state)) {
            solid = new byte[Voxels.SIZE];
            java.util.Arrays.fill(solid, (byte) 1);
        } else {
            solid = ChiselRules.shapeMask(level, pos, state);
        }
        boolean[][] covered = new boolean[6][Voxels.SIZE];
        boolean[] bad = new boolean[1];
        int[] quads = new int[1];
        MutableMesh mesh = Renderer.get().mutableMesh();
        model.emitQuads(mesh.emitter(), ClientCompat.tintGetter(level), pos, state, RandomSource.create(42L), dir -> false);
        mesh.forEach(q -> {
            quads[0]++;
            if (!bad[0] && !accept(q, solid, covered)) bad[0] = true;
        });
        if (bad[0] || quads[0] == 0) return Result.NOT_BOX;
        // every visible side of the shape must be covered by a model face
        int[] c = new int[3];
        for (int i = 0; i < Voxels.SIZE; i++) {
            if (solid[i] == 0) continue;
            c[0] = Voxels.x(i); c[1] = Voxels.y(i); c[2] = Voxels.z(i);
            for (int dir = 0; dir < 6; dir++) {
                int[] n = FaceMesher.NORMALS[dir];
                int x = c[0] + n[0], y = c[1] + n[1], z = c[2] + n[2];
                boolean open = !Voxels.inside(x, y, z) || solid[Voxels.index(x, y, z)] == 0;
                if (open && !covered[dir][i]) return Result.NOT_BOX;
            }
        }
        return Result.BOX;
    }

    private static boolean accept(QuadView q, byte[] solid, boolean[][] covered) {
        float[][] p = new float[4][3];
        for (int i = 0; i < 4; i++) for (int a = 0; a < 3; a++) p[i][a] = q.posByIndex(i, a) * 16f;
        int axis = -1;
        for (int a = 0; a < 3 && axis < 0; a++) {
            boolean flat = true;
            for (int i = 1; i < 4; i++) flat &= Math.abs(p[i][a] - p[0][a]) <= TOL;
            if (flat) axis = a;
        }
        if (axis < 0) return false; // slanted face
        int plane = Math.round(p[0][axis]);
        if (Math.abs(p[0][axis] - plane) > TOL || plane < 0 || plane > 16) return false;
        int ua = FaceMesher.PLANE[axis][0], va = FaceMesher.PLANE[axis][1];
        float minU = Float.MAX_VALUE, maxU = -Float.MAX_VALUE, minV = Float.MAX_VALUE, maxV = -Float.MAX_VALUE;
        for (float[] v : p) {
            minU = Math.min(minU, v[ua]); maxU = Math.max(maxU, v[ua]);
            minV = Math.min(minV, v[va]); maxV = Math.max(maxV, v[va]);
        }
        int u0 = Math.round(minU), u1 = Math.round(maxU), v0 = Math.round(minV), v1 = Math.round(maxV);
        if (Math.abs(minU - u0) > TOL || Math.abs(maxU - u1) > TOL || Math.abs(minV - v0) > TOL || Math.abs(maxV - v1) > TOL) return false;
        if (u0 < 0 || v0 < 0 || u1 > 16 || v1 > 16) return false;
        if (u0 == u1 || v0 == v1) return true; // degenerate, draws nothing
        for (float[] v : p) { // a rectangle: every corner in a corner
            if (Math.min(Math.abs(v[ua] - u0), Math.abs(v[ua] - u1)) > TOL) return false;
            if (Math.min(Math.abs(v[va] - v0), Math.abs(v[va] - v1)) > TOL) return false;
        }
        float n = normal(p, 0, 1, 2, axis);
        if (Math.abs(n) < 1e-4f) n = normal(p, 0, 2, 3, axis);
        if (Math.abs(n) < 1e-4f) return true;
        boolean positive = n > 0;
        int cell = positive ? plane - 1 : plane; // the voxel layer this face belongs to
        if (cell < 0 || cell > 15) return false;
        int dir = axis == 1 ? (positive ? 0 : 1) : axis == 0 ? (positive ? 2 : 3) : (positive ? 4 : 5);
        int[] c = new int[3];
        c[axis] = cell;
        for (int v = v0; v < v1; v++)
            for (int u = u0; u < u1; u++) {
                c[ua] = u;
                c[va] = v;
                int i = Voxels.index(c[0], c[1], c[2]);
                if (solid[i] == 0) return false; // a face floating outside the shape
                covered[dir][i] = true;
            }
        return true;
    }

    /** Component along axis of the normal of triangle (a, b, c). */
    private static float normal(float[][] p, int a, int b, int c, int axis) {
        int i = (axis + 1) % 3, j = (axis + 2) % 3;
        return (p[b][i] - p[a][i]) * (p[c][j] - p[a][j]) - (p[b][j] - p[a][j]) * (p[c][i] - p[a][i]);
    }
}
