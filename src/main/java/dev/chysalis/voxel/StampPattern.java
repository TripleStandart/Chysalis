package dev.chysalis.voxel;

/**
 * Stamp patterns (spec section 14, stamp.lua): a 16x16 depth map "as seen from outside the face".
 * For pixel (col, row) the value is the number of empty voxels from the surface inwards (0..16).
 * Faces here use the FaceMesher order: 0 +Y, 1 -Y, 2 +X, 3 -X, 4 +Z, 5 -Z.
 */
public final class StampPattern {
    private StampPattern() {}

    /** Voxel index of pixel (col, row) at depth t (0 = surface layer) of a face. */
    public static int voxelOf(int face, int col, int row, int t) {
        int c = col, r = row;
        return switch (face) {
            case 0 -> Voxels.index(c, 15 - t, 15 - r);
            case 1 -> Voxels.index(c, t, r);
            case 2 -> Voxels.index(15 - t, 15 - r, c);
            case 3 -> Voxels.index(t, 15 - r, 15 - c);
            case 4 -> Voxels.index(15 - c, 15 - r, 15 - t);
            default -> Voxels.index(c, 15 - r, t);
        };
    }

    /** Depth map of one face: 256 values (index col + 16 * row). */
    public static byte[] copy(byte[] vox, int face) {
        byte[] p = new byte[256];
        for (int row = 0; row < 16; row++)
            for (int col = 0; col < 16; col++) {
                int d = 0;
                while (d < 16 && vox[voxelOf(face, col, row, d)] == 0) d++;
                p[col + 16 * row] = (byte) d;
            }
        return p;
    }

    public static boolean isEmpty(byte[] pattern) {
        if (pattern == null) return true;
        for (byte b : pattern) if (b != 0) return false;
        return true;
    }

    public static int total(byte[] pattern) {
        int n = 0;
        if (pattern != null) for (byte b : pattern) n += b;
        return n;
    }

    public static int maxDepth(byte[] pattern) {
        int m = 0;
        if (pattern != null) for (byte b : pattern) m = Math.max(m, b);
        return m;
    }

    /** Voxel indices a stamp would clear (only solid ones). */
    public static int[] carveSet(byte[] vox, byte[] pattern, int face) {
        Brush.IntList out = new Brush.IntList(256);
        for (int row = 0; row < 16; row++)
            for (int col = 0; col < 16; col++) {
                int d = pattern[col + 16 * row];
                for (int t = 0; t < d; t++) {
                    int i = voxelOf(face, col, row, t);
                    if (vox[i] != 0) out.add(i);
                }
            }
        return out.toArray();
    }

    /**
     * Reset plan: for each pixel, the empty run from the surface down to the first solid voxel, filled
     * with that voxel's palette index (or {@code fallback} if the column is empty all the way).
     * Returns pairs {voxelIndex, paletteIndex}.
     */
    public static int[][] resetPlan(byte[] vox, int face, int fallback) {
        Brush.IntList idx = new Brush.IntList(256), mat = new Brush.IntList(256);
        for (int row = 0; row < 16; row++)
            for (int col = 0; col < 16; col++) {
                int d = 0;
                while (d < 16 && vox[voxelOf(face, col, row, d)] == 0) d++;
                if (d == 0) continue;
                int m = d < 16 ? vox[voxelOf(face, col, row, d)] & 0xFF : fallback;
                if (m == 0) continue;
                for (int t = 0; t < d; t++) {
                    idx.add(voxelOf(face, col, row, t));
                    mat.add(m);
                }
            }
        return new int[][]{idx.toArray(), mat.toArray()};
    }

    /** Quarter turn: (c, r) -> (15 - r, c). */
    public static byte[] turn(byte[] p) {
        byte[] o = new byte[256];
        for (int r = 0; r < 16; r++)
            for (int c = 0; c < 16; c++) o[(15 - r) + 16 * c] = p[c + 16 * r];
        return o;
    }

    /** Left-right mirror: (c, r) -> (15 - c, r). */
    public static byte[] mirror(byte[] p) {
        byte[] o = new byte[256];
        for (int r = 0; r < 16; r++)
            for (int c = 0; c < 16; c++) o[(15 - c) + 16 * r] = p[c + 16 * r];
        return o;
    }
}
