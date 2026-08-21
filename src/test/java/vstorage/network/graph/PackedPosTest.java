package vstorage.network.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

/**
 * Unit coverage for {@link PackedPos}. Deliberately Minecraft-free — the authoritative check that this
 * packing still agrees with {@code BlockPos.asLong} is {@code PackedPosSelfCheck}, which runs on every
 * mod load and refuses to start the game on a mismatch. What these tests pin is the layout itself, so
 * an accidental edit to the shifts or masks fails here immediately rather than at world-load time.
 */
class PackedPosTest {
    /** Coordinates well inside the 26-bit horizontal / 12-bit vertical fields. */
    private static final int[][] SAMPLES = {
            { 0, 0, 0 },
            { 1, 2, 3 },
            { -1, -2, -3 },
            { 30_000_000, 319, -30_000_000 },
            { -30_000_000, -64, 30_000_000 },
            { 12_345_678, 2047, -8_765_432 },
            { -33_554_432, -2048, 33_554_431 },
    };

    @Test
    void bitWidthsAreTheBlockPosLayout() {
        assertEquals(26, PackedPos.HORIZONTAL_BITS);
        assertEquals(12, PackedPos.Y_BITS);
        assertEquals(64, 2 * PackedPos.HORIZONTAL_BITS + PackedPos.Y_BITS);
    }

    @Test
    void unitVectorsLandInTheExpectedBitFields() {
        assertEquals(1L << 38, PackedPos.of(1, 0, 0), "x occupies the top 26 bits");
        assertEquals(1L << 12, PackedPos.of(0, 0, 1), "z occupies the middle 26 bits");
        assertEquals(1L, PackedPos.of(0, 1, 0), "y occupies the low 12 bits");
        assertEquals(0L, PackedPos.of(0, 0, 0));
        assertEquals(-1L, PackedPos.of(-1, -1, -1), "every field is all-ones");
    }

    @Test
    void knownValuesAreStable() {
        assertEquals(274_877_919_234L, PackedPos.of(1, 2, 3));
        assertEquals(-8194L, PackedPos.of(-1, -2, -3));
    }

    @Test
    void roundTrips() {
        for (int[] sample : SAMPLES) {
            long packed = PackedPos.of(sample[0], sample[1], sample[2]);
            assertEquals(sample[0], PackedPos.x(packed), "x of " + java.util.Arrays.toString(sample));
            assertEquals(sample[1], PackedPos.y(packed), "y of " + java.util.Arrays.toString(sample));
            assertEquals(sample[2], PackedPos.z(packed), "z of " + java.util.Arrays.toString(sample));
        }
    }

    @Test
    void distinctCoordinatesPackDistinctly() {
        assertNotEquals(PackedPos.of(1, 0, 0), PackedPos.of(0, 0, 1));
        assertNotEquals(PackedPos.of(0, 1, 0), PackedPos.of(1, 0, 0));
        assertNotEquals(PackedPos.of(5, 6, 7), PackedPos.of(7, 6, 5));
    }

    @Test
    void offsetMovesOneAxisAtATime() {
        long origin = PackedPos.of(17, 64, -23);
        assertEquals(PackedPos.of(18, 64, -23), PackedPos.offset(origin, 1, 0, 0));
        assertEquals(PackedPos.of(17, 63, -23), PackedPos.offset(origin, 0, -1, 0));
        assertEquals(PackedPos.of(17, 64, -22), PackedPos.offset(origin, 0, 0, 1));
        assertEquals(origin, PackedPos.offset(origin, 0, 0, 0));
    }

    @Test
    void neighborsAreTheSixDistinctFaces() {
        long origin = PackedPos.of(17, 64, -23);
        long[] out = new long[PackedPos.FACE_COUNT];
        assertEquals(6, PackedPos.neighbors(origin, out));

        long[] expected = {
                PackedPos.of(17, 63, -23), PackedPos.of(17, 65, -23),
                PackedPos.of(17, 64, -24), PackedPos.of(17, 64, -22),
                PackedPos.of(16, 64, -23), PackedPos.of(18, 64, -23),
        };
        java.util.Arrays.sort(out);
        java.util.Arrays.sort(expected);
        org.junit.jupiter.api.Assertions.assertArrayEquals(expected, out);
    }

    @Test
    void neighborsAreSymmetric() {
        // If b is a neighbour of a, then a must be a neighbour of b. Connectivity depends on this.
        long a = PackedPos.of(-4, 12, 300);
        long[] neighborsOfA = new long[PackedPos.FACE_COUNT];
        long[] neighborsOfB = new long[PackedPos.FACE_COUNT];
        PackedPos.neighbors(a, neighborsOfA);

        for (long b : neighborsOfA) {
            PackedPos.neighbors(b, neighborsOfB);
            boolean found = false;
            for (long candidate : neighborsOfB) {
                if (candidate == a) {
                    found = true;
                    break;
                }
            }
            org.junit.jupiter.api.Assertions.assertTrue(found,
                    PackedPos.toShortString(a) + " is not a neighbour of its neighbour "
                            + PackedPos.toShortString(b));
        }
    }

    @Test
    void shortStringIsReadable() {
        assertEquals("1,2,3", PackedPos.toShortString(PackedPos.of(1, 2, 3)));
        assertEquals("-1,-2,-3", PackedPos.toShortString(PackedPos.of(-1, -2, -3)));
    }
}
