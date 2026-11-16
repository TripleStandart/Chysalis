package dev.chysalis.voxel;

/** 90-degree rotations and mirroring of a voxel array (port of {@code V.rotate} / {@code V.mirror}). */
public final class VoxelTransforms {
    private VoxelTransforms() {}

    @FunctionalInterface
    public interface Mapping {
        /** Writes the destination coordinates of (x, y, z) into {@code out[0..2]}. */
        void map(int x, int y, int z, int[] out);
    }

    public static byte[] transform(byte[] vox, Mapping fn) {
        byte[] out = new byte[Voxels.SIZE];
        int[] d = new int[3];
        for (int z = 0; z < Voxels.N; z++)
            for (int y = 0; y < Voxels.N; y++)
                for (int x = 0; x < Voxels.N; x++) {
                    fn.map(x, y, z, d);
                    out[Voxels.index(d[0], d[1], d[2])] = vox[Voxels.index(x, y, z)];
                }
        return out;
    }

    private static final int M = Voxels.M;

    private static final Mapping[] ROTATORS = {
            (x, y, z, o) -> { o[0] = x; o[1] = z; o[2] = M - y; }, // around X
            (x, y, z, o) -> { o[0] = z; o[1] = y; o[2] = M - x; }, // around Y
            (x, y, z, o) -> { o[0] = y; o[1] = M - x; o[2] = z; }, // around Z
    };

    /** Rotates {@code times} quarter turns around {@code axis} (0 = X, 1 = Y, 2 = Z). */
    public static byte[] rotate(byte[] vox, int axis, int times) {
        times = Math.floorMod(times, 4);
        byte[] v = vox;
        for (int i = 0; i < times; i++) v = transform(v, ROTATORS[axis]);
        return v == vox ? vox.clone() : v;
    }

    public static byte[] mirror(byte[] vox, int axis) {
        return transform(vox, (x, y, z, o) -> {
            o[0] = axis == Voxels.AXIS_X ? M - x : x;
            o[1] = axis == Voxels.AXIS_Y ? M - y : y;
            o[2] = axis == Voxels.AXIS_Z ? M - z : z;
        });
    }
}
