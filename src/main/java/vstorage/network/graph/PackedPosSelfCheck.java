package vstorage.network.graph;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Verifies at startup that {@link PackedPos} still packs positions exactly the way {@code BlockPos}
 * does.
 *
 * <p>{@link PackedPos} duplicates Mojang's bit layout so the graph core can stay free of Minecraft
 * imports and be unit-tested without booting the game. That duplication is only safe if it is checked
 * against the real thing, and a mismatch would corrupt every cluster in the network rather than fail
 * loudly — so this runs unconditionally during mod construction and refuses to let the game start on
 * a mismatch. It costs a few dozen comparisons.
 */
public final class PackedPosSelfCheck {
    private static final int[][] SAMPLES = {
            { 0, 0, 0 },
            { 1, 2, 3 },
            { -1, -2, -3 },
            { 30_000_000, 319, -30_000_000 },
            { -30_000_000, -64, 30_000_000 },
            { 12_345_678, 2047, -8_765_432 },
            { -33_554_432, -2048, 33_554_431 },
    };

    private PackedPosSelfCheck() {}

    public static void run() {
        if (BlockPos.PACKED_HORIZONTAL_LENGTH != PackedPos.HORIZONTAL_BITS
                || BlockPos.PACKED_Y_LENGTH != PackedPos.Y_BITS) {
            throw new IllegalStateException(
                    "BlockPos bit layout changed: horizontal=" + BlockPos.PACKED_HORIZONTAL_LENGTH
                            + " y=" + BlockPos.PACKED_Y_LENGTH + ", but PackedPos expects "
                            + PackedPos.HORIZONTAL_BITS + "/" + PackedPos.Y_BITS
                            + ". Update PackedPos before running Vanilla Storage.");
        }

        for (int[] sample : SAMPLES) {
            int x = sample[0];
            int y = sample[1];
            int z = sample[2];

            long expected = BlockPos.asLong(x, y, z);
            long actual = PackedPos.of(x, y, z);
            if (expected != actual) {
                throw new IllegalStateException("PackedPos.of(" + x + "," + y + "," + z + ") = " + actual
                        + " but BlockPos.asLong = " + expected);
            }
            if (PackedPos.x(actual) != BlockPos.getX(actual)
                    || PackedPos.y(actual) != BlockPos.getY(actual)
                    || PackedPos.z(actual) != BlockPos.getZ(actual)) {
                throw new IllegalStateException("PackedPos accessors disagree with BlockPos at "
                        + PackedPos.toShortString(actual));
            }
        }

        // The six neighbours the graph walks must be exactly the six block faces.
        long origin = BlockPos.asLong(17, 64, -23);
        long[] neighbors = new long[PackedPos.FACE_COUNT];
        int count = PackedPos.neighbors(origin, neighbors);
        if (count != Direction.values().length) {
            throw new IllegalStateException(
                    "PackedPos yields " + count + " neighbours, Direction has " + Direction.values().length);
        }
        for (Direction direction : Direction.values()) {
            long expected = BlockPos.offset(origin, direction);
            boolean found = false;
            for (long neighbor : neighbors) {
                if (neighbor == expected) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                throw new IllegalStateException("PackedPos.neighbors is missing " + direction);
            }
        }
    }
}
