package dev.chysalis.voxel;

import java.util.Arrays;

/**
 * Brush shapes and sizes (port of {@code V.brush} / {@code V.extrude} from voxel.lua).
 * All methods return voxel indices inside the block.
 */
public final class Brush {
    public enum Shape {
        /** size^3 cell aligned to a grid of {@code size} (Vintage Story style). */
        CUBE,
        /** size^3 cube centred on the target voxel. */
        FREE,
        /** all voxels within size/2 of the target voxel. */
        SPHERE,
        /** size x size cross-section running through the whole block along the clicked axis. */
        COLUMN,
        /** slab of thickness {@code size} perpendicular to the clicked axis. */
        LAYER;

        public static Shape byId(int id) {
            Shape[] v = values();
            return id >= 0 && id < v.length ? v[id] : CUBE;
        }

        public Shape next() { return values()[(ordinal() + 1) % values().length]; }
    }

    public static final int[] SIZES = {1, 2, 4, 8, 16};
    /** Extrude modes: 0 = off, 1 = through the block, n = through n blocks in a row. */
    public static final int[] EXTRUDES = {0, 1, 2, 4, 8};

    private Brush() {}

    public static boolean validSize(int s) { return Arrays.stream(SIZES).anyMatch(v -> v == s); }

    public static boolean validExtrude(int e) { return Arrays.stream(EXTRUDES).anyMatch(v -> v == e); }

    public static int nextSize(int s) { return cycle(SIZES, s); }

    public static int nextExtrude(int e) { return cycle(EXTRUDES, e); }

    private static int cycle(int[] list, int cur) {
        for (int i = 0; i < list.length; i++) if (list[i] == cur) return list[(i + 1) % list.length];
        return list[0];
    }

    /**
     * Brush voxels without clipping to the block: packed {@link #pack} coordinates relative to the block of
     * (cx, cy, cz), which may lie in the neighbouring blocks (free and sphere brushes near an edge). Column
     * and layer brushes stay in the block.
     */
    public static int[] cells(int cx, int cy, int cz, int axis, int size, Shape shape) {
        if (shape == Shape.COLUMN || shape == Shape.LAYER || shape == Shape.CUBE) {
            int[] in = indices(cx, cy, cz, axis, size, shape);
            int[] out = new int[in.length];
            for (int i = 0; i < in.length; i++) out[i] = pack(Voxels.x(in[i]), Voxels.y(in[i]), Voxels.z(in[i]));
            return out;
        }
        IntList out = new IntList(64);
        if (shape == Shape.SPHERE) {
            double r = size / 2.0;
            int ri = (int) Math.ceil(r);
            for (int dz = -ri; dz <= ri; dz++)
                for (int dy = -ri; dy <= ri; dy++)
                    for (int dx = -ri; dx <= ri; dx++)
                        if (dx * dx + dy * dy + dz * dz <= r * r + 1e-9) out.add(pack(cx + dx, cy + dy, cz + dz));
            return out.toArray();
        }
        int lx = cx - size / 2, ly = cy - size / 2, lz = cz - size / 2;
        for (int z = lz; z < lz + size; z++)
            for (int y = ly; y < ly + size; y++)
                for (int x = lx; x < lx + size; x++) out.add(pack(x, y, z));
        return out.toArray();
    }

    /** Packs voxel coordinates in -16..47 (this block and its neighbours). */
    public static int pack(int x, int y, int z) {
        return (x + 16) | ((y + 16) << 6) | ((z + 16) << 12);
    }

    public static int px(int p) { return (p & 63) - 16; }
    public static int py(int p) { return ((p >> 6) & 63) - 16; }
    public static int pz(int p) { return ((p >> 12) & 63) - 16; }

    /**
     * @param axis axis of the clicked face normal (0 = X, 1 = Y, 2 = Z)
     */
    public static int[] indices(int cx, int cy, int cz, int axis, int size, Shape shape) {
        IntList out = new IntList(64);
        if (shape == Shape.SPHERE) {
            double r = size / 2.0;
            int ri = (int) Math.ceil(r);
            for (int dz = -ri; dz <= ri; dz++)
                for (int dy = -ri; dy <= ri; dy++)
                    for (int dx = -ri; dx <= ri; dx++) {
                        if (dx * dx + dy * dy + dz * dz <= r * r + 1e-9) {
                            int x = cx + dx, y = cy + dy, z = cz + dz;
                            if (Voxels.inside(x, y, z)) out.add(Voxels.index(x, y, z));
                        }
                    }
            return out.toArray();
        }
        int[] c = {cx, cy, cz};
        int[] lo = new int[3], hi = new int[3];
        for (int a = 0; a < 3; a++) {
            int l = shape == Shape.FREE ? c[a] - size / 2 : Math.floorDiv(c[a], size) * size;
            lo[a] = l;
            hi[a] = l + size - 1;
        }
        if (shape == Shape.COLUMN) {
            lo[axis] = 0;
            hi[axis] = Voxels.M;
        } else if (shape == Shape.LAYER) {
            for (int a = 0; a < 3; a++) {
                if (a != axis) { lo[a] = 0; hi[a] = Voxels.M; }
            }
        }
        for (int z = Math.max(0, lo[2]); z <= Math.min(Voxels.M, hi[2]); z++)
            for (int y = Math.max(0, lo[1]); y <= Math.min(Voxels.M, hi[1]); y++)
                for (int x = Math.max(0, lo[0]); x <= Math.min(Voxels.M, hi[0]); x++)
                    out.add(Voxels.index(x, y, z));
        return out.toArray();
    }

    /**
     * Sweeps the brush in one direction only: every (u, v) column runs from the brush's own voxel on to the
     * block edge in direction {@code sign} (+1 / -1) along {@code axis}. This is the extrude of the clicked
     * block: carving goes deeper into the block, placing goes further out, never to both sides.
     */
    public static int[] extrudeToward(int[] list, int axis, int sign) {
        int[] start = new int[Voxels.N * Voxels.N];
        java.util.Arrays.fill(start, -1);
        for (int i : list) {
            int x = Voxels.x(i), y = Voxels.y(i), z = Voxels.z(i);
            int key = switch (axis) {
                case Voxels.AXIS_X -> y + Voxels.N * z;
                case Voxels.AXIS_Y -> x + Voxels.N * z;
                default -> x + Voxels.N * y;
            };
            int t = axis == Voxels.AXIS_X ? x : axis == Voxels.AXIS_Y ? y : z;
            // start from the voxel nearest to where the sweep comes from
            if (start[key] < 0 || (sign > 0 ? t < start[key] : t > start[key])) start[key] = t;
        }
        IntList out = new IntList(list.length * 4);
        for (int key = 0; key < start.length; key++) {
            if (start[key] < 0) continue;
            int u = key % Voxels.N, v = key / Voxels.N;
            for (int t = start[key]; t >= 0 && t < Voxels.N; t += sign) {
                int x, y, z;
                switch (axis) {
                    case Voxels.AXIS_X -> { x = t; y = u; z = v; }
                    case Voxels.AXIS_Y -> { x = u; y = t; z = v; }
                    default -> { x = u; y = v; z = t; }
                }
                out.add(Voxels.index(x, y, z));
            }
        }
        return out.toArray();
    }

    /** Sweeps every (u, v) column of the list through the whole block along {@code axis}. */
    public static int[] extrude(int[] list, int axis) {
        boolean[] seen = new boolean[Voxels.N * Voxels.N];
        IntList out = new IntList(list.length * 4);
        for (int i : list) {
            int x = Voxels.x(i), y = Voxels.y(i), z = Voxels.z(i);
            int key = switch (axis) {
                case Voxels.AXIS_X -> y + Voxels.N * z;
                case Voxels.AXIS_Y -> x + Voxels.N * z;
                default -> x + Voxels.N * y;
            };
            if (seen[key]) continue;
            seen[key] = true;
            for (int t = 0; t < Voxels.N; t++) {
                int xx = x, yy = y, zz = z;
                if (axis == Voxels.AXIS_X) xx = t;
                else if (axis == Voxels.AXIS_Y) yy = t;
                else zz = t;
                out.add(Voxels.index(xx, yy, zz));
            }
        }
        return out.toArray();
    }

    /** Tiny growable int list (avoids boxing). */
    static final class IntList {
        private int[] a;
        private int n;

        IntList(int cap) { a = new int[Math.max(4, cap)]; }

        void add(int v) {
            if (n == a.length) a = Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }

        int[] toArray() { return Arrays.copyOf(a, n); }
    }
}
