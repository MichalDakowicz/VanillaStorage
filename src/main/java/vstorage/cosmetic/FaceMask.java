package vstorage.cosmetic;

/**
 * Which of a block's six faces draw their role overlay (OVERVIEW §8.1, §8.3).
 *
 * <p>A six-bit set, and nothing else — no Minecraft in this class, so the arithmetic that decides what a Paint
 * Brush click does can be tested instantly rather than in a world.
 *
 * <p><b>The bit for a face is vanilla's {@code Direction.get3DDataValue()}</b>: down, up, north, south, west,
 * east. That is deliberate and load-bearing, because a mask is <em>saved</em> and <em>sent over the wire</em>: an
 * ordering of our own would be one more thing that could drift between a save file and a packet, and the 3D data
 * value is the same number the chunk format has used for a decade.
 *
 * <p>The mask is in <b>world</b> space, not model space. Baked quads carry their rotation, cullfaces included, so
 * the "front" of a terminal facing east is the east bit — which is also the face the player clicked to hide it.
 */
public final class FaceMask {
    /** The folder every role overlay lives in, so "is this quad an overlay" is a path test (§8.1). */
    public static final String OVERLAY_TEXTURE_FOLDER = "overlay";

    public static final int FACE_COUNT = 6;

    /** Nothing decorated. The base coat still draws: hiding a face hides the overlay, not the block (§8.3). */
    public static final int NONE = 0;

    /** All six decorated, which is the default for a block with no front to point at. */
    public static final int ALL = 0b111111;

    private FaceMask() {}

    /** The single-bit mask for one face index. */
    public static int bit(int faceIndex) {
        checkIndex(faceIndex);
        return 1 << faceIndex;
    }

    public static boolean shows(int mask, int faceIndex) {
        return (mask & bit(faceIndex)) != 0;
    }

    /** The mask with one face flipped. The Paint Brush's whole arithmetic (§8.3). */
    public static int toggle(int mask, int faceIndex) {
        return clamp(mask ^ bit(faceIndex));
    }

    public static int with(int mask, int faceIndex) {
        return clamp(mask | bit(faceIndex));
    }

    public static int without(int mask, int faceIndex) {
        return clamp(mask & ~bit(faceIndex));
    }

    /**
     * Drops bits above the sixth.
     *
     * <p>Every entry point runs through this, because a mask arrives from two places we do not control: a save
     * file written by an older build and a packet. A stray high bit could not hide a face, but it would make two
     * masks that draw identically compare unequal — and the render cache is keyed on the mask, so that is a
     * duplicate chunk mesh per stray bit rather than a cosmetic problem.
     */
    public static int clamp(int mask) {
        return mask & ALL;
    }

    public static int count(int mask) {
        return Integer.bitCount(clamp(mask));
    }

    private static void checkIndex(int faceIndex) {
        if (faceIndex < 0 || faceIndex >= FACE_COUNT) {
            throw new IllegalArgumentException("face index out of range: " + faceIndex);
        }
    }
}
