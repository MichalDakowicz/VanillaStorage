package vstorage.station;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** §4.10 — the two "exactly one" rules, and the tie-breaks that make them stable across a reload. */
class StationRulesTest {
    @Test
    void theFirstQualifyingFaceIsAdopted() {
        assertEquals(0, StationRules.adoptedFace(new boolean[] {true, true, false, false, false, false}));
        assertEquals(3, StationRules.adoptedFace(new boolean[] {false, false, false, true, true, false}));
    }

    @Test
    void noQualifyingFaceIsNotAnAdoption() {
        assertEquals(StationRules.NO_FACE, StationRules.adoptedFace(new boolean[6]));
    }

    @Test
    void theLowestPositionClaimsAContestedStation() {
        // Two Tool Links either side of one furnace: one of them gets it, the same one every time.
        assertTrue(StationRules.claims(10L, new long[] {10L, 40L}));
        assertFalse(StationRules.claims(40L, new long[] {10L, 40L}));
    }

    @Test
    void anUncontestedLinkClaimsItsStation() {
        assertTrue(StationRules.claims(40L, new long[] {40L}));
        assertTrue(StationRules.claims(40L, new long[0]));
    }

    @Test
    void negativePositionsAreOrderedLikeAnyOther() {
        // Packed positions are signed, and a base in the negative quadrant must not decide ties differently.
        assertTrue(StationRules.claims(-100L, new long[] {-100L, 5L}));
        assertFalse(StationRules.claims(5L, new long[] {-100L, 5L}));
    }
}
