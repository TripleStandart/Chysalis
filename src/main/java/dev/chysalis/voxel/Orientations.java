package dev.chysalis.voxel;

/**
 * The 24 texture orientations used for beams (and sideways logs), PORTING_GUIDE section 8.
 * orientation = tumble * 4 + spin; tumble picks which source face lands on top
 * (identity, X90, X180, X270, Z90, Z270), spin rotates around the beam axis.
 * For every visual face f this yields the source tile face and clockwise quarter turns.
 * Faces use the guide's order: 0 = +Y, 1 = -Y, 2 = +X, 3 = -X, 4 = +Z, 5 = -Z.
 */
public final class Orientations {
    public static final int COUNT = 24;

    static final int[][] FACE_N = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    static final int[][] IMG_RIGHT = {{1, 0, 0}, {1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {-1, 0, 0}, {1, 0, 0}};
    static final int[][] IMG_UP = {{0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}};

    /** Source face and quarter turns per visual face. */
    public record Table(int[] src, int[] turns) {}

    private static final Table[] TABLES = new Table[COUNT];

    static {
        for (int o = 0; o < COUNT; o++) TABLES[o] = compute(o / 4, o % 4);
    }

    private Orientations() {}

    public static Table get(int orientation) {
        return TABLES[Math.floorMod(orientation, COUNT)];
    }

    private static int[] rotX(int[] v) { return new int[]{v[0], -v[2], v[1]}; }
    private static int[] rotY(int[] v) { return new int[]{v[2], v[1], -v[0]}; }
    private static int[] rotZ(int[] v) { return new int[]{-v[1], v[0], v[2]}; }

    private static int[] tumble(int t, int[] v) {
        return switch (t) {
            case 0 -> v;
            case 1 -> rotX(v);
            case 2 -> rotX(rotX(v));
            case 3 -> rotX(rotX(rotX(v)));
            case 4 -> rotZ(v);
            default -> rotZ(rotZ(rotZ(v)));
        };
    }

    private static int[] apply(int tumble, int spin, int[] v) {
        int[] r = tumble(tumble, v);
        for (int i = 0; i < spin; i++) r = rotY(r);
        return r;
    }

    private static int dot(int[] a, int[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static boolean eq(int[] a, int[] b) { return a[0] == b[0] && a[1] == b[1] && a[2] == b[2]; }

    private static Table compute(int tumble, int spin) {
        int[] src = new int[6], turns = new int[6];
        for (int s = 0; s < 6; s++) {
            int[] mn = apply(tumble, spin, FACE_N[s]);
            int f = -1;
            for (int k = 0; k < 6; k++) if (eq(FACE_N[k], mn)) f = k;
            src[f] = s;
            int[] up = apply(tumble, spin, IMG_UP[s]);
            int x = dot(up, IMG_RIGHT[f]), y = dot(up, IMG_UP[f]);
            turns[f] = y == 1 ? 0 : x == 1 ? 1 : y == -1 ? 2 : 3;
        }
        return new Table(src, turns);
    }
}
