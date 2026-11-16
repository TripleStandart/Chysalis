package dev.chysalis.voxel;

/**
 * Ray vs. voxel grid (3D DDA), port of {@code V.trace}. Coordinates are in voxel space where the block
 * spans [0, 16]^3. Used client-side for brush previews; the server derives the voxel from the hit point.
 */
public final class VoxelTrace {
    private VoxelTrace() {}

    /** Hit voxel (x, y, z) and the normal of the face the ray entered through. */
    public record Hit(int x, int y, int z, int nx, int ny, int nz) {}

    public static Hit trace(byte[] vox, double ox, double oy, double oz, double dx, double dy, double dz, double maxd) {
        double[] o = {ox, oy, oz};
        double[] d = {dx, dy, dz};
        double tmin = Double.NEGATIVE_INFINITY, tmax = Double.POSITIVE_INFINITY;
        int enterAxis = -1, enterSign = 0;
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-9) {
                if (o[a] < 0 || o[a] > Voxels.N) return null;
            } else {
                double t1 = (0 - o[a]) / d[a];
                double t2 = (Voxels.N - o[a]) / d[a];
                int sign = d[a] > 0 ? -1 : 1;
                if (t1 > t2) { double t = t1; t1 = t2; t2 = t; }
                if (t1 > tmin) { tmin = t1; enterAxis = a; enterSign = sign; }
                if (t2 < tmax) tmax = t2;
            }
        }
        if (tmin > tmax || tmax < 0) return null;
        double t = Math.max(tmin, 0);
        if (t > maxd) return null;

        int[] nrm = new int[3];
        if (tmin > 0 && enterAxis >= 0) nrm[enterAxis] = enterSign;

        int[] cell = new int[3], step = new int[3];
        double[] tmaxs = new double[3], tdelta = new double[3];
        for (int a = 0; a < 3; a++) {
            double p = o[a] + d[a] * (t + 1e-6);
            cell[a] = Math.min(Voxels.M, Math.max(0, (int) Math.floor(p)));
            if (d[a] > 0) {
                step[a] = 1;
                tmaxs[a] = (cell[a] + 1 - o[a]) / d[a];
                tdelta[a] = 1 / d[a];
            } else if (d[a] < 0) {
                step[a] = -1;
                tmaxs[a] = (cell[a] - o[a]) / d[a];
                tdelta[a] = -1 / d[a];
            } else {
                tmaxs[a] = Double.POSITIVE_INFINITY;
                tdelta[a] = Double.POSITIVE_INFINITY;
            }
        }
        while (true) {
            if (vox[Voxels.index(cell[0], cell[1], cell[2])] != 0) {
                return new Hit(cell[0], cell[1], cell[2], nrm[0], nrm[1], nrm[2]);
            }
            int a = 0;
            if (tmaxs[1] < tmaxs[a]) a = 1;
            if (tmaxs[2] < tmaxs[a]) a = 2;
            if (tmaxs[a] > maxd) return null;
            cell[a] += step[a];
            if (cell[a] < 0 || cell[a] > Voxels.M) return null;
            tmaxs[a] += tdelta[a];
            nrm = new int[3];
            nrm[a] = -step[a];
        }
    }
}
