package dev.chysalis.voxel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Smooth (non-stepped) shape meshes for the Block Shaper, a port of tools/genmesh.py.
 * Coordinates are block-centred: every vertex lies in [-0.5, 0.5]^3; shape space x = right (a),
 * y = up (b), z = towards the high side (c). Triangles are wound counter-clockwise seen from outside.
 */
public final class SmoothMesh {
    /** One triangle: positions p0, p1, p2 and the unit normal. */
    public record Tri(float[] p0, float[] p1, float[] p2, float[] n) {}

    private static final float BASE = -0.5f;

    private final List<Tri> tris = new ArrayList<>();

    public List<Tri> tris() { return tris; }

    private void add(float[] p0, float[] p1, float[] p2, float[] hint) {
        float[] e1 = sub(p1, p0), e2 = sub(p2, p0);
        float[] n = cross(e1, e2);
        float l = (float) Math.sqrt(dot(n, n));
        if (l < 1e-7f) return;
        if (dot(n, hint) < 0) {
            float[] t = p1; p1 = p2; p2 = t;
            n = new float[]{-n[0], -n[1], -n[2]};
        }
        tris.add(new Tri(p0, p1, p2, new float[]{n[0] / l, n[1] / l, n[2] / l}));
    }

    private void quad(float[] a, float[] b, float[] c, float[] d, float[] hint) {
        add(a, b, c, hint);
        add(a, c, d, hint);
    }

    private static float[] v(double x, double y, double z) { return new float[]{(float) x, (float) y, (float) z}; }
    private static float[] sub(float[] a, float[] b) { return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    private static float[] cross(float[] a, float[] b) {
        return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
    private static float dot(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    @FunctionalInterface
    interface Height { double h(double x, double z); }

    private static SmoothMesh heightfield(Height H, double[] xs, double[] zs) {
        SmoothMesh m = new SmoothMesh();
        float[] up = v(0, 1, 0), down = v(0, -1, 0);
        for (int i = 0; i < xs.length - 1; i++)
            for (int j = 0; j < zs.length - 1; j++) {
                double x0 = xs[i], x1 = xs[i + 1], z0 = zs[j], z1 = zs[j + 1];
                double h00 = H.h(x0, z0), h10 = H.h(x1, z0), h01 = H.h(x0, z1), h11 = H.h(x1, z1);
                double hc = H.h((x0 + x1) / 2, (z0 + z1) / 2);
                float[] a = v(x0, BASE + h00, z0), b = v(x1, BASE + h10, z0), c = v(x1, BASE + h11, z1), d = v(x0, BASE + h01, z1);
                if (Math.abs((h00 + h11) / 2 - hc) <= Math.abs((h10 + h01) / 2 - hc)) {
                    m.top(a, b, c, up); m.top(a, c, d, up);
                } else {
                    m.top(a, b, d, up); m.top(b, c, d, up);
                }
                if (Math.max(Math.max(h00, h10), Math.max(h01, h11)) > 1e-9) {
                    m.quad(v(x0, BASE, z0), v(x1, BASE, z0), v(x1, BASE, z1), v(x0, BASE, z1), down);
                }
            }
        m.wall(zs, z -> v(-.5, BASE + H.h(-.5, z), z), v(-1, 0, 0));
        m.wall(zs, z -> v(.5, BASE + H.h(.5, z), z), v(1, 0, 0));
        m.wall(xs, x -> v(x, BASE + H.h(x, -.5), -.5), v(0, 0, -1));
        m.wall(xs, x -> v(x, BASE + H.h(x, .5), .5), v(0, 0, 1));
        return m;
    }

    private void top(float[] p, float[] q, float[] r, float[] up) {
        if (Math.abs(p[1] - BASE) < 1e-6 && Math.abs(q[1] - BASE) < 1e-6 && Math.abs(r[1] - BASE) < 1e-6) return;
        add(p, q, r, up);
    }

    private void wall(double[] ts, java.util.function.DoubleFunction<float[]> fn, float[] hint) {
        for (int k = 0; k < ts.length - 1; k++) {
            float[] p0 = fn.apply(ts[k]), p1 = fn.apply(ts[k + 1]);
            float[] b0 = v(p0[0], BASE, p0[2]), b1 = v(p1[0], BASE, p1[2]);
            quad(b0, b1, p1, p0, hint);
        }
    }

    private static SmoothMesh cylinder(double r, int n) {
        SmoothMesh m = new SmoothMesh();
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            float[] p0 = v(r * Math.cos(a0), -.5, r * Math.sin(a0)), p1 = v(r * Math.cos(a1), -.5, r * Math.sin(a1));
            float[] q0 = v(p0[0], .5, p0[2]), q1 = v(p1[0], .5, p1[2]);
            float[] mid = v(r * Math.cos((a0 + a1) / 2), 0, r * Math.sin((a0 + a1) / 2));
            m.quad(p0, p1, q1, q0, mid);
            m.add(v(0, .5, 0), q0, q1, v(0, 1, 0));
            m.add(v(0, -.5, 0), p0, p1, v(0, -1, 0));
        }
        return m;
    }

    private static SmoothMesh cone(int n) {
        SmoothMesh m = new SmoothMesh();
        double r = .5;
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            float[] p0 = v(r * Math.cos(a0), -.5, r * Math.sin(a0)), p1 = v(r * Math.cos(a1), -.5, r * Math.sin(a1));
            float[] mid = v((p0[0] + p1[0]) / 2, -.2, (p0[2] + p1[2]) / 2);
            m.add(v(0, .5, 0), p0, p1, mid);
            m.add(v(0, -.5, 0), p0, p1, v(0, -1, 0));
        }
        return m;
    }

    private static SmoothMesh sphere(double r, double cy, int rings, int seg, boolean half) {
        SmoothMesh m = new SmoothMesh();
        double[] lats;
        if (half) {
            lats = new double[rings / 2 + 1];
            for (int k = 0; k < lats.length; k++) lats[k] = Math.PI / 2 * k / (rings / 2);
        } else {
            lats = new double[rings + 1];
            for (int k = 0; k < lats.length; k++) lats[k] = -Math.PI / 2 + Math.PI * k / rings;
        }
        for (int a = 0; a < lats.length - 1; a++)
            for (int j = 0; j < seg; j++) {
                double t0 = 2 * Math.PI * j / seg, t1 = 2 * Math.PI * (j + 1) / seg;
                float[] p00 = sp(r, cy, lats[a], t0), p01 = sp(r, cy, lats[a], t1);
                float[] p10 = sp(r, cy, lats[a + 1], t0), p11 = sp(r, cy, lats[a + 1], t1);
                float[] hint = v((p00[0] + p11[0]) / 2, (p00[1] + p11[1]) / 2 - cy, (p00[2] + p11[2]) / 2);
                m.add(p00, p01, p11, hint);
                m.add(p00, p11, p10, hint);
            }
        if (half) {
            for (int j = 0; j < seg; j++) {
                double t0 = 2 * Math.PI * j / seg, t1 = 2 * Math.PI * (j + 1) / seg;
                m.add(v(0, cy, 0), v(r * Math.cos(t0), cy, r * Math.sin(t0)), v(r * Math.cos(t1), cy, r * Math.sin(t1)), v(0, -1, 0));
            }
        }
        return m;
    }

    private static float[] sp(double r, double cy, double la, double t) {
        return v(r * Math.cos(la) * Math.cos(t), cy + r * Math.sin(la), r * Math.cos(la) * Math.sin(t));
    }

    private static double[] frange(double a, double b, int n) {
        double[] out = new double[n + 1];
        for (int k = 0; k <= n; k++) out[k] = a + (b - a) * k / n;
        return out;
    }


    // ---- convex prisms (sloped walls, 0.2.7) ------------------------------------------------------

    /** Unit square [-.5,.5]^2 as a polygon (counter-clockwise in (u, v)). */
    private static List<double[]> square() {
        List<double[]> p = new ArrayList<>();
        p.add(new double[]{-.5, -.5}); p.add(new double[]{.5, -.5}); p.add(new double[]{.5, .5}); p.add(new double[]{-.5, .5});
        return p;
    }

    /** Sutherland-Hodgman: keeps the part of a convex polygon with nu*u + nv*v <= d. */
    private static List<double[]> clip(List<double[]> poly, double nu, double nv, double d) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < poly.size(); i++) {
            double[] p = poly.get(i), q = poly.get((i + 1) % poly.size());
            double fp = nu * p[0] + nv * p[1] - d, fq = nu * q[0] + nv * q[1] - d;
            if (fp <= 0) out.add(p);
            if ((fp < 0 && fq > 0) || (fp > 0 && fq < 0)) {
                double t = fp / (fp - fq);
                out.add(new double[]{p[0] + t * (q[0] - p[0]), p[1] + t * (q[1] - p[1])});
            }
        }
        return out;
    }

    /**
     * Extrudes a convex polygon through the whole block. axis 0: polygon in (z, y) along x;
     * axis 1: polygon in (x, z) along y; axis 2: polygon in (x, y) along z.
     */
    private static SmoothMesh prism(List<double[]> poly, int axis) {
        SmoothMesh m = new SmoothMesh();
        int n = poly.size();
        if (n < 3) return m;
        double cu = 0, cv = 0;
        for (double[] p : poly) { cu += p[0] / n; cv += p[1] / n; }
        java.util.function.BiFunction<double[], Double, float[]> at = (p, w) -> switch (axis) {
            case 0 -> v(w, p[1], p[0]);
            case 1 -> v(p[0], w, p[1]);
            default -> v(p[0], p[1], w);
        };
        float[] lo = at.apply(new double[]{0, 0}, -1.0), hi = at.apply(new double[]{0, 0}, 1.0);
        float[] dn = new float[]{lo[0] == -1 ? -1 : 0, lo[1] == -1 ? -1 : 0, lo[2] == -1 ? -1 : 0};
        float[] up = new float[]{-dn[0], -dn[1], -dn[2]};
        for (int i = 1; i < n - 1; i++) {
            m.add(at.apply(poly.get(0), -.5), at.apply(poly.get(i), -.5), at.apply(poly.get(i + 1), -.5), dn);
            m.add(at.apply(poly.get(0), .5), at.apply(poly.get(i), .5), at.apply(poly.get(i + 1), .5), up);
        }
        for (int i = 0; i < n; i++) {
            double[] p = poly.get(i), q = poly.get((i + 1) % n);
            double[] mid = {(p[0] + q[0]) / 2 - cu, (p[1] + q[1]) / 2 - cv};
            float[] hint = at.apply(mid, 0.0);
            m.quad(at.apply(p, -.5), at.apply(q, -.5), at.apply(q, .5), at.apply(p, .5), hint);
        }
        return m;
    }

    /** Band |v - (k*u + o)| < h (block units) clipped to the square, polygon in (u, v). */
    private static List<double[]> band(double k, double o, double h) {
        List<double[]> p = square();
        p = clip(p, -k, 1, o + h);   // v - k u <= o + h
        p = clip(p, k, -1, h - o);   // -(v - k u) <= h - o
        return p;
    }

    /** Voxel units -> block-centred units (voxel coordinate c -> (c + .5) / 16 - .5). */
    private static double vu(double voxels) { return voxels / 16.0; }

    private static double T(double z) { return z + .5; }

    /** Cove profile height at distance t (0..1) from the low edge; flat floor below 0, full wall past 1. */
    private static double cove(double t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        return 1 - Math.sqrt(1 - t * t);
    }

    private static final double[] EDGE = {-.5, .5}, MID = {-.5, 0, .5};
    private static final Map<String, Supplier<SmoothMesh>> FACTORIES = new HashMap<>();
    private static final Map<String, SmoothMesh> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    static {
        FACTORIES.put("slope", () -> heightfield((x, z) -> T(z), EDGE, EDGE));
        FACTORIES.put("gentle_low", () -> heightfield((x, z) -> T(z) / 2, EDGE, EDGE));
        FACTORIES.put("gentle_high", () -> heightfield((x, z) -> .5 + T(z) / 2, EDGE, EDGE));
        for (int k = 0; k < 4; k++) {
            final int kk = k;
            FACTORIES.put("shallow_" + (k + 1), () -> heightfield((x, z) -> .25 * kk + T(z) / 4, EDGE, EDGE));
        }
        FACTORIES.put("steep_low", () -> heightfield((x, z) -> Math.min(1, 2 * T(z)), EDGE, MID));
        FACTORIES.put("steep_high", () -> heightfield((x, z) -> Math.max(0, 2 * T(z) - 1), EDGE, MID));
        FACTORIES.put("corner_out", () -> heightfield((x, z) -> Math.min(x + .5, z + .5), EDGE, EDGE));
        FACTORIES.put("corner_in", () -> heightfield((x, z) -> Math.max(x + .5, z + .5), EDGE, EDGE));
        FACTORIES.put("gable", () -> heightfield((x, z) -> .5 - Math.abs(x), MID, EDGE));
        FACTORIES.put("gable_steep", () -> heightfield((x, z) -> 1 - 2 * Math.abs(x), MID, EDGE));
        FACTORIES.put("pyramid", () -> heightfield((x, z) -> .5 - Math.max(Math.abs(x), Math.abs(z)), MID, MID));
        FACTORIES.put("pyramid_tall", () -> heightfield((x, z) -> 1 - 2 * Math.max(Math.abs(x), Math.abs(z)), MID, MID));
        FACTORIES.put("curve_convex", () -> heightfield((x, z) -> Math.sqrt(Math.max(0, 1 - Math.pow(1 - T(z), 2))), EDGE, frange(-.5, .5, 12)));
        FACTORIES.put("curve_concave", () -> heightfield((x, z) -> 1 - Math.sqrt(Math.max(0, 1 - T(z) * T(z))), EDGE, frange(-.5, .5, 12)));
        FACTORIES.put("cove_corner_in", () -> heightfield((x, z) -> cove(Math.hypot(T(x), T(z))), frange(-.5, .5, 12), frange(-.5, .5, 12)));
        FACTORIES.put("cove_corner_out", () -> heightfield((x, z) -> cove(1 - Math.hypot(1 - T(x), 1 - T(z))), frange(-.5, .5, 12), frange(-.5, .5, 12)));
        FACTORIES.put("pillar_round", () -> cylinder(.45, 20));
        FACTORIES.put("cone", () -> cone(20));
        FACTORIES.put("sphere", () -> sphere(.47, 0, 10, 20, false));
        FACTORIES.put("dome", () -> sphere(.5, -.5, 12, 20, true));
        // sloped walls: (u, v) = (z, y) along x unless noted. Voxel exprs: b - c etc. are offsets in voxels.
        FACTORIES.put("slant_thin", () -> prism(band(1, 0, vu(4)), 0));
        FACTORIES.put("slant_thick", () -> prism(band(1, 0, vu(7)), 0));
        // b = c/2 + 4 (voxels) -> y = z/2 + (4 - 7.5 + 3.75)/16
        FACTORIES.put("slant_gentle", () -> prism(band(.5, vu(4 - 7.5 + 3.75), vu(4)), 0));
        // b = 2c - 7.5 -> y = 2z + (-7.5 + 15 - 7.5)/16 = 2z
        FACTORIES.put("slant_steep", () -> prism(band(2, 0, vu(7)), 0));
        FACTORIES.put("slant_low", () -> prism(clip(clip(square(), -1, 1, 0), 1, -1, vu(5)), 0));
        FACTORIES.put("slant_high", () -> prism(clip(clip(square(), 1, -1, 0), -1, 1, vu(5)), 0));
        // plan view (u, v) = (x, z) along y
        FACTORIES.put("diag_wall", () -> prism(band(1, 0, vu(4)), 1));
        FACTORIES.put("diag_wall_thick", () -> prism(band(1, 0, vu(7)), 1));
        // front view (u, v) = (x, y) along z, cut to the wall's thickness afterwards
        FACTORIES.put("wall_thin_smooth", () -> slab(prism(square(), 2), -.25, .25));
        FACTORIES.put("wall_slope_top", () -> slab(prism(clip(square(), -1, 1, 0), 2), -.25, .25));
        FACTORIES.put("wall_gable_top", () -> slab(prism(clip(clip(square(), 1, 1, .5), -1, 1, .5), 2), -.25, .25));
        // side view (u, v) = (z, y), thickness along x
        FACTORIES.put("buttress", () -> slabX(prism(clip(square(), 1, 1, 0), 0), -.25, .25));
    }

    /** Squeezes a mesh's z range [-.5, .5] into [z0, z1] (prisms along z: a wall of that thickness). */
    private static SmoothMesh slab(SmoothMesh in, double z0, double z1) {
        return squeeze(in, 2, z0, z1);
    }

    private static SmoothMesh slabX(SmoothMesh in, double x0, double x1) {
        return squeeze(in, 0, x0, x1);
    }

    private static SmoothMesh squeeze(SmoothMesh in, int ax, double a0, double a1) {
        SmoothMesh m = new SmoothMesh();
        for (Tri t : in.tris) {
            float[][] p = {t.p0().clone(), t.p1().clone(), t.p2().clone()};
            for (float[] q : p) q[ax] = (float) (a0 + (q[ax] + .5) * (a1 - a0));
            float[] n = t.n();
            m.tris.add(new Tri(p[0], p[1], p[2], n));
        }
        return m;
    }

    private SmoothMesh() {}

    public static boolean has(String id) { return FACTORIES.containsKey(id); }

    /** Cached immutable mesh of a smooth shape, or null if the shape has no smooth form. */
    public static SmoothMesh get(String id) {
        Supplier<SmoothMesh> f = FACTORIES.get(id);
        if (f == null) return null;
        return CACHE.computeIfAbsent(id, k -> f.get());
    }

    /**
     * Shaped-block orientation transform, the forward version of {@link ShapeExpr#toShape}: shape a runs
     * along -x, upside down = half turn around the c (z) axis, then quarter turns around Y.
     * Point (or direction) in block-centred coordinates. The a-mirror reverses winding, see {@link #oriented}.
     */
    public static float[] orient(float[] p, int turn, boolean flip) {
        float x = -p[0], y = p[1], z = p[2];
        if (flip) { x = -x; y = -y; }
        int[] cos = {1, 0, -1, 0}, sin = {0, 1, 0, -1};
        int t = Math.floorMod(turn, 4);
        return new float[]{x * cos[t] - z * sin[t], y, x * sin[t] + z * cos[t]};
    }

    /** All triangles oriented and shifted to block coordinates [0,1]^3, winding kept counter-clockwise. */
    public List<Tri> oriented(int turn, boolean flip) {
        List<Tri> out = new ArrayList<>(tris.size());
        for (Tri t : tris) {
            float[] a = shift(orient(t.p0(), turn, flip)), b = shift(orient(t.p1(), turn, flip)), c = shift(orient(t.p2(), turn, flip));
            float[] n = orient(t.n(), turn, flip);
            out.add(new Tri(a, c, b, n)); // the mirror in orient() flips handedness: swap two vertices
        }
        return out;
    }

    /**
     * Natural chiseling for smooth shapes: the curved / sloped surface (not the flat faces on the block's
     * sides) is subdivided and its inner vertices pushed by up to two voxels at full intensity, the same way
     * for the same seed. Vertices on the block's boundary stay put, so neighbouring blocks still meet.
     * Input and output are in block coordinates [0,1]^3 (see {@link #oriented}).
     */
    public static List<Tri> roughened(List<Tri> in, int intensity, int seed) {
        if (intensity <= 0) return in;
        float amp = intensity / 100f * (2f / 16f);
        List<Tri> fine = new ArrayList<>();
        for (Tri t : in) {
            if (onBoundaryPlane(t)) fine.add(t);
            else split(t, 2, fine);
        }
        List<Tri> out = new ArrayList<>(fine.size());
        for (Tri t : fine) {
            float[] a = push(t.p0(), amp, seed), b = push(t.p1(), amp, seed), c = push(t.p2(), amp, seed);
            float[] n = normal(a, b, c);
            out.add(new Tri(a, b, c, n == null ? t.n() : n));
        }
        return out;
    }

    private static boolean onBoundaryPlane(Tri t) {
        for (int ax = 0; ax < 3; ax++) {
            for (float v : new float[]{0f, 1f}) {
                if (Math.abs(t.p0()[ax] - v) < 1e-4 && Math.abs(t.p1()[ax] - v) < 1e-4 && Math.abs(t.p2()[ax] - v) < 1e-4) return true;
            }
        }
        return false;
    }

    private static void split(Tri t, int levels, List<Tri> out) {
        if (levels == 0) {
            out.add(t);
            return;
        }
        float[] ab = mid(t.p0(), t.p1()), bc = mid(t.p1(), t.p2()), ca = mid(t.p2(), t.p0());
        split(new Tri(t.p0(), ab, ca, t.n()), levels - 1, out);
        split(new Tri(ab, t.p1(), bc, t.n()), levels - 1, out);
        split(new Tri(ca, bc, t.p2(), t.n()), levels - 1, out);
        split(new Tri(ab, bc, ca, t.n()), levels - 1, out);
    }

    private static float[] mid(float[] a, float[] b) {
        return new float[]{(a[0] + b[0]) * .5f, (a[1] + b[1]) * .5f, (a[2] + b[2]) * .5f};
    }

    /** Smooth dents: value noise on a 4-voxel lattice, fading out towards the block's boundary. */
    private static float[] push(float[] p, float amp, int seed) {
        float d = 1;
        for (float v : p) d = Math.min(d, Math.min(v, 1 - v));
        if (d < 1e-4f) return p; // on the block's boundary: fixed
        float fade = Math.min(1f, d / 0.15f);
        fade = fade * fade * (3 - 2 * fade);
        float[] q = new float[3];
        for (int ax = 0; ax < 3; ax++) {
            float n = noise(p[0] * 4, p[1] * 4, p[2] * 4, seed * 3 + ax);
            q[ax] = Math.max(0f, Math.min(1f, p[ax] + n * amp * fade));
        }
        return q;
    }

    /** Value noise in -1..1 (trilinear, smoothstepped), deterministic for (position, seed). */
    private static float noise(float x, float y, float z, int seed) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        float fx = x - x0, fy = y - y0, fz = z - z0;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        fz = fz * fz * (3 - 2 * fz);
        float r = 0;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = (i >> 1) & 1, dz = (i >> 2) & 1;
            float w = (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
            r += w * lattice(x0 + dx, y0 + dy, z0 + dz, seed);
        }
        return r;
    }

    private static float lattice(int x, int y, int z, int seed) {
        long h = seed * 0x9E3779B97F4A7C15L + x * 0xBF58476D1CE4E5B9L + y * 0x94D049BB133111EBL + z * 0xD6E8FEB86659FD93L;
        h ^= h >>> 31;
        h *= 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        return ((h >>> 40) / (float) (1L << 24)) * 2f - 1f;
    }

    private static float[] normal(float[] a, float[] b, float[] c) {
        float e1x = b[0] - a[0], e1y = b[1] - a[1], e1z = b[2] - a[2];
        float e2x = c[0] - a[0], e2y = c[1] - a[1], e2z = c[2] - a[2];
        float x = e1y * e2z - e1z * e2y, y = e1z * e2x - e1x * e2z, z = e1x * e2y - e1y * e2x;
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return l < 1e-9f ? null : new float[]{x / l, y / l, z / l};
    }

    private static float[] shift(float[] p) {
        return new float[]{p[0] + .5f, p[1] + .5f, p[2] + .5f};
    }
}
