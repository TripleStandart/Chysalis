package dev.chysalis.voxel;

/**
 * Constants and index helpers for the 16x16x16 voxel grid of a chiseled block.
 * Index of voxel (x, y, z), each 0..15: {@code x + 16 * (y + 16 * z)} (0-based; the Lua mod added +1).
 * This package is deliberately free of Minecraft classes so it can be unit-tested on its own.
 */
public final class Voxels {
    public static final int N = 16;
    public static final int M = N - 1;
    public static final int SIZE = N * N * N;
    /** 4096 bits = one full block. */
    public static final int BITS_PER_BLOCK = SIZE;
    /** Palette indices are stored in a byte; 0 means empty, so at most 255 materials. */
    public static final int MAX_PALETTE = 255;

    /** Axis numbering used everywhere in this package: 0 = X, 1 = Y, 2 = Z. */
    public static final int AXIS_X = 0, AXIS_Y = 1, AXIS_Z = 2;

    private Voxels() {}

    public static int index(int x, int y, int z) {
        return x + N * (y + N * z);
    }

    public static int x(int index) { return index & M; }
    public static int y(int index) { return (index >> 4) & M; }
    public static int z(int index) { return (index >> 8) & M; }

    public static boolean inside(int x, int y, int z) {
        return x >= 0 && x <= M && y >= 0 && y <= M && z >= 0 && z <= M;
    }

    /** Axis (0..2) of a face normal given as (nx, ny, nz) with exactly one non-zero component. */
    public static int axisOf(int nx, int ny, int nz) {
        if (nx != 0) return AXIS_X;
        if (nz != 0) return AXIS_Z;
        return AXIS_Y;
    }
}
