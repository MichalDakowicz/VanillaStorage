package vstorage.settings;

/**
 * When an automation node is allowed to act (OVERVIEW §4.7).
 *
 * <p>The same four modes every other mod's machine has, and deliberately so: a player who has wired a hopper
 * with a comparator already knows what these do, and "hopper-flavoured" is the whole design of the nodes.
 *
 * <p>{@link #PULSE} is the only one that is not a function of the current signal. A rising edge is an
 * <em>event</em>, so the block entity records that one arrived and this enum only says whether a recorded pulse
 * is what unlocks the operation.
 *
 * <p>Minecraft-free, like {@link vstorage.routing.ClusterMode} and for the same reason: {@link #allows} is the
 * gate that decides whether a node runs at all, and it is worth being able to test that without a world. The
 * codecs that put this on disk and on the wire live in {@link NodeSettings}, which needs the game anyway.
 */
public enum RedstoneMode {
    /** Ignores redstone entirely. The default: a node you place should do its job. */
    ALWAYS("always"),

    /** Runs only while powered. */
    HIGH("high"),

    /** Runs only while unpowered — the vanilla hopper's own rule, so a lever can pause a line. */
    LOW("low"),

    /** Runs exactly one operation per rising edge, however long the signal stays up. */
    PULSE("pulse");

    private static final RedstoneMode[] VALUES = values();

    private final String serializedName;

    RedstoneMode(String serializedName) {
        this.serializedName = serializedName;
    }

    public String getSerializedName() {
        return this.serializedName;
    }

    /** The mode with this serialized name, or {@link #ALWAYS} if there is none. */
    public static RedstoneMode byName(String name) {
        for (RedstoneMode mode : VALUES) {
            if (mode.serializedName.equals(name)) {
                return mode;
            }
        }
        return ALWAYS;
    }

    /** The next mode, so the screen's button is one click rather than a dropdown. */
    public RedstoneMode next() {
        return VALUES[(this.ordinal() + 1) % VALUES.length];
    }

    /**
     * Whether an operation may run.
     *
     * @param powered      whether any neighbour is currently sending a signal
     * @param pulsePending whether a rising edge has arrived and not yet been spent
     */
    public boolean allows(boolean powered, boolean pulsePending) {
        return switch (this) {
            case ALWAYS -> true;
            case HIGH -> powered;
            case LOW -> !powered;
            case PULSE -> pulsePending;
        };
    }

    /** Whether this mode spends a recorded pulse when it runs. Only {@link #PULSE} does. */
    public boolean consumesPulse() {
        return this == PULSE;
    }
}
