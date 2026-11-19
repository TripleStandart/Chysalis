package dev.chysalis.voxel;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Unit tests for the Minecraft-independent voxel core (milestone 2 of the porting guide). */
class VoxelCoreTest {

    @Test
    void indexRoundTrip() {
        for (int i = 0; i < Voxels.SIZE; i++) {
            assertEquals(i, Voxels.index(Voxels.x(i), Voxels.y(i), Voxels.z(i)));
        }
        assertEquals(1 + 16 * (2 + 16 * 3), Voxels.index(1, 2, 3));
    }

    @Test
    void brushCubeIsGridAligned() {
        int[] b = Brush.indices(5, 6, 7, 1, 4, Brush.Shape.CUBE);
        assertEquals(64, b.length);
        for (int i : b) {
            assertTrue(Voxels.x(i) >= 4 && Voxels.x(i) <= 7);
            assertTrue(Voxels.y(i) >= 4 && Voxels.y(i) <= 7);
            assertTrue(Voxels.z(i) >= 4 && Voxels.z(i) <= 7);
        }
    }

    @Test
    void brushFreeIsCentredAndClipped() {
        int[] b = Brush.indices(0, 0, 0, 1, 4, Brush.Shape.FREE);
        // lo = c - 2 -> -2..1, clipped to 0..1 on every axis
        assertEquals(8, b.length);
        assertEquals(1, Brush.indices(3, 3, 3, 0, 1, Brush.Shape.FREE).length);
    }

    @Test
    void brushSphereSizes() {
        assertEquals(1, Brush.indices(8, 8, 8, 1, 1, Brush.Shape.SPHERE).length, "r = 0.5: centre only");
        assertEquals(7, Brush.indices(8, 8, 8, 1, 2, Brush.Shape.SPHERE).length, "r = 1: centre + 6 neighbours");
    }

    @Test
    void brushColumnAndLayer() {
        int[] col = Brush.indices(3, 9, 3, Voxels.AXIS_Y, 2, Brush.Shape.COLUMN);
        assertEquals(2 * 2 * 16, col.length);
        int[] layer = Brush.indices(3, 9, 3, Voxels.AXIS_Y, 2, Brush.Shape.LAYER);
        assertEquals(16 * 16 * 2, layer.length);
        for (int i : layer) assertTrue(Voxels.y(i) == 8 || Voxels.y(i) == 9);
    }

    @Test
    void extrudeTowardRunsOneWayOnly() {
        int[] one = {Voxels.index(5, 5, 7)};
        int[] neg = Brush.extrudeToward(one, Voxels.AXIS_Z, -1);
        assertEquals(8, neg.length, "z 7..0");
        for (int i : neg) assertTrue(Voxels.z(i) <= 7);
        int[] pos = Brush.extrudeToward(one, Voxels.AXIS_Z, 1);
        assertEquals(9, pos.length, "z 7..15");
        for (int i : pos) assertTrue(Voxels.z(i) >= 7);
    }

    @Test
    void extrudeSweepsThroughBlock() {
        int[] one = {Voxels.index(2, 3, 4)};
        int[] ex = Brush.extrude(one, Voxels.AXIS_Z);
        assertEquals(16, ex.length);
        for (int i : ex) { assertEquals(2, Voxels.x(i)); assertEquals(3, Voxels.y(i)); }
        // duplicates along the axis collapse
        int[] two = {Voxels.index(2, 3, 4), Voxels.index(2, 3, 9)};
        assertEquals(16, Brush.extrude(two, Voxels.AXIS_Z).length);
    }

    @Test
    void cycles() {
        assertEquals(2, Brush.nextSize(1));
        assertEquals(1, Brush.nextSize(16));
        assertEquals(0, Brush.nextExtrude(8));
        assertEquals(Brush.Shape.CUBE, Brush.Shape.LAYER.next());
    }

    private static byte[] randomVox(long seed) {
        java.util.Random r = new java.util.Random(seed);
        byte[] v = new byte[Voxels.SIZE];
        for (int i = 0; i < v.length; i++) v[i] = (byte) (r.nextInt(4) == 0 ? 0 : 1 + r.nextInt(3));
        return v;
    }

    @Test
    void rotateFourTimesIsIdentity() {
        byte[] v = randomVox(1);
        for (int axis = 0; axis < 3; axis++) {
            assertArrayEquals(v, VoxelTransforms.rotate(v, axis, 4));
            assertArrayEquals(v, VoxelTransforms.rotate(VoxelTransforms.rotate(v, axis, 1), axis, 3));
            assertFalse(Arrays.equals(v, VoxelTransforms.rotate(v, axis, 1)));
        }
    }

    @Test
    void rotateAroundYMovesVoxelAsInLua() {
        byte[] v = new byte[Voxels.SIZE];
        v[Voxels.index(1, 2, 3)] = 1;
        byte[] r = VoxelTransforms.rotate(v, Voxels.AXIS_Y, 1);
        // Lua: around Y (x, y, z) -> (z, y, 15 - x)
        assertEquals(1, r[Voxels.index(3, 2, 14)]);
    }

    @Test
    void mirrorTwiceIsIdentity() {
        byte[] v = randomVox(2);
        for (int axis = 0; axis < 3; axis++) {
            assertArrayEquals(v, VoxelTransforms.mirror(VoxelTransforms.mirror(v, axis), axis));
        }
    }

    @Test
    void normalizeDropsUnusedAndRemaps() {
        VoxelGrid<String> g = VoxelGrid.empty();
        int stone = g.materialIndex("stone");
        int dirt = g.materialIndex("dirt");
        int glass = g.materialIndex("glass");
        assertEquals(3, glass);
        g.set(0, dirt);
        g.set(1, glass);
        assertEquals(2, g.normalize());
        assertEquals(List.of("dirt", "glass"), g.palette());
        assertEquals(1, g.get(0));
        assertEquals(2, g.get(1));
        assertNull(g.uniformMaterial());
        assertEquals(-1, stone - 2); // stone index was 1 and is gone now
    }

    @Test
    void uniformAndDominant() {
        VoxelGrid<String> g = VoxelGrid.filled("stone");
        assertEquals(Voxels.SIZE, g.normalize());
        assertEquals("stone", g.uniformMaterial());
        int d = g.materialIndex("dirt");
        for (int i = 0; i < 3000; i++) g.set(i, d);
        g.normalize();
        assertEquals("dirt", g.dominantMaterial());
        assertNull(g.uniformMaterial());
    }

    @Test
    void paletteLimit() {
        VoxelGrid<Integer> g = VoxelGrid.empty();
        for (int i = 0; i < 255; i++) assertEquals(i + 1, g.materialIndex(i));
        assertEquals(-1, g.materialIndex(999));
    }

    @Test
    void boxMesherFullAndExactVolume() {
        assertEquals(1, BoxMesher.boxes(VoxelGrid.filled("s").raw()).size());
        byte[] v = randomVox(3);
        int filled = 0;
        for (byte b : v) if (b != 0) filled++;
        int vol = 0;
        Set<Integer> covered = new HashSet<>();
        for (BoxMesher.Box b : BoxMesher.boxes(v)) {
            vol += b.volume();
            for (int z = b.z0(); z < b.z1(); z++)
                for (int y = b.y0(); y < b.y1(); y++)
                    for (int x = b.x0(); x < b.x1(); x++) {
                        int i = Voxels.index(x, y, z);
                        assertNotEquals(0, v[i]);
                        assertTrue(covered.add(i), "boxes overlap");
                    }
        }
        assertEquals(filled, vol);
    }

    @Test
    void faceMesherFullBlockHasSixFaces() {
        List<FaceMesher.Face> f = FaceMesher.faces(VoxelGrid.filled("s").raw(), null);
        assertEquals(6, f.size());
        for (FaceMesher.Face face : f) {
            assertEquals(16, face.u1() - face.u0());
            assertEquals(16, face.v1() - face.v0());
            assertFalse(face.interior());
        }
    }

    @Test
    void faceMesherCarvedNotch() {
        VoxelGrid<String> g = VoxelGrid.filled("s");
        g.set(Voxels.index(15, 15, 15), 0); // remove one corner voxel
        List<FaceMesher.Face> faces = FaceMesher.faces(g.raw(), null);
        long interior = faces.stream().filter(FaceMesher.Face::interior).count();
        assertEquals(3, interior, "a removed corner exposes three 1x1 inner faces");
        int area = faces.stream().mapToInt(f -> (f.u1() - f.u0()) * (f.v1() - f.v0())).sum();
        assertEquals(6 * 256, area, "surface area of a cube with a corner notch is unchanged");
    }

    @Test
    void glassSeamAndInnerCorner() {
        VoxelGrid<String> g = VoxelGrid.filled("glass");
        g.set(Voxels.index(0, 15, 0), 0); // notch: the top face gets an inner corner next to it
        boolean[] see = {false, true};
        FaceMesher.Edge eastIsGlass = new FaceMesher.Edge() {
            public boolean continues(int x, int y, int z, int m, int dir) { return false; }
            public boolean hides(int x, int y, int z, int m) { return x > 15; }
        };
        List<FaceMesher.Face> faces = FaceMesher.faces(g.raw(), see, see, eastIsGlass, false);
        assertTrue(faces.stream().noneMatch(f -> f.dir() == FaceMesher.EAST), "no face on the seam to the east glass");
        // cell (1,1) of the top face sits diagonally to the notch at (0,0): corner texel (0,0)
        assertTrue(faces.stream().anyMatch(f -> f.dir() == FaceMesher.UP && f.plane() == 16 && f.tu0() == 0 && f.tv0() == 0
                && f.u0() == 1 && f.v0() == 1), "inner corner gets the frame corner texel");
    }

    @Test
    void framedGlassBorderFollowsOutline() {
        // a glass slab 4 voxels high: the side faces get their frame at the slab's top edge, not at y = 15
        VoxelGrid<String> g = VoxelGrid.empty();
        int glass = g.materialIndex("glass");
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < 4; y++) g.set(Voxels.index(x, y, z), glass);
        boolean[] framed = {false, true};
        List<FaceMesher.Face> north = FaceMesher.faces(g.raw(), framed, framed).stream()
                .filter(f -> f.dir() == FaceMesher.NORTH).toList();
        int area = 0;
        for (FaceMesher.Face f : north) {
            area += (f.u1() - f.u0()) * (f.v1() - f.v0());
            if (f.v0() == 3) assertEquals(15, f.tv0(), "top row of the slab uses the frame row");
            if (f.v0() == 0) assertEquals(0, f.tv0(), "bottom row uses the bottom frame row");
            if (f.v0() > 0 && f.v0() < 3 && f.u0() > 0 && f.u1() < 16) assertEquals(f.v0(), f.tv0(), "inside keeps its texel");
        }
        assertEquals(16 * 4, area);
    }

    @Test
    void faceMesherGlassCulling() {
        VoxelGrid<String> g = VoxelGrid.empty();
        int glass = g.materialIndex("glass");
        int stone = g.materialIndex("stone");
        g.set(Voxels.index(5, 5, 5), glass);
        g.set(Voxels.index(6, 5, 5), glass);
        g.set(Voxels.index(7, 5, 5), stone);
        boolean[] see = {false, true, false};
        List<FaceMesher.Face> faces = FaceMesher.faces(g.raw(), see);
        // glass|glass culled; stone face towards glass drawn; glass face towards stone not drawn
        assertTrue(faces.stream().anyMatch(f -> f.dir() == FaceMesher.WEST && f.material() == stone));
        assertFalse(faces.stream().anyMatch(f -> f.dir() == FaceMesher.EAST && f.material() == glass && f.plane() == 7));
        assertFalse(faces.stream().anyMatch(f -> f.dir() == FaceMesher.EAST && f.plane() == 6));
    }

    @Test
    void traceHitsFirstSolidVoxel() {
        VoxelGrid<String> g = VoxelGrid.empty();
        int s = g.materialIndex("s");
        g.set(Voxels.index(8, 8, 3), s);
        g.set(Voxels.index(8, 8, 10), s);
        VoxelTrace.Hit h = VoxelTrace.trace(g.raw(), 8.5, 8.5, -5, 0, 0, 1, 100);
        assertNotNull(h);
        assertEquals(3, h.z());
        assertEquals(-1, h.nz());
        assertNull(VoxelTrace.trace(g.raw(), 2.5, 2.5, -5, 0, 0, 1, 100));
    }

    @Test
    void shapesVoxelise() {
        assertEquals(41, ShapeExpr.SHAPES.size());
        byte[] slope = ShapeExpr.voxelise(ShapeExpr.SHAPES.get("slope"));
        int n = 0;
        for (byte b : slope) n += b;
        assertEquals(16 * (16 * 17 / 2), n);
    }

    @Test
    void rleRoundTrip() {
        byte[] full = VoxelGrid.filled("s").raw();
        assertEquals(32, VoxelRle.encode(full).length);
        assertArrayEquals(full, VoxelRle.decode(VoxelRle.encode(full)));
        byte[] v = randomVox(4);
        assertArrayEquals(v, VoxelRle.decode(VoxelRle.encode(v)));
        assertNull(VoxelRle.decode(new byte[]{5, 1}));
    }

    @Test
    void twentyFourDistinctOrientations() {
        Set<String> seen = new HashSet<>();
        for (int o = 0; o < Orientations.COUNT; o++) {
            Orientations.Table t = Orientations.get(o);
            Set<Integer> srcs = new HashSet<>();
            for (int s : t.src()) srcs.add(s);
            assertEquals(6, srcs.size(), "every source face used once");
            seen.add(Arrays.toString(t.src()) + Arrays.toString(t.turns()));
        }
        assertEquals(24, seen.size());
        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5}, Orientations.get(0).src());
        assertArrayEquals(new int[]{0, 0, 0, 0, 0, 0}, Orientations.get(0).turns());
    }
}
