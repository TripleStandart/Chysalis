package dev.chysalis.voxel;

import java.util.ArrayList;
import java.util.List;

/**
 * Beam geometry (spec section 17): a square bar of width W bits from A to B at any angle.
 * Pure maths in world block units (doubles), no Minecraft classes.
 *
 * <p>Local frame: d = unit axis A to B, u = horizontal side vector, v = u x d. Visual faces follow the
 * FaceMesher order in that frame: 0 = +d (end at B), 1 = -d (end at A), 2 = +u, 3 = -u, 4 = +v, 5 = -v.
 */
public final class BeamMath {
    public static final int[] WIDTHS = {1, 2, 4, 8, 16};
    public static final int MIN_LENGTH_BITS = 2;

    /** Snapping modes in menu order (fine to coarse). */
    public static final int SNAP_FREE = 0, SNAP_BIT = 1, SNAP_QUARTER = 2, SNAP_HALF = 3,
            SNAP_CORNER = 4, SNAP_CENTRE = 5, SNAP_FACE = 6, SNAP_COUNT = 7;

    private BeamMath() {}

    public static boolean validWidth(int w) {
        for (int x : WIDTHS) if (x == w) return true;
        return false;
    }

    /** Geometry of one beam. half = half the side length in blocks (slightly fattened, see {@link #of}). */
    public record Geom(double ax, double ay, double az, double bx, double by, double bz,
                       double[] d, double[] u, double[] v, double length, double half) {

        public double[] a() { return new double[]{ax, ay, az}; }
        public double[] b() { return new double[]{bx, by, bz}; }

        /** The 8 corners: index bit0 = end (0 A, 1 B), bit1 = +u side, bit2 = +v side. */
        public double[] corner(int i) {
            double[] base = (i & 1) == 0 ? a() : b();
            double su = (i & 2) != 0 ? half : -half, sv = (i & 4) != 0 ? half : -half;
            return new double[]{base[0] + u[0] * su + v[0] * sv, base[1] + u[1] * su + v[1] * sv, base[2] + u[2] * su + v[2] * sv};
        }

        /** Whether a point lies inside the bar grown by {@code grow} on the sides. */
        public boolean contains(double x, double y, double z, double grow) {
            double px = x - ax, py = y - ay, pz = z - az;
            double t = px * d[0] + py * d[1] + pz * d[2];
            if (t < 0 || t > length) return false;
            double h = half + grow;
            double pu = px * u[0] + py * u[1] + pz * u[2];
            double pv = px * v[0] + py * v[1] + pz * v[2];
            return Math.abs(pu) <= h && Math.abs(pv) <= h;
        }

        /** Distance from a point to the axis segment. */
        public double distance(double x, double y, double z) {
            double px = x - ax, py = y - ay, pz = z - az;
            double t = Math.max(0, Math.min(length, px * d[0] + py * d[1] + pz * d[2]));
            double qx = ax + d[0] * t - x, qy = ay + d[1] * t - y, qz = az + d[2] * t - z;
            return Math.sqrt(qx * qx + qy * qy + qz * qz);
        }
    }

    /**
     * Builds the geometry. {@code id} adds a hair of thickness (0.0015..0.009 blocks) so crossing beams
     * don't z-fight. Returns null for a degenerate (zero length) beam.
     */
    public static Geom of(double ax, double ay, double az, double bx, double by, double bz, int width, int id) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6) return null;
        double[] d = {dx / len, dy / len, dz / len};
        double[] up = Math.abs(d[1]) > 0.999 ? new double[]{1, 0, 0} : new double[]{0, 1, 0};
        double[] u = norm(cross(d, up));
        double[] v = cross(u, d);
        double fat = 0.0015 + 0.0015 * Math.floorMod(id, 6);
        return new Geom(ax, ay, az, bx, by, bz, d, u, v, len, width / 32.0 + fat / 2);
    }

    /** Length in bits for the requested points, clamped to [2, maxBits]; 0 if the points coincide. */
    public static int lengthBits(double[] a, double[] b, int maxBits) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return (int) Math.min(maxBits, Math.round(len * 16));
    }

    /** B recomputed as A + direction * L / 16 so cost and geometry agree exactly. */
    public static double[] exactEnd(double[] a, double[] b, int lengthBits) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) return b.clone();
        double s = lengthBits / 16.0 / len;
        return new double[]{a[0] + dx * s, a[1] + dy * s, a[2] + dz * s};
    }

    public static long cost(int width, int lengthBits) {
        return (long) width * width * lengthBits;
    }

    /** Integer cells {x, y, z} the bar overlaps (voxel resolution). */
    public static List<int[]> cells(Geom g) {
        List<int[]> out = new ArrayList<>();
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            double[] c = g.corner(i);
            minX = Math.min(minX, c[0]); minY = Math.min(minY, c[1]); minZ = Math.min(minZ, c[2]);
            maxX = Math.max(maxX, c[0]); maxY = Math.max(maxY, c[1]); maxZ = Math.max(maxZ, c[2]);
        }
        for (int x = (int) Math.floor(minX); x <= (int) Math.floor(maxX); x++)
            for (int y = (int) Math.floor(minY); y <= (int) Math.floor(maxY); y++)
                for (int z = (int) Math.floor(minZ); z <= (int) Math.floor(maxZ); z++) {
                    if (occupancy(g, x, y, z, null)) out.add(new int[]{x, y, z});
                }
        return out;
    }

    /**
     * Collision voxels of the bar inside cell (cx, cy, cz): voxel centres inside the bar, which is grown by
     * half a voxel so even 1-bit beams get a collision. Writes into {@code into} (if not null, ORed);
     * returns whether any voxel is set.
     */
    public static boolean occupancy(Geom g, int cx, int cy, int cz, byte[] into) {
        boolean any = false;
        double grow = 1 / 32.0;
        for (int z = 0; z < 16; z++)
            for (int y = 0; y < 16; y++)
                for (int x = 0; x < 16; x++) {
                    if (g.contains(cx + (x + .5) / 16, cy + (y + .5) / 16, cz + (z + .5) / 16, grow)) {
                        if (into == null) return true;
                        into[Voxels.index(x, y, z)] = 1;
                        any = true;
                    }
                }
        return any;
    }

    /**
     * Snaps an aim point. hit = exact point; block = the aimed block (null if aiming at air);
     * faceAxis = axis of the hit face (0..2) or -1.
     */
    public static double[] snap(int mode, double[] hit, int[] block, int faceAxis) {
        double[] p = hit.clone();
        switch (mode) {
            case SNAP_FREE -> { }
            case SNAP_QUARTER -> round(p, 4);
            case SNAP_HALF -> round(p, 2);
            case SNAP_CENTRE -> {
                for (int i = 0; i < 3; i++) p[i] = Math.floor(p[i]) + 0.5;
                if (block != null) for (int i = 0; i < 3; i++) p[i] = block[i] + 0.5;
            }
            case SNAP_CORNER -> {
                for (int i = 0; i < 3; i++) p[i] = Math.round(p[i]);
            }
            case SNAP_FACE -> {
                if (block == null || faceAxis < 0) round(p, 16);
                else for (int i = 0; i < 3; i++) if (i != faceAxis) p[i] = block[i] + 0.5;
            }
            default -> round(p, 16);
        }
        return p;
    }

    private static void round(double[] p, int steps) {
        for (int i = 0; i < 3; i++) p[i] = Math.round(p[i] * steps) / (double) steps;
    }

    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] norm(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new double[]{a[0] / l, a[1] / l, a[2] / l};
    }
}
