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
    public record Face(int dir, int plane, int u0, int v0, int u1, int v1, int material, boolean interior,
                       int tu0, int tv0, int tu1, int tv1) {
        public Face(int dir, int plane, int u0, int v0, int u1, int v1, int material, boolean interior) {
            this(dir, plane, u0, v0, u1, v1, material, interior, u0, v0, u1, v1);
        }
    }

    public static List<Face> faces(byte[] vox, boolean[] seeThrough) {
        return faces(vox, seeThrough, null);
    }

    /**
     * @param seeThrough indexed by 1-based palette index; true for glass-like materials (may be null)
     * @param framed     indexed by 1-based palette index; true for materials whose texture has a frame
     *                   (glass): the frame is drawn along the outline of each flat region of the carved
     *                   shape instead of at the block edges. Texture coordinates {@code tu0..tv1} of the
     *                   region's edge cells are moved onto the texture's border texels (may be null).
     */
    /**
     * Whether a framed face continues into the neighbouring block: voxel (x, y, z) lies just outside this
     * block (one coordinate is -1 or 16), material is our 1-based palette index, dir the face direction.
     */
    public interface Edge {
        boolean continues(int x, int y, int z, int material, int dir);

        /**
         * Whether the voxel just outside this block (one coordinate -1 or 16) hides our face of the given
         * see-through material: the neighbouring block holds the same material there (glass against glass,
         * like vanilla), so no face is drawn on the seam.
         */
        default boolean hides(int x, int y, int z, int material) {
            return false;
        }
    }

    public static List<Face> faces(byte[] vox, boolean[] seeThrough, boolean[] framed) {
        return faces(vox, seeThrough, framed, null, false);
    }

    /**
     * @param edge      null: the block border is a region border (one frame per block)
     * @param frameless true: framed materials get no frame at all (every cell uses an inner texel)
     */
    public static List<Face> faces(byte[] vox, boolean[] seeThrough, boolean[] framed, Edge edge, boolean frameless) {
        int[] modes = null;
        if (framed != null) {
            modes = new int[framed.length];
            for (int m = 0; m < framed.length; m++) {
                modes[m] = !framed[m] ? TextureStyle.GRID : frameless ? TextureStyle.NONE
                        : edge != null ? TextureStyle.OUTLINE : TextureStyle.PER_BLOCK;
            }
        }
        return faces(vox, seeThrough, modes, edge);
    }

    /**
     * @param modes frame mode per (1-based) material index ({@link TextureStyle}: OUTLINE, PER_BLOCK, NONE
     *              re-map texture coordinates; GRID / DEFAULT keep the block grid); null = all GRID
     * @param edge  neighbours: glass seams and OUTLINE frames continuing into the next block
     */
    public static List<Face> faces(byte[] vox, boolean[] seeThrough, int[] modes, Edge edge) {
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
                                boolean seam = edge != null && seeThrough != null && m < seeThrough.length && seeThrough[m]
                                        && edge.hides(nx, ny, nz, m);
                                vis = seam ? 0 : m;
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
                if (modes != null) frame(mask, n, modes, d, s, plane, interior, out, edge);
                greedy(mask, n, (u0, v0, u1, v1, m) -> out.add(new Face(d, plane, u0, v0, u1, v1, m, interior)));
            }
        }
        return out;
    }

    /**
     * Edge cells of framed regions: emitted one by one with texture coordinates on the border texels
     * (column 0 / 15, row 0 / 15) and removed from the mask. Inner cells keep their position as texture
     * coordinate (always 1..14, i.e. inside the frame), so they still merge greedily.
     */
    static void frame(int[] mask, int n, int[] modes, int dir, int slice, int plane, boolean interior, List<Face> out,
                      Edge edgeTest0) {
        int axis = AXIS[dir], ua = PLANE[axis][0], va = PLANE[axis][1];
        int[] c = new int[3];
        int[] edge = new int[n * n];
        for (int v = 0; v < n; v++)
            for (int u = 0; u < n; u++) {
                int m = mask[u + n * v];
                if (m == 0 || m >= modes.length) continue;
                int mode = modes[m];
                if (mode != TextureStyle.OUTLINE && mode != TextureStyle.PER_BLOCK && mode != TextureStyle.NONE
                        && mode != TextureStyle.BANDS) continue;
                boolean frameless = mode == TextureStyle.NONE;
                Edge edgeTest = mode == TextureStyle.OUTLINE || mode == TextureStyle.BANDS ? edgeTest0 : null;
                // bands: on side faces the in-plane axis that is not Y never gets a border
                boolean bandU = mode == TextureStyle.BANDS && axis != 1 && ua != 1;
                boolean bandV = mode == TextureStyle.BANDS && axis != 1 && va != 1;
                boolean l, r, dn, up;
                if (frameless) {
                    l = r = dn = up = false;
                } else {
                    l = u == 0 ? !cont(edgeTest, c, axis, slice, ua, -1, va, v, m, dir) : mask[u - 1 + n * v] != m;
                    r = u == n - 1 ? !cont(edgeTest, c, axis, slice, ua, n, va, v, m, dir) : mask[u + 1 + n * v] != m;
                    dn = v == 0 ? !cont(edgeTest, c, axis, slice, va, -1, ua, u, m, dir) : mask[u + n * (v - 1)] != m;
                    up = v == n - 1 ? !cont(edgeTest, c, axis, slice, va, n, ua, u, m, dir) : mask[u + n * (v + 1)] != m;
                    if (bandU) l = r = false;
                    if (bandV) dn = up = false;
                }
                // cells on the block border need a remap even without a frame (texels 0 / 15 are frame texels)
                boolean border = u == 0 || u == n - 1 || v == 0 || v == n - 1;
                // inner (concave) corner: both sides continue but the diagonal cell is open -> corner texel
                int cu = 0, cv = 0;
                if (!frameless && !(l || r || dn || up)) {
                    for (int dv = -1; dv <= 1 && cu == 0; dv += 2)
                        for (int du = -1; du <= 1; du += 2) {
                            int x = u + du, y = v + dv;
                            if (x < 0 || y < 0 || x >= n || y >= n) continue; // diagonal in another block: unknown
                            if (mask[x + n * y] != m) {
                                cu = du;
                                cv = dv;
                                break;
                            }
                        }
                    if (bandU) cu = 0;
                    if (bandV) cv = 0;
                    if (cu == 0 && cv == 0) cu = cv = 0;
                }
                if (!(l || r || dn || up || border || cu != 0)) continue;
                int tu = l ? 0 : r ? n - 1 : cu < 0 ? 0 : cu > 0 ? n - 1 : Math.max(1, Math.min(n - 2, u));
                int tv = dn ? 0 : up ? n - 1 : cv < 0 ? 0 : cv > 0 ? n - 1 : Math.max(1, Math.min(n - 2, v));
                edge[u + n * v] = 1 + (tu | tv << 8);
            }
        for (int v = 0; v < n; v++)
            for (int u = 0; u < n; u++) {
                int e = edge[u + n * v];
                if (e == 0) continue;
                int tu = (e - 1) & 0xFF, tv = (e - 1) >> 8;
                out.add(new Face(dir, plane, u, v, u + 1, v + 1, mask[u + n * v], interior, tu, tv, tu + 1, tv + 1));
                mask[u + n * v] = 0;
            }
    }

    private static boolean cont(Edge e, int[] c, int axis, int slice, int outAxis, int outVal, int inAxis, int inVal,
                                int m, int dir) {
        if (e == null) return false;
        c[axis] = slice;
        c[outAxis] = outVal;
        c[inAxis] = inVal;
        return e.continues(c[0], c[1], c[2], m, dir);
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
