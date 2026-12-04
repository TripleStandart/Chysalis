package dev.chysalis.client.render;

import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.client.ClientCompat;
import dev.chysalis.voxel.FaceMesher;
import dev.chysalis.voxel.SmoothMesh;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.ref.SoftReference;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The terrain quads of one distinct chiseled or shaped block, built once per distinct shape and emitted
 * into the chunk mesh by {@link VoxelBlockModel} (the approach that took the Chisels &amp; Bits Fabric port
 * from single-digit FPS to normal: no per-frame block entity rendering, one immutable mesh per distinct
 * shape, no faces against opaque bits, block-edge faces dropped when an opaque neighbour covers them).
 *
 * <p>Quads are stored flat (struct of arrays). Tints are applied at emit time because they depend on
 * the biome at the block's position; everything else is position independent, so identical blocks share
 * one BakedShape.
 */
public final class BakedShape {
    private static final int GLASS_CUT_TINT = 0xFFD6E6FF;
    private static final Direction[] DIRS = MaterialAppearance.DIRS;

    // per quad
    private final float[] verts;    // 12 per quad (x, y, z per corner)
    private final float[] uv;       // 8 per quad
    private final int[] color;      // base colour (layer colour x glass cut tint)
    private final byte[] dir;       // FaceMesher direction (nominal face)
    private final byte[] material;  // 1-based palette index (0 = shaped block material)
    private final byte[] tint;      // tint index or -1
    private final short[] rect;     // boundary quads: u0, v0, u1, v1 in voxels (-1 = interior / not cullable)
    private final ChunkSectionLayer[] layer;
    private final int count;
    /** Materials of the palette (for tint lookups) and whether they are see-through (for neighbour culling). */
    private final List<BlockState> materials;
    /** Appearances used, to detect a resource reload (a new baked model makes them stale). */
    private final MaterialAppearance[] used;
    /** Voxels of a chiseled shape (for the shading of carved faces), null for smooth shapes. */
    private byte[] occupancy;

    private BakedShape(Builder b, List<BlockState> materials, MaterialAppearance[] used) {
        this.count = b.n;
        this.verts = java.util.Arrays.copyOf(b.pos, b.n * 12);
        this.uv = java.util.Arrays.copyOf(b.uv, b.n * 8);
        this.color = java.util.Arrays.copyOf(b.color, b.n);
        this.dir = java.util.Arrays.copyOf(b.dir, b.n);
        this.material = java.util.Arrays.copyOf(b.material, b.n);
        this.tint = java.util.Arrays.copyOf(b.tint, b.n);
        this.rect = java.util.Arrays.copyOf(b.rect, b.n * 4);
        this.layer = java.util.Arrays.copyOf(b.layer, b.n);
        this.materials = materials;
        this.used = used;
    }

    public int quadCount() {
        return count;
    }

    // ------------------------------------------------------------------------------------------------
    // Cache: one shape per distinct content, soft references so memory pressure can drop unused ones.
    // ------------------------------------------------------------------------------------------------

    private static final Map<Object, SoftReference<BakedShape>> CACHE = new ConcurrentHashMap<>();

    /** Drops every cached mesh (resource reload, settings change). */
    public static void clearCache() {
        CACHE.clear();
    }

    /** Neighbour render data (VoxelGrid) or block states in FaceMesher order, or null if no glass is involved. */
    static Object[] neighbours(VoxelGrid<BlockState> grid, BlockAndTintGetter level, BlockPos pos) {
        if (!hasSeeThrough(grid) && !TextureModes.outlines(grid)) return null;
        Object[] nb = new Object[6];
        for (int d = 0; d < 6; d++) {
            BlockPos np = pos.relative(DIRS[d]);
            Object rd = level.getBlockEntityRenderData(np);
            nb[d] = rd instanceof VoxelGrid<?> ? rd : level.getBlockState(np);
        }
        return nb;
    }

    static BakedShape of(VoxelGrid<BlockState> grid, BlockAndTintGetter level, BlockPos pos) {
        // connected glass frames depend on the neighbours: they become part of the cache key
        Object[] nb = neighbours(grid, level, pos);
        Object key = grid;
        if (nb != null) key = java.util.Arrays.asList(grid, nb[0], nb[1], nb[2], nb[3], nb[4], nb[5]);
        SoftReference<BakedShape> ref = CACHE.get(key);
        BakedShape s = ref == null ? null : ref.get();
        if (s != null && s.fresh(level, pos)) return s;
        s = buildChiseled(grid, level, pos, nb);
        if (CACHE.size() > 50_000) CACHE.clear();
        CACHE.put(key, new SoftReference<>(s));
        return s;
    }

    /** Glass-like materials depend on the neighbours (seams between blocks, connected frames). */
    private static boolean hasSeeThrough(VoxelGrid<BlockState> grid) {
        for (BlockState st : grid.palette()) if (!st.canOcclude() || MaterialAppearance.framed(st)) return true;
        return false;
    }

    /**
     * Frame continuation into a neighbouring block (connected mode): the neighbour holds the same material
     * at that voxel and the voxel's front (inside the neighbour) is open. nb = neighbour render data
     * (VoxelGrid) or block state, in FaceMesher direction order.
     */
    @SuppressWarnings("unchecked")
    static FaceMesher.Edge edge(VoxelGrid<BlockState> grid, Object[] nb) {
        if (nb == null) return null;
        boolean connect = true; // only asked for bits whose frame mode joins across blocks (TextureModes)
        return new FaceMesher.Edge() {
            @Override
            public boolean continues(int x, int y, int z, int m, int dir) {
                if (!connect) return false;
                BlockState mat = grid.palette().get(m - 1);
                Object o = nb[side(x, y, z)];
                int lx = Math.floorMod(x, 16), ly = Math.floorMod(y, 16), lz = Math.floorMod(z, 16);
                if (o instanceof VoxelGrid<?> g0) {
                    VoxelGrid<BlockState> g = (VoxelGrid<BlockState>) g0;
                    if (!mat.equals(g.material(Voxels.index(lx, ly, lz)))) return false;
                    int[] n = FaceMesher.NORMALS[dir];
                    int fx = lx + n[0], fy = ly + n[1], fz = lz + n[2];
                    return !Voxels.inside(fx, fy, fz) || g.get(Voxels.index(fx, fy, fz)) == 0;
                }
                return mat.equals(o);
            }

            @Override
            public boolean hides(int x, int y, int z, int m) {
                BlockState mat = grid.palette().get(m - 1);
                Object o = nb[side(x, y, z)];
                if (o instanceof VoxelGrid<?> g0) {
                    VoxelGrid<BlockState> g = (VoxelGrid<BlockState>) g0;
                    return mat.equals(g.material(Voxels.index(Math.floorMod(x, 16), Math.floorMod(y, 16), Math.floorMod(z, 16))));
                }
                return mat.equals(o); // a plain block of the same glass
            }
        };
    }

    private static int side(int x, int y, int z) {
        return x < 0 ? FaceMesher.WEST : x > 15 ? FaceMesher.EAST : y < 0 ? FaceMesher.DOWN : y > 15 ? FaceMesher.UP
                : z < 0 ? FaceMesher.NORTH : FaceMesher.SOUTH;
    }

    static BakedShape of(ShapedBlockEntity.Data data, BlockAndTintGetter level, BlockPos pos) {
        SoftReference<BakedShape> ref = CACHE.get(data);
        BakedShape s = ref == null ? null : ref.get();
        if (s != null && s.fresh(level, pos)) return s;
        s = buildShaped(data, level, pos);
        CACHE.put(data, new SoftReference<>(s));
        return s;
    }

    private boolean fresh(BlockAndTintGetter level, BlockPos pos) {
        for (int i = 0; i < used.length; i++) {
            if (used[i] != null && used[i] != MaterialAppearance.get(materials.get(i), level, pos)) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------
    // Building
    // ------------------------------------------------------------------------------------------------

    private static BakedShape buildChiseled(VoxelGrid<BlockState> grid, BlockAndTintGetter level, BlockPos pos, Object[] nb) {
        List<BlockState> palette = grid.palette();
        int n = palette.size();
        MaterialAppearance[] app = new MaterialAppearance[n];
        boolean[] see = new boolean[n + 1];
        boolean[] framed = new boolean[n + 1];
        int[] force = new int[n];
        MaterialAppearance[] track = new MaterialAppearance[n];
        for (int i = 0; i < n; i++) {
            app[i] = MaterialAppearance.get(palette.get(i), level, pos);
            see[i + 1] = app[i].seeThrough;
            track[i] = app[i];
            if (app[i].isEmpty()) {
                // unreadable model: plain stone texture in the block's map colour instead of an invisible block
                app[i] = MaterialAppearance.get(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), level, pos);
                track[i] = null;
                var world = net.minecraft.client.Minecraft.getInstance().level;
                force[i] = world == null ? 0xFFB0B0B0 : 0xFF000000 | palette.get(i).getMapColor(world, pos).col;
            }
        }
        boolean[] grassy = new boolean[n + 1];
        for (int i = 0; i < n; i++) {
            grassy[i + 1] = palette.get(i).hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY);
        }
        Builder b = new Builder();
        float[][] corner = new float[4][3];
        float[][] ab = new float[4][2];
        int[] modes = TextureModes.modes(grid);
        for (FaceMesher.Face f : FaceMesher.faces(grid.raw(), see, modes, edge(grid, nb))) {
            MaterialAppearance a = app[f.material() - 1];
            List<MaterialAppearance.Layer> layers = a.faces[f.dir()];
            if (layers.isEmpty()) continue;
            int axis = FaceMesher.AXIS[f.dir()];
            int ua = FaceMesher.PLANE[axis][0], va = FaceMesher.PLANE[axis][1];
            int[] nrm = FaceMesher.NORMALS[f.dir()];
            float p = f.plane() / 16f;
            float u0 = f.u0() / 16f, u1 = f.u1() / 16f, v0 = f.v0() / 16f, v1 = f.v1() / 16f;
            float[][] r = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
            float tu0 = f.tu0() / 16f, tu1 = f.tu1() / 16f, tv0 = f.tv0() / 16f, tv1 = f.tv1() / 16f;
            float[][] tex = {{tu0, tv0}, {tu1, tv0}, {tu1, tv1}, {tu0, tv1}};
            TextureModes.rotate(tex, dev.chysalis.voxel.TextureStyle.rotation(grid.style(f.material())));
            if (grassy[f.material()] && axis != 1) {
                // grass sides: the texture's green fringe follows the top of the step, not the block's top
                float lift = grassLift(grid.raw(), f, axis, nrm);
                int yk = axis == 0 ? 0 : 1; // Y is the face's u for X faces, its v for Z faces
                for (float[] t : tex) t[yk] += lift;
            }
            for (int k = 0; k < 4; k++) {
                corner[k][axis] = p;
                corner[k][ua] = r[k][0];
                corner[k][va] = r[k][1];
                ab[k][0] = tex[k][0];
                ab[k][1] = tex[k][1];
            }
            boolean flip = windingWrong(corner, nrm);
            short[] rc = f.interior() ? null : new short[]{(short) f.u0(), (short) f.v0(), (short) f.u1(), (short) f.v1()};
            for (MaterialAppearance.Layer layer : layers) {
                int color = layer.color();
                if (force[f.material() - 1] != 0) color = ChiselMesh.mul(color, force[f.material() - 1]);
                if (f.interior() && a.seeThrough) color = ChiselMesh.mul(color, GLASS_CUT_TINT);
                b.quad(corner, ab, flip, layer, color, f.dir(), f.material(), rc);
            }
        }
        BakedShape shape = new BakedShape(b, palette, track);
        shape.occupancy = grid.raw().clone();
        return shape;
    }

    /**
     * How far (in texture units) a side face of a grass-like material is moved up its texture so its top
     * edge shows the texture's top row: when the bit above the face's top edge is empty (a step's top).
     */
    static float grassLift(byte[] raw, FaceMesher.Face f, int axis, int[] nrm) {
        int top = axis == 0 ? Math.max(f.u0(), f.u1()) : Math.max(f.v0(), f.v1());
        if (top >= 16) return 0;
        int inside = (nrm[axis] > 0) ? f.plane() - 1 : f.plane();
        if (inside < 0 || inside > 15) return 0;
        int other = axis == 0 ? (f.v0() + f.v1()) / 2 : (f.u0() + f.u1()) / 2; // Z for X faces, X for Z faces
        other = Math.max(0, Math.min(15, other));
        int x = axis == 0 ? inside : other, z = axis == 0 ? other : inside;
        if (raw[dev.chysalis.voxel.Voxels.index(x, top, z)] != 0) return 0;
        return (16 - top) / 16f;
    }

    private static BakedShape buildShaped(ShapedBlockEntity.Data d, BlockAndTintGetter level, BlockPos pos) {
        SmoothMesh mesh = SmoothMesh.get(d.shape());
        Builder b = new Builder();
        MaterialAppearance app = MaterialAppearance.get(d.material(), level, pos);
        if (mesh != null) {
            float[][] corner = new float[4][];
            float[][] ab = new float[4][2];
            for (SmoothMesh.Tri t : SmoothMesh.roughened(mesh.oriented(d.turn(), d.flip()), d.rough(), d.seed())) {
                int dir = ShapedMesh.dominant(t.n());
                int axis = FaceMesher.AXIS[dir];
                int ua = FaceMesher.PLANE[axis][0], va = FaceMesher.PLANE[axis][1];
                corner[0] = t.p0();
                corner[1] = t.p1();
                corner[2] = t.p2();
                corner[3] = t.p2();
                for (int k = 0; k < 4; k++) {
                    ab[k][0] = corner[k][ua];
                    ab[k][1] = corner[k][va];
                }
                // a triangle face lies on the block boundary only if all three points do
                short[] rc = null;
                for (MaterialAppearance.Layer layer : app.faces[dir]) {
                    b.quad(corner, ab, false, layer, layer.color(), dir, 1, rc);
                }
            }
        }
        return new BakedShape(b, List.of(d.material()), new MaterialAppearance[]{app});
    }

    private static boolean windingWrong(float[][] c, int[] n) {
        float e1x = c[1][0] - c[0][0], e1y = c[1][1] - c[0][1], e1z = c[1][2] - c[0][2];
        float e2x = c[3][0] - c[0][0], e2y = c[3][1] - c[0][1], e2z = c[3][2] - c[0][2];
        float cx = e1y * e2z - e1z * e2y, cy = e1z * e2x - e1x * e2z, cz = e1x * e2y - e1y * e2x;
        return cx * n[0] + cy * n[1] + cz * n[2] < 0;
    }

    private static final class Builder {
        float[] pos = new float[12 * 64], uv = new float[8 * 64];
        int[] color = new int[64];
        byte[] dir = new byte[64], material = new byte[64], tint = new byte[64];
        short[] rect = new short[4 * 64];
        ChunkSectionLayer[] layer = new ChunkSectionLayer[64];
        int n;

        void quad(float[][] c, float[][] ab, boolean flip, MaterialAppearance.Layer l, int col, int d, int mat, short[] rc) {
            if (n == color.length) grow();
            for (int k = 0; k < 4; k++) {
                int i = flip ? (4 - k) % 4 : k;
                pos[n * 12 + k * 3] = c[i][0];
                pos[n * 12 + k * 3 + 1] = c[i][1];
                pos[n * 12 + k * 3 + 2] = c[i][2];
                uv[n * 8 + k * 2] = l.u(ab[i][0], ab[i][1]);
                uv[n * 8 + k * 2 + 1] = l.v(ab[i][0], ab[i][1]);
            }
            color[n] = col;
            dir[n] = (byte) d;
            material[n] = (byte) mat;
            tint[n] = (byte) l.tintIndex();
            if (rc == null) {
                rect[n * 4] = -1;
            } else {
                System.arraycopy(rc, 0, rect, n * 4, 4);
            }
            layer[n] = l.chunkLayer();
            n++;
        }

        void grow() {
            int m = color.length * 2;
            pos = java.util.Arrays.copyOf(pos, m * 12);
            uv = java.util.Arrays.copyOf(uv, m * 8);
            color = java.util.Arrays.copyOf(color, m);
            dir = java.util.Arrays.copyOf(dir, m);
            material = java.util.Arrays.copyOf(material, m);
            tint = java.util.Arrays.copyOf(tint, m);
            rect = java.util.Arrays.copyOf(rect, m * 4);
            layer = java.util.Arrays.copyOf(layer, m);
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Emitting
    // ------------------------------------------------------------------------------------------------

    /**
     * Emits the quads into the chunk mesh. Boundary quads are skipped when vanilla culls that side
     * (cullTest: full opaque neighbour) or when the neighbouring chiseled block's touching layer is opaque
     * under the whole quad.
     */
    void emit(QuadEmitter e, BlockAndTintGetter level, BlockPos pos, Predicate<Direction> cullTest) {
        int nm = materials.size();
        int[][] tints = new int[nm + 1][];
        Object[] neighbour = new Object[6];
        boolean[] looked = new boolean[6];
        for (int q = 0; q < count; q++) {
            int d = dir[q];
            boolean boundary = rect[q * 4] >= 0;
            if (boundary) {
                if (cullTest.test(DIRS[d])) continue;
                if (!looked[d]) {
                    looked[d] = true;
                    neighbour[d] = level.getBlockEntityRenderData(pos.relative(DIRS[d]));
                }
                if (neighbour[d] instanceof VoxelGrid<?> g && covered(g, d, q, level, pos)) continue;
            }
            int c = color[q];
            int ti = tint[q];
            if (ti >= 0) c = ChiselMesh.mul(c, tintOf(tints, material[q], ti, level, pos));
            int pb = q * 12, ub = q * 8;
            for (int k = 0; k < 4; k++) {
                float x = verts[pb + k * 3], y = verts[pb + k * 3 + 1], z = verts[pb + k * 3 + 2];
                e.pos(k, x, y, z);
                e.uv(k, uv[ub + k * 2], uv[ub + k * 2 + 1]);
                // carved faces: shadow in corners and along walls from the block's own bits (voxel AO)
                e.color(k, boundary || occupancy == null ? c : ChiselMesh.mul(c, shadow(d, x, y, z)));
            }
            e.nominalFace(DIRS[d]);
            // on the block boundary: lit from the block in front, like the faces of a normal block
            e.cullFace(boundary ? DIRS[d] : null);
            // carved (inset) faces: vanilla-style AO would sample the solid blocks beside this one and turn
            // recesses almost black; flat light from the block's own position looks like the surroundings
            e.ambientOcclusion(boundary ? net.fabricmc.fabric.api.util.TriState.DEFAULT : net.fabricmc.fabric.api.util.TriState.FALSE);
            e.tintIndex(-1);
            if (layer[q] != null) e.chunkLayer(layer[q]);
            e.emit();
        }
    }

    /** Brightness of the corner of a carved face (grey ARGB): fewer open voxels around it in front = darker. */
    private static final int[] SHADOW = {0xFFFFFFFF, 0xFFD9D9D9, 0xFFB8B8B8, 0xFF9C9C9C};

    private int shadow(int d, float x, float y, float z) {
        int axis = FaceMesher.AXIS[d];
        int ua = FaceMesher.PLANE[axis][0], va = FaceMesher.PLANE[axis][1];
        int[] p = {Math.round(x * 16), Math.round(y * 16), Math.round(z * 16)};
        int front = FaceMesher.NORMALS[d][axis] > 0 ? p[axis] : p[axis] - 1;
        if (front < 0 || front > 15) return SHADOW[0];
        int a = p[ua], b = p[va];
        int[] c = new int[3];
        c[axis] = front;
        int filled = 0;
        for (int du = -1; du <= 0; du++) {
            for (int dv = -1; dv <= 0; dv++) {
                int u = a + du, v = b + dv;
                if (u < 0 || v < 0 || u > 15 || v > 15) continue;
                c[ua] = u;
                c[va] = v;
                if (occupancy[Voxels.index(c[0], c[1], c[2])] != 0) filled++;
            }
        }
        return SHADOW[Math.min(3, filled)];
    }

    private int tintOf(int[][] tints, int mat, int ti, BlockAndTintGetter level, BlockPos pos) {
        int idx = Math.max(0, mat - 1);
        if (idx >= materials.size()) return 0xFFFFFFFF;
        int[] t = tints[idx];
        if (t == null || t.length <= ti) {
            int[] nt = new int[ti + 1];
            if (t != null) System.arraycopy(t, 0, nt, 0, t.length);
            tints[idx] = t = nt;
        }
        if (t[ti] == 0) t[ti] = ClientCompat.tint(materials.get(idx), level, pos, ti);
        return t[ti];
    }

    /** Whether the neighbour's touching voxel layer is opaque under the whole rectangle of quad q. */
    @SuppressWarnings("unchecked")
    private boolean covered(VoxelGrid<?> g0, int d, int q, BlockAndTintGetter level, BlockPos pos) {
        VoxelGrid<BlockState> g = (VoxelGrid<BlockState>) g0;
        int axis = FaceMesher.AXIS[d];
        int ua = FaceMesher.PLANE[axis][0], va = FaceMesher.PLANE[axis][1];
        int layerCoord = FaceMesher.NORMALS[d][axis] > 0 ? 0 : 15;
        int u0 = rect[q * 4], v0 = rect[q * 4 + 1], u1 = rect[q * 4 + 2], v1 = rect[q * 4 + 3];
        byte[] raw = g.raw();
        List<BlockState> pal = g.palette();
        boolean[] opaqueKnown = new boolean[pal.size() + 1], opaque = new boolean[pal.size() + 1];
        int[] c = new int[3];
        c[axis] = layerCoord;
        for (int v = v0; v < v1; v++)
            for (int u = u0; u < u1; u++) {
                c[ua] = u;
                c[va] = v;
                int m = raw[Voxels.index(c[0], c[1], c[2])] & 0xFF;
                if (m == 0) return false;
                if (!opaqueKnown[m]) {
                    opaqueKnown[m] = true;
                    opaque[m] = !MaterialAppearance.get(pal.get(m - 1), level, pos).seeThrough;
                }
                if (!opaque[m]) return false;
            }
        return true;
    }
}
