package vstorage.wireless;

/**
 * How far a network reaches without wires (OVERVIEW §4.11).
 *
 * <p>Three tiers and no energy: you pay in build cost, not in batteries. Each is a separate server config
 * switch, so a pack author can cap wireless wherever they like without losing the tiers below it.
 *
 * <p>Minecraft-free, like {@link vstorage.settings.RedstoneMode} and {@link vstorage.salvage.Rounding}, and for
 * the same reason: {@link #reaches} is the gate that decides whether a Wireless Terminal opens at all, and it is
 * worth being able to test that without a world. The blocks that grant each tier are the game's problem;
 * {@link WirelessReach} is where they meet.
 */
public enum WirelessTier {
    /** No emitter in range. The Wireless Terminal is a link to a network it cannot currently see. */
    NONE("none"),

    /** §4.11 — a Resonator on the network, 32 blocks, same dimension. */
    LOCAL("local"),

    /** §4.11 — a Beacon Uplink beside an active full-pyramid beacon. The whole dimension. */
    DIMENSION("dimension"),

    /** §4.11 — an uplink plus an Echo Anchor. Everywhere. */
    CROSS_DIMENSION("cross_dimension");

    private static final WirelessTier[] VALUES = values();

    private final String serializedName;

    WirelessTier(String serializedName) {
        this.serializedName = serializedName;
    }

    public String getSerializedName() {
        return this.serializedName;
    }

    /** The translation key the terminal shows when this is the best tier available. */
    public String translationKey() {
        return "gui.vstorage.wireless.tier." + this.serializedName;
    }

    public static WirelessTier byName(String name) {
        for (WirelessTier tier : VALUES) {
            if (tier.serializedName.equals(name)) {
                return tier;
            }
        }
        return NONE;
    }

    /** Whether this tier lets a terminal open at all. */
    public boolean connects() {
        return this != NONE;
    }

    /** Whether this tier can span dimensions. */
    public boolean crossesDimensions() {
        return this == CROSS_DIMENSION;
    }

    /**
     * Whether a player at this distance is reached.
     *
     * @param sameDimension    whether player and network are in the same dimension
     * @param distanceSquared  squared distance to the nearest emitter, or {@link Double#MAX_VALUE} if there is
     *                         none in the dimension at all
     * @param radius           the local radius, so a config change does not need a new constant here
     */
    public boolean reaches(boolean sameDimension, double distanceSquared, int radius) {
        return switch (this) {
            case NONE -> false;
            // A radius is a sphere, not a cylinder: a Resonator two floors down is nearer than one thirty
            // blocks along the same corridor, and a player would expect the near one to work.
            case LOCAL -> sameDimension && distanceSquared <= (double) radius * radius;
            case DIMENSION -> sameDimension;
            case CROSS_DIMENSION -> true;
        };
    }

    /** The better of two tiers, for a network carrying more than one kind of emitter. */
    public WirelessTier best(WirelessTier other) {
        return this.ordinal() >= other.ordinal() ? this : other;
    }
}
