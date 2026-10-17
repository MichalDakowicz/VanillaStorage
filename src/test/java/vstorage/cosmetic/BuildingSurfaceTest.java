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
        var patches = front.mesh();
        assertEquals(BaseCoatTile.INTERIOR, covering(patches, 0, 12).tile());
        assertEquals(BaseCoatTile.COLUMN, covering(patches, 0, 2).tile());
        assertNotEquals(BaseCoatTile.INTERIOR,
                covering(plane(volume, BuildingSurface.Face.UP, 16).mesh(), 15, 8).tile());
        assertEquals(128, plane(volume, BuildingSurface.Face.EAST, 16).mesh()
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
                    covering(plane(full, BuildingSurface.Face.NORTH, 0).mesh(), 0, v).tile());
            assertEquals(BaseCoatTile.INTERIOR,
                    covering(plane(other, BuildingSurface.Face.NORTH, 0).mesh(), 15, v).tile());
        }
    }

    @Test
    void slabRowsAndStairElementsDoNotKeepInternalFrameSeams() {
        var slabRow = BuildingVolume.capture((x, y, z) -> y == 0 && z == 0 ? 51 : 0);
        var top = plane(slabRow, BuildingSurface.Face.UP, 8).mesh();
        assertEquals(BaseCoatTile.ROW, covering(top, 0, 8).tile());
        var stair = BuildingVolume.isolated(187);
        var back = plane(stair, BuildingSurface.Face.EAST, 16).mesh();
        assertEquals(1, back.size(), "coplanar back of both native stair elements is one framed face");
        var tread = plane(stair, BuildingSurface.Face.UP, 8);
        assertEquals(128, tread.mesh().stream().mapToInt(BuildingSurfaceTest::area).sum());
    }

    @Test
    void inwardStepFoldsLoseBothFrameStripsButOuterEdgesKeepTheirBorders() {
        for (int shape : new int[] {187, 251, 179}) for (boolean flipped : new boolean[] {false, true}) {
            for (int turns = 0; turns < 4; turns++) {
                var mesh = BuildingSurface.mesh(BuildingVolume.isolated(transformShape(shape, flipped, turns)));
                int z = shape == 179 ? 12 : 4;
                for (int band = 0; band < 2; band++) {
                    assertBorderAt(mesh, BuildingSurface.Face.UP, 8, 7 - band, z, flipped, turns, false);
                    assertBorderAt(mesh, BuildingSurface.Face.WEST, 8, z, 7 - band, flipped, turns, false);
                    assertBorderAt(mesh, BuildingSurface.Face.UP, 16, 8 + band, z, flipped, turns, true);
                    assertBorderAt(mesh, BuildingSurface.Face.WEST, 0, z, 8 + band, flipped, turns, true);
                    if (shape != 187) {
                        int x = shape == 179 ? 12 : 4;
                        assertBorderAt(mesh, BuildingSurface.Face.UP, 8, x, 7 - band, flipped, turns, false);
                        assertBorderAt(mesh, BuildingSurface.Face.NORTH, 8, 15 - x, 7 - band, flipped, turns, false);
                        assertBorderAt(mesh, BuildingSurface.Face.UP, 16, x, 8 + band, flipped, turns, true);
                        assertBorderAt(mesh, BuildingSurface.Face.NORTH, 0, 15 - x, 8 + band, flipped, turns, true);
                    }
                }
            }
        }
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
    void solidBackingSuppressesBordersWithoutEmittingHiddenSurfacePixels() {
        var random = new Random(140065);
        for (int trial = 0; trial < 2048; trial++) {
            int backing = random.nextInt(65536), visible = backing & random.nextInt(65536);
            int[] covered = new int[256];
            for (var patch : SurfaceFrame.mesh(visible, backing)) {
                assertScale(patch);
                for (int y = patch.y0(); y < patch.y1(); y++) for (int x = patch.x0(); x < patch.x1(); x++) covered[x + 16 * y]++;
            }
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                assertEquals(SurfaceFrame.inside(visible, x, y) ? 1 : 0, covered[x + 16 * y]);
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

    private static int transformShape(int shape, boolean flipped, int turns) {
        int result = 0;
        for (int z = 0; z < 2; z++) for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) {
            if ((shape & 1 << (x + 2 * y + 4 * z)) == 0) continue;
            int tx = x, tz = z;
            for (int i = 0; i < turns; i++) { int previousX = tx; tx = 1 - tz; tz = previousX; }
            result |= 1 << (tx + 2 * (flipped ? 1 - y : y) + 4 * tz);
        }
        return result;
    }

    private static void assertBorderAt(List<BuildingSurface.Quad> mesh, BuildingSurface.Face face,
            int depth, int u, int v, boolean flipped, int turns, boolean framed) {
        int[] vertex = face.point(depth, u, v);
        double[] point = {vertex[0], vertex[1], vertex[2]};
        point[face.uAxis] += face.uSign * 0.5;
        point[face.vAxis] += face.vSign * 0.5;
        if (flipped) {
            point[1] = 16 - point[1];
            face = switch (face) { case UP -> BuildingSurface.Face.DOWN; case DOWN -> BuildingSurface.Face.UP; default -> face; };
        }
        for (int i = 0; i < turns; i++) {
            double previousX = point[0]; point[0] = 16 - point[2]; point[2] = previousX;
            face = switch (face) {
                case NORTH -> BuildingSurface.Face.EAST; case EAST -> BuildingSurface.Face.SOUTH;
                case SOUTH -> BuildingSurface.Face.WEST; case WEST -> BuildingSurface.Face.NORTH; default -> face;
            };
        }
        var targetFace = face;
        int targetDepth = (int) point[face.axis];
        var patches = mesh.stream().filter(q -> q.face() == targetFace && q.depth() == targetDepth)
                .map(BuildingSurface.Quad::patch).toList();
        int targetU = (int) Math.floor(face.uSign > 0 ? point[face.uAxis] : 16 - point[face.uAxis]);
        int targetV = (int) Math.floor(face.vSign > 0 ? point[face.vAxis] : 16 - point[face.vAxis]);
        var patch = covering(patches, targetU, targetV);
        int textureU = patch.u0() + targetU - patch.x0(), textureV = patch.v0() + targetV - patch.y0();
        boolean borderU = textureU < 2 || textureU >= 14, borderV = textureV < 2 || textureV >= 14;
        boolean actual = switch (patch.tile()) {
            case BaseCoatTile.ISOLATED -> borderU || borderV;
            case BaseCoatTile.COLUMN -> borderU;
            case BaseCoatTile.ROW -> borderV;
            case BaseCoatTile.CORNER -> borderU && borderV;
            default -> false;
        };
        assertEquals(framed, actual, targetFace + " depth " + targetDepth + " pixel " + targetU + "," + targetV);
    }

    private static int area(SurfaceFrame.Patch patch) { return (patch.x1() - patch.x0()) * (patch.y1() - patch.y0()); }

    private static void assertScale(SurfaceFrame.Patch patch) {
        assertEquals(patch.x1() - patch.x0(), patch.u1() - patch.u0());
        assertEquals(patch.y1() - patch.y0(), patch.v1() - patch.v0());
        assertTrue(patch.u0() >= 0 && patch.u1() <= 16 && patch.v0() >= 0 && patch.v1() <= 16);
    }
}
