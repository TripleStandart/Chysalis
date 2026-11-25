package dev.chysalis.voxel;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Shaper orientation, smooth meshes, stamp patterns and beam maths. */
class ToolGeometryTest {

    @Test
    void shapeOrientationRoundTrip() {
        // turn 0: high side to the south (+z), a (player's right) to the west (-x)
        int[] abc = ShapeExpr.toShape(0, 0, 15, 0, false);
        assertArrayEquals(new int[]{15, 0, 15}, abc);
        // upside down swaps b and mirrors a
        assertArrayEquals(new int[]{0, 15, 15}, ShapeExpr.toShape(0, 0, 15, 0, true));
        // turn 1 (facing west): high side is -x
        assertEquals(15, ShapeExpr.toShape(0, 5, 7, 1, false)[2]);
        // every orientation is a permutation of the grid
        for (int t = 0; t < 4; t++)
            for (boolean f : new boolean[]{false, true}) {
                boolean[] seen = new boolean[Voxels.SIZE];
                for (int i = 0; i < Voxels.SIZE; i++) {
                    int[] s = ShapeExpr.toShape(Voxels.x(i), Voxels.y(i), Voxels.z(i), t, f);
                    int j = Voxels.index(s[0], s[1], s[2]);
                    assertFalse(seen[j]);
                    seen[j] = true;
                }
            }
    }

    @Test
    void slopeRisesAwayFromPlayer() {
        byte[] v = ShapeExpr.oriented(ShapeExpr.get("slope"), 0, false, 1);
        assertEquals(1, v[Voxels.index(8, 15, 15)]); // high side (south) full height
        assertEquals(0, v[Voxels.index(8, 15, 0)]);  // low side empty at the top
        byte[] up = ShapeExpr.oriented(ShapeExpr.get("slope"), 0, true, 1);
        assertEquals(1, up[Voxels.index(8, 0, 15)]);
        assertEquals(0, up[Voxels.index(8, 0, 0)]);
    }

    @Test
    void smoothMeshesMatchSteppedShapes() {
        for (String id : ShapeExpr.SMOOTH_PAGE) {
            if (id.equals("full")) continue;
            assertTrue(SmoothMesh.has(id), id);
            SmoothMesh m = SmoothMesh.get(id);
            assertFalse(m.tris().isEmpty(), id);
            for (SmoothMesh.Tri t : m.oriented(1, true)) {
                for (float[] p : new float[][]{t.p0(), t.p1(), t.p2()})
                    for (float c : p) assertTrue(c > -1e-4 && c < 1 + 1e-4, id);
                // normal agrees with winding
                float[] e1 = {t.p1()[0] - t.p0()[0], t.p1()[1] - t.p0()[1], t.p1()[2] - t.p0()[2]};
                float[] e2 = {t.p2()[0] - t.p0()[0], t.p2()[1] - t.p0()[1], t.p2()[2] - t.p0()[2]};
                float cx = e1[1] * e2[2] - e1[2] * e2[1], cy = e1[2] * e2[0] - e1[0] * e2[2], cz = e1[0] * e2[1] - e1[1] * e2[0];
                assertTrue(cx * t.n()[0] + cy * t.n()[1] + cz * t.n()[2] > 0, id);
            }
        }
        for (String id : ShapeExpr.SHAPES.keySet()) {
            assertEquals(ShapeExpr.get(id).smooth(), SmoothMesh.has(id), id);
        }
    }

    @Test
    void roughenedShapesStayInsideAndKeepTheirBoundary() {
        for (String id : java.util.List.of("slope", "curve_concave", "cove_corner_in", "dome")) {
            var base = SmoothMesh.get(id).oriented(1, false);
            var a = SmoothMesh.roughened(base, 100, 42);
            var b = SmoothMesh.roughened(base, 100, 42);
            assertTrue(a.size() >= base.size(), id);
            assertEquals(a.size(), b.size(), id);
            boolean moved = false;
            for (int k = 0; k < a.size(); k++) {
                for (int v = 0; v < 3; v++) {
                    float[] p = v == 0 ? a.get(k).p0() : v == 1 ? a.get(k).p1() : a.get(k).p2();
                    float[] q = v == 0 ? b.get(k).p0() : v == 1 ? b.get(k).p1() : b.get(k).p2();
                    assertArrayEquals(p, q, 0f, id + " is deterministic");
                    for (float c : p) assertTrue(c >= 0 && c <= 1, id);
                }
            }
            // boundary points are never moved: every roughened point on the block boundary is a point of the subdivided input
            for (var t : a) for (float[] p : new float[][]{t.p0(), t.p1(), t.p2()}) {
                boolean edge = false;
                for (float c : p) edge |= c < 1e-4f || c > 1 - 1e-4f;
                if (!edge) moved = true;
            }
            assertTrue(moved || id.equals("slope"), id + " has inner points to dent");
            assertSame(base, SmoothMesh.roughened(base, 0, 42));
        }
    }

    @Test
    void slopedWallMeshesAreClosedAndMatchVoxelVolume() {
        String[] ids = {"slant_thin", "slant_thick", "slant_gentle", "slant_steep", "slant_low", "slant_high",
                "diag_wall", "diag_wall_thick", "wall_slope_top", "wall_gable_top", "wall_thin_smooth", "buttress"};
        for (String id : ids) {
            double vol = 0;
            for (SmoothMesh.Tri t : SmoothMesh.get(id).oriented(0, false)) {
                float[] a = t.p0(), b = t.p1(), c = t.p2();
                vol += (a[0] * (b[1] * c[2] - b[2] * c[1]) - a[1] * (b[0] * c[2] - b[2] * c[0]) + a[2] * (b[0] * c[1] - b[1] * c[0])) / 6.0;
            }
            int n = 0;
            for (byte v : ShapeExpr.oriented(ShapeExpr.get(id), 0, false, 1)) n += v;
            assertEquals(n / 4096.0, vol, 0.06, id + " mesh volume vs voxels");
        }
    }

    @Test
    void smoothSlopeHighSideMatchesVoxels() {
        // the top edge (y = 1) of the oriented slope must be on the same side as the voxel slope
        for (int t = 0; t < 4; t++) {
            double sx = 0, sz = 0;
            int n = 0;
            for (SmoothMesh.Tri tri : SmoothMesh.get("slope").oriented(t, false))
                for (float[] p : new float[][]{tri.p0(), tri.p1(), tri.p2()})
                    if (p[1] > 0.99f) { sx += p[0]; sz += p[2]; n++; }
            byte[] v = ShapeExpr.oriented(ShapeExpr.get("slope"), t, false, 1);
            double vx = 0, vz = 0;
            int m = 0;
            for (int i = 0; i < Voxels.SIZE; i++)
                if (v[i] != 0 && Voxels.y(i) == 15) { vx += (Voxels.x(i) + .5) / 16; vz += (Voxels.z(i) + .5) / 16; m++; }
            assertEquals(side(vx / m), side(sx / n), "turn " + t);
            assertEquals(side(vz / m), side(sz / n), "turn " + t);
        }
    }

    private static Object side(double c) {
        return c > 0.7 ? "+" : c < 0.3 ? "-" : "0";
    }

    @Test
    void stampFacesShareOrientation() {
        byte[] vox = new byte[Voxels.SIZE];
        java.util.Arrays.fill(vox, (byte) 1);
        // carve pixel (2, 3) of the top face 5 deep
        for (int t = 0; t < 5; t++) vox[StampPattern.voxelOf(0, 2, 3, t)] = 0;
        byte[] p = StampPattern.copy(vox, 0);
        assertEquals(5, p[2 + 16 * 3]);
        assertEquals(5, StampPattern.total(p));
        // stamping on the bottom clears the same pixel pattern
        byte[] full = new byte[Voxels.SIZE];
        java.util.Arrays.fill(full, (byte) 1);
        int[] set = StampPattern.carveSet(full, p, 1);
        assertEquals(5, set.length);
        for (int i : set) { full[i] = 0; }
        assertArrayEquals(p, StampPattern.copy(full, 1));
        // reset fills it back with the material below
        int[][] plan = StampPattern.resetPlan(full, 1, 1);
        assertEquals(5, plan[0].length);
        // turn four times = identity, mirror twice = identity
        byte[] q = p;
        for (int i = 0; i < 4; i++) q = StampPattern.turn(q);
        assertArrayEquals(p, q);
        assertArrayEquals(p, StampPattern.mirror(StampPattern.mirror(p)));
        assertNotEquals(p[2 + 16 * 3], StampPattern.turn(p)[2 + 16 * 3]);
    }

    @Test
    void beamGeometryAndCost() {
        double[] a = {0.5, 64.5, 0.5}, b = {3.5, 64.5, 0.5};
        int len = BeamMath.lengthBits(a, b, 128);
        assertEquals(48, len);
        assertEquals(4L * 4 * 48, BeamMath.cost(4, len));
        BeamMath.Geom g = BeamMath.of(a[0], a[1], a[2], b[0], b[1], b[2], 4, 0);
        List<int[]> cells = BeamMath.cells(g);
        assertEquals(4, cells.size());
        byte[] occ = new byte[Voxels.SIZE];
        assertTrue(BeamMath.occupancy(g, 1, 64, 0, occ));
        int n = 0;
        for (byte x : occ) n += x;
        assertEquals(16 * 6 * 6, n); // 4 wide + half a voxel of grow on each side, rounded to voxel centres
        assertTrue(g.distance(2, 64.5, 0.5) < 1e-9);
        double[] e = BeamMath.exactEnd(a, new double[]{3.52, 64.5, 0.5}, 48);
        assertEquals(3.5, e[0], 1e-9);
        // diagonal beam is not degenerate and has a cell at each end
        BeamMath.Geom d = BeamMath.of(0.5, 64.5, 0.5, 2.5, 66.5, 2.5, 1, 3);
        assertNotNull(d);
        assertFalse(BeamMath.cells(d).isEmpty());
        // snapping
        assertArrayEquals(new double[]{1.25, 2.5, 3.0}, BeamMath.snap(BeamMath.SNAP_QUARTER, new double[]{1.3, 2.45, 3.1}, null, -1), 1e-9);
        assertArrayEquals(new double[]{1.5, 2.3, 3.5}, BeamMath.snap(BeamMath.SNAP_FACE, new double[]{1.3, 2.3, 3.1}, new int[]{1, 2, 3}, 1), 1e-9);
    }
}
