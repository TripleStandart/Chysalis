package dev.chysalis.voxel;

import java.io.ByteArrayOutputStream;

/**
 * Run-length encoding of the 4096 voxel bytes: pairs of (runLength - 1, value), runs of at most 256.
 * A full block of one material takes 32 bytes instead of 4096. Used for NBT / network storage.
 */
public final class VoxelRle {
    private VoxelRle() {}

    public static byte[] encode(byte[] vox) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(64);
        int i = 0;
        while (i < vox.length) {
            byte v = vox[i];
            int run = 1;
            while (i + run < vox.length && vox[i + run] == v && run < 256) run++;
            out.write(run - 1);
            out.write(v);
            i += run;
        }
        return out.toByteArray();
    }

    /** Decodes; returns null if the data is malformed or does not add up to exactly 4096 voxels. */
    public static byte[] decode(byte[] rle) {
        if (rle == null || (rle.length & 1) != 0) return null;
        byte[] vox = new byte[Voxels.SIZE];
        int pos = 0;
        for (int i = 0; i < rle.length; i += 2) {
            int run = (rle[i] & 0xFF) + 1;
            if (pos + run > vox.length) return null;
            java.util.Arrays.fill(vox, pos, pos + run, rle[i + 1]);
            pos += run;
        }
        return pos == vox.length ? vox : null;
    }
}
