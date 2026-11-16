package dev.chysalis.voxel;

import java.util.ArrayList;
import java.util.List;

/**
 * Greedy merge of solid voxels into axis-aligned boxes (material ignored). Used to build the exact
 * collision / outline {@code VoxelShape} of a chiseled block.
 */
public final class BoxMesher {
    private BoxMesher() {}

    /** Box in voxel units, min inclusive, max exclusive (0..16). */
    public record Box(int x0, int y0, int z0, int x1, int y1, int z1) {
        public int volume() { return (x1 - x0) * (y1 - y0) * (z1 - z0); }
    }

    public static List<Box> boxes(byte[] vox) {
        final int n = Voxels.N;
        boolean[] used = new boolean[Voxels.SIZE];
        List<Box> out = new ArrayList<>();
        for (int z = 0; z < n; z++)
            for (int y = 0; y < n; y++)
                for (int x = 0; x < n; x++) {
                    int i = Voxels.index(x, y, z);
                    if (vox[i] == 0 || used[i]) continue;
                    int x1 = x + 1;
                    while (x1 < n && free(vox, used, x1, y, z)) x1++;
                    int y1 = y + 1;
                    grow_y:
                    while (y1 < n) {
                        for (int xx = x; xx < x1; xx++) if (!free(vox, used, xx, y1, z)) break grow_y;
                        y1++;
                    }
                    int z1 = z + 1;
                    grow_z:
                    while (z1 < n) {
                        for (int yy = y; yy < y1; yy++)
                            for (int xx = x; xx < x1; xx++) if (!free(vox, used, xx, yy, z1)) break grow_z;
                        z1++;
                    }
                    for (int zz = z; zz < z1; zz++)
                        for (int yy = y; yy < y1; yy++)
                            for (int xx = x; xx < x1; xx++) used[Voxels.index(xx, yy, zz)] = true;
                    out.add(new Box(x, y, z, x1, y1, z1));
                }
        return out;
    }

    private static boolean free(byte[] vox, boolean[] used, int x, int y, int z) {
        int i = Voxels.index(x, y, z);
        return vox[i] != 0 && !used[i];
    }
}
