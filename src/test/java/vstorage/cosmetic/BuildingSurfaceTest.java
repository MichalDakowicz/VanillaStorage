package vstorage.cosmetic;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BuildingSurfaceTest {
    @Test
    void isolatedShapesHaveTheirRealExposedAreaAndNoStretchedTexels() {
        int[] shapes = {255, 51, 204, 187, 251, 179};
        int[] areas = {1536, 1024, 1024, 1408, 1536, 1280};
        for (int i = 0; i < shapes.length; i++) {
            var mesh = BuildingSurface.mesh(BuildingVolume.isolated(shapes[i]));
            assertEquals(areas[i], mesh.stream().mapToInt(q -> area(q.patch())).sum());
            for (var quad : mesh) assertScale(quad.patch());
            assertTrue(mesh.size() <= 256, "unbounded isolated shape geometry");
        }
        assertEquals(6, BuildingSurface.mesh(BuildingVolume.isolated(255)).size());
        assertEquals(14, BuildingSurface.mesh(BuildingVolume.isolated(51)).size());
    }

    @Test
    void fullBlockJoinsOnlyTheMatchingHalfOfItsTallSideToABottomSlab() {
        var volume = BuildingVolume.capture((x, y, z) -> y == 0 && z == 0
                ? x == 0 ? 255 : x == 1 ? 51 : 0 : 0);
        var front = plane(volume, BuildingSurface.Face.NORTH, 0);
        var patches = SurfaceFrame.mesh(front.mask());
        assertEquals(BaseCoatTile.INTERIOR, covering(patches, 0, 12).tile());
        assertEquals(BaseCoatTile.COLUMN, covering(patches, 0, 2).tile());
        assertNotEquals(BaseCoatTile.INTERIOR,
                covering(SurfaceFrame.mesh(plane(volume, BuildingSurface.Face.UP, 16).mask()), 15, 8).tile());
        assertEquals(128, SurfaceFrame.mesh(plane(volume, BuildingSurface.Face.EAST, 16).mask())
                .stream().mapToInt(BuildingSurfaceTest::area).sum(), "buried half of the contact face must disappear");
    }

    @Test
    void topSlabJoinsTheUpperHalfAndJoinsAreSymmetric() {
        for (int slab : new int[] {51, 204}) {
            var full = BuildingVolume.capture((x, y, z) -> y == 0 && z == 0
                    ? x == 0 ? 255 : x == 1 ? slab : 0 : 0);
            var other = BuildingVolume.capture((x, y, z) -> y == 0 && z == 0
                    ? x == 0 ? slab : x == -1 ? 255 : 0 : 0);
            int v = slab == 51 ? 12 : 4;
            assertEquals(BaseCoatTile.INTERIOR,
                    covering(SurfaceFrame.mesh(plane(full, BuildingSurface.Face.NORTH, 0).mask()), 0, v).tile());
            assertEquals(BaseCoatTile.INTERIOR,
                    covering(SurfaceFrame.mesh(plane(other, BuildingSurface.Face.NORTH, 0).mask()), 15, v).tile());
        }
    }

    @Test
    void slabRowsAndStairElementsDoNotKeepInternalFrameSeams() {
        var slabRow = BuildingVolume.capture((x, y, z) -> y == 0 && z == 0 ? 51 : 0);
        var top = SurfaceFrame.mesh(plane(slabRow, BuildingSurface.Face.UP, 8).mask());
        assertEquals(BaseCoatTile.ROW, covering(top, 0, 8).tile());
        var stair = BuildingVolume.isolated(187);
        var back = SurfaceFrame.mesh(plane(stair, BuildingSurface.Face.EAST, 16).mask());
        assertEquals(1, back.size(), "coplanar back of both native stair elements is one framed face");
        var tread = plane(stair, BuildingSurface.Face.UP, 8);
        assertEquals(128, SurfaceFrame.mesh(tread.mask()).stream().mapToInt(BuildingSurfaceTest::area).sum());
    }

    @Test
    void randomSurfaceRegionsAreCoveredExactlyOnceAndUvScaleStaysOneToOne() {
        var random = new Random(130065);
        for (int trial = 0; trial < 2048; trial++) {
            int mask = random.nextInt(65536);
            int[] covered = new int[256];
            for (var patch : SurfaceFrame.mesh(mask)) {
                assertScale(patch);
                for (int y = patch.y0(); y < patch.y1(); y++) for (int x = patch.x0(); x < patch.x1(); x++) covered[x + 16 * y]++;
            }
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                assertEquals(SurfaceFrame.inside(mask, x, y) ? 1 : 0, covered[x + 16 * y]);
            }
        }
    }

    @Test
    void faceWindingPointsOutwardInAllSixDirections() {
        for (var face : BuildingSurface.Face.values()) {
            int[] a = face.point(8, 0, 0), b = face.point(8, 0, 16), c = face.point(8, 16, 16);
            int[] ab = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
            int[] ac = {c[0] - a[0], c[1] - a[1], c[2] - a[2]};
            int[] cross = {ab[1] * ac[2] - ab[2] * ac[1], ab[2] * ac[0] - ab[0] * ac[2], ab[0] * ac[1] - ab[1] * ac[0]};
            assertEquals(face.sign, Integer.signum(cross[face.axis]));
        }
    }

    private static BuildingSurface.Plane plane(BuildingVolume volume, BuildingSurface.Face face, int depth) {
        return BuildingSurface.planes(volume).stream().filter(p -> p.face() == face && p.depth() == depth).findFirst().orElseThrow();
    }

    private static SurfaceFrame.Patch covering(List<SurfaceFrame.Patch> patches, int x, int y) {
        return patches.stream().filter(p -> x >= p.x0() && x < p.x1() && y >= p.y0() && y < p.y1()).findFirst().orElseThrow();
    }

    private static int area(SurfaceFrame.Patch patch) { return (patch.x1() - patch.x0()) * (patch.y1() - patch.y0()); }

    private static void assertScale(SurfaceFrame.Patch patch) {
        assertEquals(patch.x1() - patch.x0(), patch.u1() - patch.u0());
        assertEquals(patch.y1() - patch.y0(), patch.v1() - patch.v0());
        assertTrue(patch.u0() >= 0 && patch.u1() <= 16 && patch.v0() >= 0 && patch.v1() <= 16);
    }
}
