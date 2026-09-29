package vstorage.cosmetic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** OVERVIEW §4.16 — which side of a cable is a plain arm, a collared arm, or the plain core. */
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
    void aLoneCableIsItsCoreOnEverySide() {
        int look = CableLook.lone();
        assertEquals(FaceMask.NONE, CableLook.arms(look));
        assertEquals(FaceMask.NONE, CableLook.collars(look));
        for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
            assertTrue(CableLook.coreFace(look, face));
        }
    }

    @Test
    void theCoreFaceShowsOnlyWhereThereIsNoArm() {
        // The open end of a dead end is the core's plain face: the dark mouth is on the collar, not here.
        int look = CableLook.of(faces(WEST), faces(WEST));
        assertFalse(CableLook.coreFace(look, WEST));
        assertTrue(CableLook.coreFace(look, EAST));
        assertTrue(CableLook.coreFace(look, NORTH));
        assertTrue(CableLook.coreFace(look, SOUTH));
        assertTrue(CableLook.coreFace(look, UP));
        assertTrue(CableLook.coreFace(look, DOWN));
    }

    @Test
    void allSixArmsLeaveNoCoreFace() {
        int look = CableLook.of(FaceMask.ALL, FaceMask.NONE);
        for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
            assertFalse(CableLook.coreFace(look, face));
        }
    }
}
