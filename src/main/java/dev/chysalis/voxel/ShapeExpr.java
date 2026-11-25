package dev.chysalis.voxel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Block Shaper's shapes (spec section 12.3). Shape space: a = to the player's right, b = up,
 * c = towards the high side (away from the player); a, b, c in 0..15.
 *
 * <p>Orientation (turn 0..3, flip = upside down) maps shape space to block space. With turn 0 the high
 * side c points south (+Z) and a (the player's right when looking south) points west (-X); each turn
 * rotates a quarter turn the way the player turns (south, west, north, east = Minecraft yaw / 90).
 * Upside down is a half turn around the c axis.
 */
public final class ShapeExpr {
    @FunctionalInterface
    public interface Expr { boolean test(int a, int b, int c); }

    /** smooth = has a smooth mesh (SmoothMesh); every shape also has a stepped (voxel) form. */
    public record Shape(String id, String label, boolean smooth, Expr expr) {}

    private static double sq(double v) { return v * v; }

    public static final Map<String, Shape> SHAPES = new LinkedHashMap<>();

    private static void add(String id, String label, boolean smooth, Expr e) {
        SHAPES.put(id, new Shape(id, label, smooth, e));
    }

    static {
        add("full", "Full block (restore)", false, (a, b, c) -> true);
        add("slope", "Slope 45", true, (a, b, c) -> b <= c);
        add("gentle_low", "Gentle 1:2 (low)", true, (a, b, c) -> b <= Math.floorDiv(c, 2));
        add("gentle_high", "Gentle 1:2 (high)", true, (a, b, c) -> b <= 8 + Math.floorDiv(c, 2));
        int[] base = {0, 4, 8, 12};
        for (int i = 0; i < 4; i++) {
            final int off = base[i];
            add("shallow_" + (i + 1), "Shallow 1:4 (" + (i + 1) + "/4)", true, (a, b, c) -> b <= off + Math.floorDiv(c, 4));
        }
        add("steep_low", "Steep 2:1 (lower)", true, (a, b, c) -> b < Math.min(16, 2 * c + 2));
        add("steep_high", "Steep 2:1 (upper)", true, (a, b, c) -> b < 2 * c - 14);
        add("stairs_2", "Stairs", false, (a, b, c) -> b < 8 || c >= 8);
        add("stairs_4", "Fine stairs", false, (a, b, c) -> b <= 4 * Math.floorDiv(c, 4) + 3);
        add("stairs_8", "Tiny stairs", false, (a, b, c) -> b <= 2 * Math.floorDiv(c, 2) + 1);
        add("corner_out", "Outer corner", true, (a, b, c) -> b <= Math.min(a, c));
        add("corner_in", "Inner corner", true, (a, b, c) -> b <= Math.max(a, c));
        add("gable", "Gable 45", true, (a, b, c) -> b < 8.5 - Math.abs(a - 7.5));
        add("gable_steep", "Gable steep", true, (a, b, c) -> b < 16 - 2 * Math.abs(a - 7.5));
        add("pyramid", "Pyramid", true, (a, b, c) -> b < 8.5 - Math.max(Math.abs(a - 7.5), Math.abs(c - 7.5)));
        add("pyramid_tall", "Tall pyramid", true, (a, b, c) -> b < 16 - 2 * Math.max(Math.abs(a - 7.5), Math.abs(c - 7.5)));
        add("pillar_round", "Round pillar", true, (a, b, c) -> sq(a - 7.5) + sq(c - 7.5) <= 52);
        add("pillar_square", "Square pillar", false, (a, b, c) -> 4 <= a && a <= 11 && 4 <= c && c <= 11);
        add("pillar_thin", "Thin post", false, (a, b, c) -> 6 <= a && a <= 9 && 6 <= c && c <= 9);
        add("cone", "Cone", true, (a, b, c) -> Math.sqrt(sq(a - 7.5) + sq(c - 7.5)) <= 7.5 - b * 0.47);
        add("sphere", "Sphere", true, (a, b, c) -> sq(a - 7.5) + sq(b - 7.5) + sq(c - 7.5) <= 56);
        add("dome", "Dome", true, (a, b, c) -> sq(a - 7.5) + sq(b + 0.5) + sq(c - 7.5) <= 64);
        add("arch", "Arch", false, (a, b, c) -> !(sq(a - 7.5) + sq(b + 0.5) < 49));
        add("curve_convex", "Curve (round)", true, (a, b, c) -> sq(15.5 - c) + sq(b + 0.5) <= 256);
        add("curve_concave", "Curve (cove)", true, (a, b, c) -> sq(c + 0.5) + sq(b - 15.5) >= 225);
        // tub corners: join two coves meeting at 90 degrees (inner = bowl, outer = cove turned round a corner)
        add("cove_corner_in", "Cove, inner corner", true, (a, b, c) -> sq(a + 0.5) + sq(c + 0.5) + sq(b - 15.5) >= 225);
        add("cove_corner_out", "Cove, outer corner", true,
                (a, b, c) -> sq(Math.max(0, 16 - Math.sqrt(sq(15.5 - a) + sq(15.5 - c)))) + sq(b - 15.5) >= 225);
        add("wall_thin", "Thin wall", false, (a, b, c) -> 6 <= c && c <= 9);
        // sloped walls: carved from both sides (a tilted plate / band) - spec addendum 0.2.7
        add("slant_thin", "Sloped wall 45 (thin)", true, (a, b, c) -> Math.abs(b - c) < 4);
        add("slant_thick", "Sloped wall 45 (thick)", true, (a, b, c) -> Math.abs(b - c) < 7);
        add("slant_gentle", "Sloped wall 1:2", true, (a, b, c) -> Math.abs(b - (c * 0.5 + 4)) < 4);
        add("slant_steep", "Sloped wall 2:1", true, (a, b, c) -> Math.abs(b - (2 * c - 7.5)) < 7);
        add("slant_low", "Sloped plate (low)", true, (a, b, c) -> b <= c && b > c - 5);
        add("slant_high", "Sloped plate (high)", true, (a, b, c) -> b >= c && b < c + 5);
        add("diag_wall", "Diagonal wall", true, (a, b, c) -> Math.abs(a - c) < 4);
        add("diag_wall_thick", "Diagonal wall (thick)", true, (a, b, c) -> Math.abs(a - c) < 7);
        add("wall_slope_top", "Wall, sloped top", true, (a, b, c) -> 4 <= c && c <= 11 && b <= a);
        add("wall_gable_top", "Wall, gable top", true, (a, b, c) -> 4 <= c && c <= 11 && b < 16 - Math.abs(2 * a - 15) * 0.5);
        add("wall_thin_smooth", "Wall (half)", true, (a, b, c) -> 4 <= c && c <= 11);
        add("buttress", "Buttress", true, (a, b, c) -> 4 <= a && a <= 11 && b <= 15 - c);
    }

    /** Shape groups for the menu (collapsible); a shape shows in a page only if it has that form. */
    public static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();

    static {
        GROUPS.put("basic", List.of("full"));
        GROUPS.put("slopes", List.of("slope", "gentle_low", "gentle_high", "shallow_1", "shallow_2", "shallow_3",
                "shallow_4", "steep_low", "steep_high"));
        GROUPS.put("sloped_walls", List.of("slant_thin", "slant_thick", "slant_gentle", "slant_steep", "slant_low",
                "slant_high", "diag_wall", "diag_wall_thick", "buttress"));
        GROUPS.put("corners", List.of("corner_out", "corner_in"));
        GROUPS.put("roofs", List.of("gable", "gable_steep", "pyramid", "pyramid_tall"));
        GROUPS.put("curves", List.of("curve_convex", "curve_concave", "cove_corner_in", "cove_corner_out", "arch"));
        GROUPS.put("round", List.of("pillar_round", "cone", "sphere", "dome"));
        GROUPS.put("stairs", List.of("stairs_2", "stairs_4", "stairs_8"));
        GROUPS.put("walls", List.of("wall_thin", "wall_thin_smooth", "wall_slope_top", "wall_gable_top",
                "pillar_square", "pillar_thin"));
    }

    /** Smooth page: Full block first, then the smooth shapes in the spec's order. */
    public static final List<String> SMOOTH_PAGE = List.of("full", "slope", "gentle_low", "gentle_high",
            "shallow_1", "shallow_2", "shallow_3", "shallow_4", "steep_low", "steep_high", "corner_out", "corner_in",
            "gable", "gable_steep", "pyramid", "pyramid_tall", "curve_convex", "curve_concave", "cove_corner_in", "cove_corner_out", "pillar_round",
            "cone", "sphere", "dome", "slant_thin", "slant_thick", "slant_gentle", "slant_steep", "slant_low",
            "slant_high", "diag_wall", "diag_wall_thick", "buttress", "wall_thin_smooth", "wall_slope_top",
            "wall_gable_top");
    /** Stepped page: every shape in table order. */
    public static final List<String> STEPPED_PAGE = Collections.unmodifiableList(new ArrayList<>(SHAPES.keySet()));

    private ShapeExpr() {}

    public static Shape get(String id) {
        return SHAPES.get(id);
    }

    /** Shapes of a group available on a page. */
    public static List<String> groupOnPage(String group, boolean smooth) {
        List<String> page = page(smooth);
        List<String> out = new ArrayList<>();
        for (String id : GROUPS.getOrDefault(group, List.of())) if (page.contains(id)) out.add(id);
        return out;
    }

    public static List<String> page(boolean smooth) {
        return smooth ? SMOOTH_PAGE : STEPPED_PAGE;
    }

    /** Voxelises a shape (identity orientation: a = x, b = y, c = z) into a 0/1 array. */
    public static byte[] voxelise(Shape s) {
        byte[] v = new byte[Voxels.SIZE];
        for (int z = 0; z < 16; z++)
            for (int y = 0; y < 16; y++)
                for (int x = 0; x < 16; x++)
                    if (s.expr().test(x, y, z)) v[Voxels.index(x, y, z)] = 1;
        return v;
    }

    /**
     * Shape space coordinates of block voxel (x, y, z) under an orientation: {a, b, c}.
     * Inverse of the placement transform (see class doc); exact because the grid is symmetric.
     */
    public static int[] toShape(int x, int y, int z, int turn, boolean flip) {
        // block-centred, doubled so the half-voxel offsets stay integers
        int px = 2 * x - 15, py = 2 * y - 15, pz = 2 * z - 15;
        // undo the turn (rotation around Y by -turn quarter turns)
        int t = Math.floorMod(-turn, 4);
        int[] cos = {1, 0, -1, 0}, sin = {0, 1, 0, -1};
        int rx = px * cos[t] - pz * sin[t];
        int rz = px * sin[t] + pz * cos[t];
        int ry = py;
        if (flip) { rx = -rx; ry = -ry; }
        // shape a runs along -x at turn 0
        int sa = -rx, sb = ry, sc = rz;
        return new int[]{(sa + 15) / 2, (sb + 15) / 2, (sc + 15) / 2};
    }

    /**
     * Oriented voxel mask of a shape (1 = keep). detail = voxel step of the stepped shaper (1, 2 or 4):
     * shape coordinates are snapped down to multiples of it before evaluating.
     */
    public static byte[] oriented(Shape s, int turn, boolean flip, int detail) {
        int d = detail == 2 || detail == 4 ? detail : 1;
        byte[] v = new byte[Voxels.SIZE];
        for (int z = 0; z < 16; z++)
            for (int y = 0; y < 16; y++)
                for (int x = 0; x < 16; x++) {
                    int[] abc = toShape(x, y, z, turn, flip);
                    int a = abc[0] / d * d, b = abc[1] / d * d, c = abc[2] / d * d;
                    if (d > 1) {
                        // evaluate at the cell's middle so a coarse step stays centred
                        a += (d - 1) / 2;
                        b += (d - 1) / 2;
                        c += (d - 1) / 2;
                    }
                    if (s.expr().test(a, b, c)) v[Voxels.index(x, y, z)] = 1;
                }
        return v;
    }

    /** Orientation from a placing player: yaw in degrees (Minecraft) and whether the underside was clicked. */
    public static int turnFromYaw(float yaw) {
        return Math.floorMod(Math.round(yaw / 90f), 4);
    }
}
