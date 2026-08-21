package vstorage.network.graph;

/**
 * Packing of a block position into a single {@code long}, bit-for-bit identical to
 * {@code net.minecraft.core.BlockPos.asLong}.
 *
 * <p>The graph core is deliberately free of Minecraft imports so that its connectivity and
 * performance tests run as plain JUnit without booting the game. Duplicating the layout here is what
 * buys that, and {@code PackedPosTest} pins the duplication to the real {@code BlockPos} so it can
 * never silently drift.
 *
 * <p>Layout: {@code x} in the top 26 bits, {@code z} in the middle 26, {@code y} in the low 12.
 */
public final class PackedPos {
    public static final int HORIZONTAL_BITS = 26;
    public static final int Y_BITS = 64 - 2 * HORIZONTAL_BITS; // 12

    private static final long X_MASK = (1L << HORIZONTAL_BITS) - 1L;
    private static final long Y_MASK = (1L << Y_BITS) - 1L;
    private static final long Z_MASK = (1L << HORIZONTAL_BITS) - 1L;

    private static final int Z_SHIFT = Y_BITS;
    private static final int X_SHIFT = Y_BITS + HORIZONTAL_BITS;

    /** The six face-sharing neighbour offsets, in the order used by {@link #neighbors}. */
    private static final int[][] FACE_OFFSETS = {
            { 0, -1, 0 }, { 0, 1, 0 },
            { 0, 0, -1 }, { 0, 0, 1 },
            { -1, 0, 0 }, { 1, 0, 0 },
    };

    /** Number of face-sharing neighbours a position has; also the required length of scratch arrays. */
    public static final int FACE_COUNT = 6;

    private PackedPos() {}

    public static long of(int x, int y, int z) {
        return (x & X_MASK) << X_SHIFT | (y & Y_MASK) | (z & Z_MASK) << Z_SHIFT;
    }

    public static int x(long packed) {
        return (int) (packed << 64 - X_SHIFT - HORIZONTAL_BITS >> 64 - HORIZONTAL_BITS);
    }

    public static int y(long packed) {
        return (int) (packed << 64 - Y_BITS >> 64 - Y_BITS);
    }

    public static int z(long packed) {
        return (int) (packed << 64 - Z_SHIFT - HORIZONTAL_BITS >> 64 - HORIZONTAL_BITS);
    }

    public static long offset(long packed, int dx, int dy, int dz) {
        return of(x(packed) + dx, y(packed) + dy, z(packed) + dz);
    }

    /**
     * Writes the six face-sharing neighbours of {@code packed} into {@code out}.
     *
     * @param out scratch array of at least {@link #FACE_COUNT} entries; reused across calls so the
     *            hot path allocates nothing
     * @return the number of neighbours written, always {@link #FACE_COUNT}
     */
    public static int neighbors(long packed, long[] out) {
        int x = x(packed);
        int y = y(packed);
        int z = z(packed);
        for (int i = 0; i < FACE_COUNT; i++) {
            int[] offset = FACE_OFFSETS[i];
            out[i] = of(x + offset[0], y + offset[1], z + offset[2]);
        }
        return FACE_COUNT;
    }

    public static String toShortString(long packed) {
        return x(packed) + "," + y(packed) + "," + z(packed);
    }
}
