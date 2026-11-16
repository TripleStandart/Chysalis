package dev.chysalis.client.render;

import dev.chysalis.beam.Beam;
import dev.chysalis.client.ClientCompat;
import dev.chysalis.voxel.BeamMath;
import dev.chysalis.voxel.Orientations;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The beams of the current level as last sent by the server, plus their cached meshes.
 * Meshes are built relative to the beam start A (floats stay precise far from the origin).
 */
public final class ClientBeams {
    private static volatile List<Beam> beams = List.of();
    private static final Map<Beam, List<ChiselMesh.Group>> MESHES = new HashMap<>();

    private ClientBeams() {}

    public static void set(List<Beam> list) {
        beams = List.copyOf(list);
        synchronized (MESHES) {
            MESHES.keySet().retainAll(beams);
        }
    }

    public static List<Beam> all() {
        return beams;
    }

    public static void clear() {
        set(List.of());
    }

    static List<ChiselMesh.Group> mesh(Beam b, BlockAndTintGetter level) {
        synchronized (MESHES) {
            return MESHES.computeIfAbsent(b, k -> build(k.geom(), k.width(), k.material(), k.orient(), k.mirror(), k.length(),
                    level, 0xFFFFFFFF, null));
        }
    }

    /** Packed light at a position (sky << 20 | block << 4). */
    static int light(BlockAndTintGetter level, BlockPos pos) {
        int sky = level.getBrightness(LightLayer.SKY, pos), block = level.getBrightness(LightLayer.BLOCK, pos);
        return sky << 20 | block << 4;
    }

    /**
     * Beam mesh relative to A. Side faces show a W-wide strip of the material face texture repeating
     * every block along the beam; end caps show a W x W piece. orient picks source faces and quarter
     * turns (Orientations); mirror flips the strips along the beam. forcedType overrides the render type
     * (translucent ghost) and color multiplies every vertex.
     */
    static List<ChiselMesh.Group> build(BeamMath.Geom g, int width, BlockState mat, int orient, boolean mirror, int lengthBits,
                                        BlockAndTintGetter level, int color,
                                        net.minecraft.client.renderer.rendertype.RenderType forcedType) {
        MeshBuilder out = new MeshBuilder();
        if (g == null) return out.build();
        MaterialAppearance app = MaterialAppearance.get(mat, level, BlockPos.containing(g.ax(), g.ay(), g.az()));
        Orientations.Table table = Orientations.get(orient);
        double[] d = g.d(), u = g.u(), v = g.v();
        double h = g.half();
        double len = g.length();
        float tw = width / 16f / 2f;
        // local face frames: normal, across, along (FaceMesher order in the d/u/v frame: Y = d, X = u, Z = v)
        double[][] normals = {d, neg(d), u, neg(u), v, neg(v)};
        for (int f = 0; f < 6; f++) {
            int src = table.src()[f];
            int turns = table.turns()[f];
            List<MaterialAppearance.Layer> layers = app.faces[src];
            if (layers.isEmpty()) continue;
            double[] n = normals[f];
            if (f < 2) {
                double s = f == 0 ? len : 0;
                double[][] corners = new double[4][];
                double[][] ab = new double[4][];
                int k = 0;
                for (int[] c : new int[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) {
                    corners[k] = add(scale(d, s), add(scale(u, c[0] * h), scale(v, c[1] * h)));
                    ab[k] = rot(0.5 + c[0] * tw, 0.5 + c[1] * tw, turns, false);
                    k++;
                }
                quad(out, corners, ab, n, layers, color, forcedType, mat, level, g);
            } else {
                double[] across = f < 4 ? v : u;
                double[] off = scale(n, h);
                int segs = (int) Math.ceil(len - 1e-6);
                for (int sg = 0; sg < segs; sg++) {
                    double s0 = sg, s1 = Math.min(len, sg + 1);
                    double[][] corners = {
                            add(off, add(scale(d, s0), scale(across, -h))),
                            add(off, add(scale(d, s0), scale(across, h))),
                            add(off, add(scale(d, s1), scale(across, h))),
                            add(off, add(scale(d, s1), scale(across, -h)))};
                    double b0 = 0, b1 = s1 - s0;
                    double[][] ab = {
                            rot(0.5 - tw, b0, turns, mirror), rot(0.5 + tw, b0, turns, mirror),
                            rot(0.5 + tw, b1, turns, mirror), rot(0.5 - tw, b1, turns, mirror)};
                    quad(out, corners, ab, n, layers, color, forcedType, mat, level, g);
                }
            }
        }
        return out.build();
    }

    private static void quad(MeshBuilder out, double[][] c, double[][] ab, double[] n, List<MaterialAppearance.Layer> layers,
                             int color, net.minecraft.client.renderer.rendertype.RenderType forcedType, BlockState mat,
                             BlockAndTintGetter level, BeamMath.Geom g) {
        // counter-clockwise seen from outside
        double[] e1 = sub(c[1], c[0]), e2 = sub(c[3], c[0]);
        double[] cr = {e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0]};
        boolean flip = cr[0] * n[0] + cr[1] * n[1] + cr[2] * n[2] < 0;
        BlockPos at = BlockPos.containing(g.ax(), g.ay(), g.az());
        for (MaterialAppearance.Layer layer : layers) {
            int tint = layer.tintIndex() >= 0 ? ClientCompat.tint(mat, level, at, layer.tintIndex()) : 0xFFFFFFFF;
            int col = ChiselMesh.mul(ChiselMesh.mul(layer.color(), tint), color);
            var rt = forcedType != null ? forcedType : layer.renderType();
            for (int k = 0; k < 4; k++) {
                int i = flip ? (4 - k) % 4 : k;
                float a = (float) ab[i][0], b = (float) ab[i][1];
                out.vertex(rt, (float) c[i][0], (float) c[i][1], (float) c[i][2], layer.u(a, b), layer.v(a, b), col,
                        (float) n[0], (float) n[1], (float) n[2]);
            }
        }
    }

    /** Texture coordinates (a, b) in [0,1], turned clockwise by quarter turns around the centre; mirror flips b. */
    private static double[] rot(double a, double b, int turns, boolean mirror) {
        if (mirror) b = 1 - b;
        double x = a - 0.5, y = b - 0.5;
        for (int i = 0; i < Math.floorMod(turns, 4); i++) {
            double t = x;
            x = y;
            y = -t;
        }
        return new double[]{x + 0.5, y + 0.5};
    }

    private static double[] neg(double[] a) { return new double[]{-a[0], -a[1], -a[2]}; }
    private static double[] add(double[] a, double[] b) { return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]}; }
    private static double[] sub(double[] a, double[] b) { return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    private static double[] scale(double[] a, double s) { return new double[]{a[0] * s, a[1] * s, a[2] * s}; }

    static Minecraft mc() {
        return Minecraft.getInstance();
    }
}
