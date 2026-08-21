package vstorage.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The arithmetic of one automation operation (OVERVIEW §4.7). */
class NodeMathTest {
    @Test
    @DisplayName("an operation still tries every candidate, wherever the cursor happens to be")
    void everyCandidateIsTried() {
        List<Integer> seen = new ArrayList<>();
        for (int offset = 0; offset < 4; offset++) {
            seen.add(NodeMath.candidate(3, 4, offset));
        }

        assertEquals(List.of(3, 0, 1, 2), seen);
    }

    @Test
    @DisplayName("a cursor past the end wraps rather than skipping candidates")
    void cursorWraps() {
        assertEquals(1, NodeMath.candidate(5, 4, 0));
        assertEquals(2, NodeMath.candidate(5, 4, 1));
    }

    @Test
    @DisplayName("an empty candidate list has no candidate at all")
    void emptyListHasNoCandidate() {
        assertEquals(-1, NodeMath.candidate(0, 0, 0));
    }

    @Test
    @DisplayName("round-robin moves on; first-match stays put")
    void advanceRespectsRoundRobin() {
        assertEquals(2, NodeMath.advance(1, 4, true));
        assertEquals(0, NodeMath.advance(3, 4, true), "the last candidate wraps back to the first");
        assertEquals(0, NodeMath.advance(1, 4, false));
    }

    @Test
    @DisplayName("round-robin visits all four entries in four operations, and none of them twice")
    void roundRobinCoversEverything() {
        int cursor = 0;
        List<Integer> worked = new ArrayList<>();
        for (int operation = 0; operation < 4; operation++) {
            int used = NodeMath.candidate(cursor, 4, 0);
            worked.add(used);
            cursor = NodeMath.advance(used, 4, true);
        }

        assertEquals(List.of(0, 1, 2, 3), worked);
    }

    @Test
    @DisplayName("first-match keeps working the same entry, which is what a single-item line wants")
    void firstMatchStaysOnOneEntry() {
        int cursor = 0;
        for (int operation = 0; operation < 4; operation++) {
            assertEquals(0, NodeMath.candidate(cursor, 4, 0));
            cursor = NodeMath.advance(0, 4, false);
        }
    }

    @Test
    @DisplayName("a stock node tops up to its target and no further")
    void shortfallStopsAtTheTarget() {
        assertEquals(8, NodeMath.shortfall(0, 64, 8));
        assertEquals(4, NodeMath.shortfall(60, 64, 8), "the last operation moves only the remainder");
        assertEquals(0, NodeMath.shortfall(64, 64, 8));
    }

    @Test
    @DisplayName("a container holding more than the target is never drained back")
    void shortfallNeverGoesNegative() {
        assertEquals(0, NodeMath.shortfall(500, 64, 8));
        assertTrue(NodeMath.shortfall(Integer.MAX_VALUE + 1L, 64, 8) == 0);
    }
    @Test
    @DisplayName("a node that has never run may act at once, whatever the game time is")
    void neverRunIsAlwaysElapsed() {
        // The regression this class exists for: gameTime - Long.MIN_VALUE overflows to a large negative
        // number, so the obvious subtraction said "not yet" for ever and no node ever moved a single item.
        assertTrue(NodeMath.intervalElapsed(Long.MIN_VALUE, 0L, 8));
        assertTrue(NodeMath.intervalElapsed(Long.MIN_VALUE, 5_000L, 8));
        assertTrue(NodeMath.intervalElapsed(Long.MIN_VALUE, Long.MAX_VALUE, 8));
    }

    @Test
    @DisplayName("the interval is a floor, and the tick it elapses on counts")
    void intervalCountsTheTickItElapsesOn() {
        assertFalse(NodeMath.intervalElapsed(100L, 100L, 8));
        assertFalse(NodeMath.intervalElapsed(100L, 107L, 8));
        assertTrue(NodeMath.intervalElapsed(100L, 108L, 8));
        assertTrue(NodeMath.intervalElapsed(100L, 109L, 8));
    }

    @Test
    @DisplayName("a game time that jumped backwards is elapsed, not a wait of two hundred million years")
    void backwardsTimeIsElapsed() {
        assertTrue(NodeMath.intervalElapsed(10_000L, 5L, 8));
    }

}
