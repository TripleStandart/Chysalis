package dev.chysalis.voxel;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the visible faces of a voxel grid, greedily merged per material (rendering rules from
 * render.lua / PORTING_GUIDE section 5):
 * <ul>
 *   <li>a face is emitted where the neighbouring voxel is empty, outside the block, or a different
 *       see-through material (so stone behind glass is visible, but glass/glass faces are culled);</li>
 *   <li>coplanar faces of the same material are merged; texture continuity is kept by the renderer,
 *       which derives UVs from the face's block-space rectangle (so merging is free).</li>
 * </ul>
 * Directions use the guide's order: 0 = +Y, 1 = -Y, 2 = +X, 3 = -X, 4 = +Z, 5 = -Z.
 */
public final class FaceMesher {
    private FaceMesher() {}

    public static final int UP = 0, DOWN = 1, EAST = 2, WEST = 3, SOUTH = 4, NORTH = 5;
    /** Normal per direction. */
    public static final int[][] NORMALS = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    /** Normal axis per direction. */
    public static final int[] AXIS = {1, 1, 0, 0, 2, 2};
    /** The two in-plane axes per normal axis, (u, v): X -> (Y, Z), Y -> (X, Z), Z -> (X, Y). */
    public static final int[][] PLANE = {{1, 2}, {0, 2}, {0, 1}};

    /**
     * A merged face. {@code plane} is the coordinate of the face plane along the normal axis (0..16);
     * the rectangle spans [u0, u1) x [v0, v1) on the in-plane axes {@link #PLANE}. {@code material} is the
     * 1-based palette index. {@code interior} = the plane is not on the block boundary (a carved face).
     */
    public record Face(int dir, int plane, int u0, int v0, int u1, int v1, int material, boolean interior) {}

    /**
     * @param seeThrough indexed by 1-based palette index; true for glass-like materials (may be null)
     */
    public static List<Face> faces(byte[] vox, boolean[] seeThrough) {
        final int n = Voxels.N;
        List<Face> out = new ArrayList<>();
        int[] mask = new int[n * n];
        int[] c = new int[3];
        for (int dir = 0; dir < 6; dir++) {
            int axis = AXIS[dir];
            int ua = PLANE[axis][0], va = PLANE[axis][1];
            int[] nrm = NORMALS[dir];
            boolean positive = nrm[axis] > 0;
            for (int s = 0; s < n; s++) {
                boolean any = false;
                for (int v = 0; v < n; v++)
                    for (int u = 0; u < n; u++) {
                        c[axis] = s; c[ua] = u; c[va] = v;
                        int m = vox[Voxels.index(c[0], c[1], c[2])] & 0xFF;
                        int vis = 0;
                        if (m != 0) {
                            int nx = c[0] + nrm[0], ny = c[1] + nrm[1], nz = c[2] + nrm[2];
                            if (!Voxels.inside(nx, ny, nz)) {
                                vis = m;
                            } else {
                                int nb = vox[Voxels.index(nx, ny, nz)] & 0xFF;
                                if (nb == 0 || (nb != m && seeThrough != null && nb < seeThrough.length && seeThrough[nb])) {
                                    vis = m;
                                }
                            }
                        }
                        mask[u + n * v] = vis;
                        any |= vis != 0;
                    }
                if (!any) continue;
                int plane = positive ? s + 1 : s;
                boolean interior = plane != 0 && plane != n;
                final int d = dir;
                greedy(mask, n, (u0, v0, u1, v1, m) -> out.add(new Face(d, plane, u0, v0, u1, v1, m, interior)));
            }
        }
        return out;
    }

    interface RectSink { void accept(int u0, int v0, int u1, int v1, int material); }

    /** Standard 2D greedy rectangle merge; consumes the mask. */
    static void greedy(int[] mask, int n, RectSink sink) {
        for (int v = 0; v < n; v++) {
            for (int u = 0; u < n; ) {
                int m = mask[u + n * v];
                if (m == 0) { u++; continue; }
                int w = 1;
                while (u + w < n && mask[u + w + n * v] == m) w++;
                int h = 1;
                outer:
                while (v + h < n) {
                    for (int k = 0; k < w; k++) if (mask[u + k + n * (v + h)] != m) break outer;
                    h++;
                }
                for (int dv = 0; dv < h; dv++)
                    for (int k = 0; k < w; k++) mask[u + k + n * (v + dv)] = 0;
                sink.accept(u, v, u + w, v + h, m);
                u += w;
            }
        }
    }
}
