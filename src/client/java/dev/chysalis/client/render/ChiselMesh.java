package dev.chysalis.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.chysalis.client.ClientCompat;
import dev.chysalis.voxel.FaceMesher;
import dev.chysalis.voxel.VoxelGrid;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The render mesh of one chiseled block, built once per change (cached in the block entity) and replayed
 * every frame. Quads come from {@link FaceMesher} (culled + greedy-merged per material), textured with
 * {@link MaterialAppearance} (UV continuity), grouped by render type (cutout / translucent).
 */
public final class ChiselMesh {
    /** x, y, z, u, v, color (int bits), nx, ny, nz */
    private static final int STRIDE = 9;
    /** Faint blue on carved faces of glass-like materials, so cuts stay visible but coherent (no frames). */
    private static final int GLASS_CUT_TINT = 0xFFD6E6FF;

    public record Group(RenderType renderType, float[] data, int vertices) {
        /** Light per side (FaceLight order), chosen by each vertex's normal. */
        public void emit(PoseStack.Pose pose, VertexConsumer vc, int[] faceLight) {
            float[] d = data;
            for (int i = 0, o = 0; i < vertices; i++, o += STRIDE) {
                vc.addVertex(pose, d[o], d[o + 1], d[o + 2])
                        .setColor(Float.floatToRawIntBits(d[o + 5]))
                        .setUv(d[o + 3], d[o + 4])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(faceLight[FaceLight.dir(d[o + 6], d[o + 7], d[o + 8])])
                        .setNormal(pose, d[o + 6], d[o + 7], d[o + 8]);
            }
        }

        public void emit(PoseStack.Pose pose, VertexConsumer vc, int light) {
            float[] d = data;
            for (int i = 0, o = 0; i < vertices; i++, o += STRIDE) {
                vc.addVertex(pose, d[o], d[o + 1], d[o + 2])
                        .setColor(Float.floatToRawIntBits(d[o + 5]))
                        .setUv(d[o + 3], d[o + 4])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light)
                        .setNormal(pose, d[o + 6], d[o + 7], d[o + 8]);
            }
        }
    }

    private final List<Group> groups;

    private ChiselMesh(List<Group> groups) {
        this.groups = groups;
    }

    public List<Group> groups() {
        return groups;
    }

    public static ChiselMesh build(VoxelGrid<BlockState> grid, BlockAndTintGetter level, BlockPos pos) {
        return build(grid, level, pos, BakedShape.neighbours(grid, level, pos));
    }

    /** nb: neighbours in FaceMesher order (VoxelGrid or BlockState), for glass seams and joined frames; may be null. */
    public static ChiselMesh build(VoxelGrid<BlockState> grid, BlockAndTintGetter level, BlockPos pos, Object[] nb) {
        List<BlockState> palette = grid.palette();
        int n = palette.size();
        MaterialAppearance[] app = new MaterialAppearance[n + 1];
        boolean[] see = new boolean[n + 1];
        boolean[] framed = new boolean[n + 1];
        int[][] tints = new int[n + 1][];
        for (int i = 1; i <= n; i++) {
            app[i] = MaterialAppearance.get(palette.get(i - 1), level, pos);
            see[i] = app[i].seeThrough;
            framed[i] = see[i] && MaterialAppearance.framed(palette.get(i - 1)) && dev.chysalis.client.ClientBrush.glassFrames != 2;
        }

        Map<RenderType, Builder> builders = new LinkedHashMap<>();
        float[][] corner = new float[4][3];
        float[][] ab = new float[4][2];
        for (FaceMesher.Face f : FaceMesher.faces(grid.raw(), see, framed, BakedShape.edge(grid, nb), dev.chysalis.client.ClientBrush.glassFrames == 3)) {
            MaterialAppearance a = app[f.material()];
            List<MaterialAppearance.Layer> layers = a.faces[f.dir()];
            if (layers.isEmpty()) continue;
            int axis = FaceMesher.AXIS[f.dir()];
            int ua = FaceMesher.PLANE[axis][0], va = FaceMesher.PLANE[axis][1];
            int[] nrm = FaceMesher.NORMALS[f.dir()];
            float p = f.plane() / 16f;
            float u0 = f.u0() / 16f, u1 = f.u1() / 16f, v0 = f.v0() / 16f, v1 = f.v1() / 16f;
            float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
            float tu0 = f.tu0() / 16f, tu1 = f.tu1() / 16f, tv0 = f.tv0() / 16f, tv1 = f.tv1() / 16f;
            float[][] tex = {{tu0, tv0}, {tu1, tv0}, {tu1, tv1}, {tu0, tv1}};
            for (int k = 0; k < 4; k++) {
                corner[k][axis] = p;
                corner[k][ua] = uv[k][0];
                corner[k][va] = uv[k][1];
                ab[k][0] = tex[k][0];
                ab[k][1] = tex[k][1];
            }
            // counter-clockwise when seen from outside
            boolean flip = windingWrong(corner, nrm);
            for (MaterialAppearance.Layer layer : layers) {
                int color = mul(layer.color(), tintOf(tints, f.material(), layer.tintIndex(), palette, level, pos));
                if (f.interior() && a.seeThrough) color = mul(color, GLASS_CUT_TINT);
                Builder b = builders.computeIfAbsent(layer.renderType(), rt -> new Builder());
                for (int k = 0; k < 4; k++) {
                    int c = flip ? (4 - k) % 4 : k;
                    b.vertex(corner[c][0], corner[c][1], corner[c][2],
                            layer.u(ab[c][0], ab[c][1]), layer.v(ab[c][0], ab[c][1]), color, nrm);
                }
            }
        }
        List<Group> groups = builders.entrySet().stream()
                .map(e -> new Group(e.getKey(), e.getValue().array(), e.getValue().vertices))
                .toList();
        return new ChiselMesh(groups);
    }

    private static int tintOf(int[][] tints, int mat, int tintIndex, List<BlockState> palette,
                              BlockAndTintGetter level, BlockPos pos) {
        if (tintIndex < 0) return 0xFFFFFFFF;
        int[] t = tints[mat];
        if (t == null || t.length <= tintIndex) {
            int[] nt = new int[Math.max(tintIndex + 1, t == null ? 0 : t.length)];
            Arrays.fill(nt, 0);
            if (t != null) System.arraycopy(t, 0, nt, 0, t.length);
            tints[mat] = t = nt;
        }
        if (t[tintIndex] == 0) t[tintIndex] = ClientCompat.tint(palette.get(mat - 1), level, pos, tintIndex);
        return t[tintIndex];
    }

    private static boolean windingWrong(float[][] c, int[] n) {
        float e1x = c[1][0] - c[0][0], e1y = c[1][1] - c[0][1], e1z = c[1][2] - c[0][2];
        float e2x = c[3][0] - c[0][0], e2y = c[3][1] - c[0][1], e2z = c[3][2] - c[0][2];
        float cx = e1y * e2z - e1z * e2y, cy = e1z * e2x - e1x * e2z, cz = e1x * e2y - e1y * e2x;
        return cx * n[0] + cy * n[1] + cz * n[2] < 0;
    }

    static int mul(int a, int b) {
        int al = ((a >>> 24) * (b >>> 24)) / 255;
        int r = (((a >> 16) & 0xFF) * ((b >> 16) & 0xFF)) / 255;
        int g = (((a >> 8) & 0xFF) * ((b >> 8) & 0xFF)) / 255;
        int bl = ((a & 0xFF) * (b & 0xFF)) / 255;
        return al << 24 | r << 16 | g << 8 | bl;
    }

    private static final class Builder {
        private float[] a = new float[STRIDE * 64];
        private int n;
        int vertices;

        void vertex(float x, float y, float z, float u, float v, int color, int[] nrm) {
            if (n + STRIDE > a.length) a = Arrays.copyOf(a, a.length * 2);
            a[n++] = x; a[n++] = y; a[n++] = z;
            a[n++] = u; a[n++] = v;
            a[n++] = Float.intBitsToFloat(color);
            a[n++] = nrm[0]; a[n++] = nrm[1]; a[n++] = nrm[2];
            vertices++;
        }

        float[] array() { return Arrays.copyOf(a, n); }
    }
}
