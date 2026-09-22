package vstorage.cosmetic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** OVERVIEW §8.1, §8.3 — the six-bit face set a Paint Brush click edits. */
class FaceMaskTest {
    @Test
    void allShowsEverySixFacesAndNoMore() {
        assertEquals(6, FaceMask.count(FaceMask.ALL));
        for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
            assertTrue(FaceMask.shows(FaceMask.ALL, face));
            assertFalse(FaceMask.shows(FaceMask.NONE, face));
        }
    }

    @Test
    void togglingTwiceIsIdentity() {
        for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
            int once = FaceMask.toggle(FaceMask.ALL, face);
            assertEquals(FaceMask.ALL, FaceMask.toggle(once, face));
            assertEquals(5, FaceMask.count(once));
        }
    }

    @Test
    void togglingOneFaceLeavesTheOthersAlone() {
        int mask = FaceMask.toggle(FaceMask.ALL, 2);
        assertFalse(FaceMask.shows(mask, 2));
        for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
            if (face != 2) {
                assertTrue(FaceMask.shows(mask, face), "face " + face + " should be untouched");
            }
        }
    }

    @Test
    void withAndWithoutAreIdempotent() {
        assertEquals(FaceMask.ALL, FaceMask.with(FaceMask.ALL, 4));
        int hidden = FaceMask.without(FaceMask.ALL, 4);
        assertEquals(hidden, FaceMask.without(hidden, 4));
        assertEquals(FaceMask.ALL, FaceMask.with(hidden, 4));
    }

    /**
     * A mask arrives from a save file and from a packet, so a value with bits above the sixth is reachable.
     * It may not survive: the render cache is keyed on the mask, so two masks that draw the same thing must
     * compare equal or the client builds a duplicate chunk mesh per stray bit.
     */
    @Test
    void highBitsAreDroppedSoEqualDrawingsCompareEqual() {
        assertEquals(FaceMask.ALL, FaceMask.clamp(0b1111_1111));
        assertEquals(FaceMask.NONE, FaceMask.clamp(0b0100_0000));
        assertEquals(FaceMask.ALL, FaceMask.toggle(0b1100_0000 | FaceMask.ALL, 0) | FaceMask.bit(0));
    }

    @Test
    void anIndexOutsideTheSixFacesIsAMistakeRatherThanANoOp() {
        assertThrows(IllegalArgumentException.class, () -> FaceMask.bit(6));
        assertThrows(IllegalArgumentException.class, () -> FaceMask.bit(-1));
    }
}
