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

    /**
     * The tier at an index, or {@link #NONE} for one that is not a tier.
     *
     * <p>The wire form for anything that sends a tier as a number rather than as a name — the Diagnostics
     * payload does. Out-of-range comes back {@link #NONE} for the same reason {@link #byName} does: a client
     * and a server on different builds should disagree about a label, not throw.
     */
    public static WirelessTier byIndex(int index) {
        WirelessTier[] values = values();
        return index < 0 || index >= values.length ? NONE : values[index];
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

    /**
     * What a network's emitters currently amount to.
     *
     * <p>Two facts about Resonators rather than one, because "the network has none" and "the network has one and
     * you are stood too far from it" need opposite advice from the player: build one, or walk closer (§11). The
     * uplink's fact is already the <em>answer</em> to a question about the world — is its beacon standing — and
     * the reason it arrives here as a boolean is that answering it costs a look at the world, so it is cached
     * and rechecked on a timer rather than asked here (see {@code UplinkTracker}).
     */
    public record Emitters(
            boolean resonatorPresent, boolean resonatorInRange, boolean uplinkActive, boolean anchorPresent) {
        public static final Emitters NONE = new Emitters(false, false, false, false);
    }

    /** The three server switches of §4.11, so the rules below are readable without reaching for the config. */
    public record Switches(boolean local, boolean unlimited, boolean crossDimension) {
        public static final Switches ALL = new Switches(true, true, true);
    }

    /**
     * The best tier the network <em>has</em>, before anyone's position is considered.
     *
     * <p><b>An Echo Anchor grants nothing by itself, and disabling {@code unlimited} disables cross-dimension
     * too.</b> The first is §4.11's table read literally: the cross-dimension row requires the uplink row's
     * condition "as above" and adds the anchor to it. The second is the reading that makes the switches a
     * ladder rather than three independent flags — a pack that has decided whole-dimension access is too much
     * cannot have meant to leave the strictly stronger tier on, and a config that granted it anyway would be a
     * setting that quietly did the opposite of what it said.
     */
    public static WirelessTier granted(Emitters emitters, Switches switches) {
        if (switches.unlimited() && emitters.uplinkActive()) {
            if (switches.crossDimension() && emitters.anchorPresent()) {
                return CROSS_DIMENSION;
            }
            return DIMENSION;
        }
        if (switches.local() && emitters.resonatorPresent()) {
            return LOCAL;
        }
        return NONE;
    }

    /**
     * The best tier that actually reaches a player standing where they are standing.
     *
     * <p>The granted tier, gated by its own rule — and it is worth writing down <em>why</em> that is enough,
     * because the obvious worry is that it is not. If the tiers were merely ordered by cost, a network's best
     * tier could fail to reach somewhere a cheaper one still did, and asking only the best would lose the
     * connection. They are not: every emitter on a network is in the network's own dimension, because the graph
     * is per level (§3.3) — so a player in another dimension is by definition not standing next to a Resonator
     * of <em>this</em> network, and local range is strictly contained in whole-dimension range. Asking each rung
     * in turn would be three branches, one of which can never fire.
     */
    public static WirelessTier reaching(boolean sameDimension, Emitters emitters, Switches switches) {
        return switch (granted(emitters, switches)) {
            case NONE -> NONE;
            case LOCAL -> sameDimension && emitters.resonatorInRange() ? LOCAL : NONE;
            case DIMENSION -> sameDimension ? DIMENSION : NONE;
            case CROSS_DIMENSION -> CROSS_DIMENSION;
        };
    }
}
