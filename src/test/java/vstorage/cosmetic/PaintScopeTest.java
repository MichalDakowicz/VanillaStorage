package vstorage.cosmetic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import org.junit.jupiter.api.Test;
import vstorage.network.graph.PackedPos;

/**
 * "Every block of this kind touching this one" (OVERVIEW §8.3).
 *
 * <p>The reason this is a unit test rather than a test-plan row: a capped flood fill has exactly the failure
 * modes that a person testing in a world cannot see. Painting one block too few in a wall of a hundred, or
 * walking off through a gap that should have stopped it, both look like success from inside the game.
 */
class PaintScopeTest {

    private static long at(int x, int y, int z) {
        return PackedPos.of(x, y, z);
    }

    /** A set of positions standing in for "the world holds one of our blocks here". */
    private static LongSet world(long... positions) {
        LongSet set = new LongOpenHashSet();
        for (long pos : positions) {
            set.add(pos);
        }
        return set;
    }

    @Test
    void aLoneBlockIsItsOwnScope() {
        LongSet found = PaintScope.touching(at(0, 0, 0), world()::contains, 64);
        assertEquals(1, found.size());
        assertTrue(found.contains(at(0, 0, 0)));
    }

    /** The start is included whatever the predicate says about it — the caller relies on that. */
    @Test
    void theStartIsAlwaysIncluded() {
        assertTrue(PaintScope.touching(at(4, 5, 6), packed -> false, 64).contains(at(4, 5, 6)));
    }

    @Test
    void itWalksAWholeRunAndStopsAtTheGap() {
        // A row of four, then a hole, then two more that must not be reached.
        LongSet blocks = world(
                at(0, 0, 0), at(1, 0, 0), at(2, 0, 0), at(3, 0, 0),
                at(5, 0, 0), at(6, 0, 0));
        LongSet found = PaintScope.touching(at(0, 0, 0), blocks::contains, 64);

        assertEquals(4, found.size());
        assertTrue(found.contains(at(3, 0, 0)));
        assertFalse(found.contains(at(5, 0, 0)));
    }

    /** Diagonals do not touch: the fill is face-sharing, like every other adjacency rule in the mod. */
    @Test
    void aDiagonalNeighbourIsNotTouching() {
        LongSet blocks = world(at(0, 0, 0), at(1, 1, 0));
        assertEquals(1, PaintScope.touching(at(0, 0, 0), blocks::contains, 64).size());
    }

    @Test
    void theCapIsRespectedExactly() {
        LongSet blocks = new LongOpenHashSet();
        for (int x = 0; x < 50; x++) {
            blocks.add(at(x, 0, 0));
        }
        assertEquals(10, PaintScope.touching(at(0, 0, 0), blocks::contains, 10).size());
        assertEquals(50, PaintScope.touching(at(0, 0, 0), blocks::contains, 4096).size());
    }

    /**
     * A capped fill returns the blocks nearest the source, not an arbitrary handful.
     *
     * <p>The whole difference between "the paint stopped here, I can finish the wall" and "the paint went
     * everywhere and missed some".
     */
    @Test
    void aCappedFillIsTheNearestBlocksNotScatteredOnes() {
        LongSet blocks = new LongOpenHashSet();
        for (int x = 0; x < 20; x++) {
            blocks.add(at(x, 0, 0));
        }
        LongSet found = PaintScope.touching(at(0, 0, 0), blocks::contains, 5);
        for (int x = 0; x < 5; x++) {
            assertTrue(found.contains(at(x, 0, 0)), "missing the block at x=" + x);
        }
    }

    @Test
    void aZeroCapPaintsNothingRatherThanEverything() {
        assertTrue(PaintScope.touching(at(0, 0, 0), packed -> true, 0).isEmpty());
    }
}
