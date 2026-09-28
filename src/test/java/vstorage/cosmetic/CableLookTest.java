package vstorage.cosmetic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** OVERVIEW §4.16 — which side of a cable is a plain arm, a collared arm, a port, or nothing. */
class CableLookTest {
    // Direction#get3DDataValue, which is what FaceOverlay#index hands out.
    private static final int DOWN = 0;
    private static final int UP = 1;
    private static final int NORTH = 2;
    private static final int SOUTH = 3;
    private static final int WEST = 4;
    private static final int EAST = 5;

    private static int faces(int... faces) {
        int mask = FaceMask.NONE;
        for (int face : faces) {
            mask = FaceMask.with(mask, face);
        }
        return mask;
    }

    @Test
    void oppositesPairUpTheWayDirectionNumbersThem() {
        assertEquals(UP, CableLook.opposite(DOWN));
        assertEquals(DOWN, CableLook.opposite(UP));
        assertEquals(SOUTH, CableLook.opposite(NORTH));
        assertEquals(NORTH, CableLook.opposite(SOUTH));
        assertEquals(EAST, CableLook.opposite(WEST));
        assertEquals(WEST, CableLook.opposite(EAST));
        assertThrows(IllegalArgumentException.class, () -> CableLook.opposite(6));
    }

    @Test
    void armsAndCollarsSurviveThePacking() {
        int look = CableLook.of(faces(WEST, EAST, UP), faces(UP));
        assertEquals(faces(WEST, EAST, UP), CableLook.arms(look));
        assertEquals(faces(UP), CableLook.collars(look));
    }

    @Test
    void aCollarWithNoArmUnderItIsDropped() {
        int look = CableLook.of(faces(WEST), faces(WEST, NORTH));
        assertEquals(faces(WEST), CableLook.collars(look));
    }

    @Test
    void aLookIsNeverTheNotACableSentinel() {
        for (int arms = 0; arms <= FaceMask.ALL; arms++) {
            assertTrue(CableLook.of(arms, arms) >= 0);
        }
    }

    @Test
    void aStraightRunHasNoPorts() {
        // The side of a pipe is not its end. The rule this replaced put four holes in every block of a run.
        assertEquals(FaceMask.NONE, CableLook.ports(CableLook.of(faces(WEST, EAST), FaceMask.NONE)));
        assertEquals(FaceMask.NONE, CableLook.ports(CableLook.of(faces(DOWN, UP), FaceMask.NONE)));
    }

    @Test
    void aDeadEndOpensOppositeItsOnlyArm() {
        assertEquals(faces(EAST), CableLook.ports(CableLook.of(faces(WEST), FaceMask.NONE)));
        assertEquals(faces(DOWN), CableLook.ports(CableLook.of(faces(UP), faces(UP))));
    }

    @Test
    void aBendOpensBothOfItsOuterFaces() {
        assertEquals(faces(EAST, SOUTH), CableLook.ports(CableLook.of(faces(WEST, NORTH), FaceMask.NONE)));
    }

    @Test
    void aTeeOpensOnlyUnderItsStem() {
        assertEquals(faces(SOUTH), CableLook.ports(CableLook.of(faces(WEST, EAST, NORTH), FaceMask.NONE)));
    }

    @Test
    void aLoneCableIsOpenOnEverySide() {
        assertEquals(FaceMask.ALL, CableLook.ports(CableLook.lone()));
    }

    @Test
    void allSixArmsLeaveNoPortAndNoCoreFace() {
        int look = CableLook.of(FaceMask.ALL, FaceMask.NONE);
        assertEquals(FaceMask.NONE, CableLook.ports(look));
        for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
            assertFalse(CableLook.coreFace(look, face));
        }
    }

    @Test
    void theCoreFaceShowsOnlyWhereThereIsNeitherArmNorPort() {
        int look = CableLook.of(faces(WEST), FaceMask.NONE);
        assertFalse(CableLook.coreFace(look, WEST), "covered by the arm");
        assertFalse(CableLook.coreFace(look, EAST), "replaced by the port");
        assertTrue(CableLook.coreFace(look, NORTH));
        assertTrue(CableLook.coreFace(look, SOUTH));
        assertTrue(CableLook.coreFace(look, UP));
        assertTrue(CableLook.coreFace(look, DOWN));
    }
}
