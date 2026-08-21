package vstorage.network.graph;

/**
 * What a network-carrying block is, as far as the graph is concerned.
 *
 * <p>Containers are deliberately absent: they are not graph nodes. Touching containers form a cluster,
 * and a {@link #LINK} adopts the cluster it touches (OVERVIEW §3.1, §4.2), so the graph only ever holds
 * blocks this mod placed itself — which is what lets it hook their placement and removal exactly rather
 * than guessing at the world.
 *
 * <p>Minecraft-free on purpose, like the rest of this package: the serialized form is
 * {@link #getSerializedName()}, and the codec that uses it lives on the saved-data side.
 */
public enum NodeKind {
    /** OVERVIEW §3.2 — carries the network between other nodes and does nothing else. */
    TRIM("trim"),

    /** OVERVIEW §4.2 — carries the network and adopts the container cluster it is placed against. */
    LINK("link"),

    /** OVERVIEW §3.3 — anchors the network. Exactly one per network; two is a flagged conflict. */
    HUB("hub"),

    /** OVERVIEW §4.4 — an access block: a terminal, a monitor, anything that opens a view on the network. */
    TERMINAL("terminal"),

    /**
     * OVERVIEW §4.11 — a wireless emitter: a Resonator, and later the Beacon Uplink and Echo Anchor.
     *
     * <p>Its own kind rather than another {@link #TERMINAL}, because the question asked of it is different in
     * shape. An access block is a place a player stands; an emitter is a <em>radius</em>, and answering "is this
     * player in range of this network" means walking the emitters and no one else. Folding them in with the
     * terminals would mean asking every monitor on the wall how far it reaches.
     */
    RESONATOR("resonator"),

    /**
     * OVERVIEW §4.11 — the Beacon Uplink: whole-dimension range, if its beacon is standing.
     *
     * <p>Its own kind rather than a second {@link #RESONATOR} because the two are asked different questions. A
     * Resonator's answer is a distance and is always the same; an uplink's answer is <em>a beacon four layers
     * tall within sixteen blocks, right now</em>, which costs a look at the world and therefore has to be
     * cached and rechecked on a timer (see {@code UplinkTracker}). Folding them together would mean either
     * paying that check for every Resonator or caching a distance nobody needed cached.
     */
    UPLINK("uplink"),

    /**
     * OVERVIEW §4.11 — the Echo Anchor: lets an uplinked network be reached from another dimension.
     *
     * <p>It grants nothing on its own, which is why it is a kind and not a flag on the uplink: an anchor and an
     * uplink are two blocks a player places in two places, and the network's tier is a question about the set
     * of blocks on it rather than about any one of them.
     */
    ANCHOR("anchor"),

    /**
     * OVERVIEW §4.10 — a Tool Link: one adjacent workstation, opened remotely from any terminal.
     *
     * <p>Its own kind because the question asked of it is "which stations does this network offer", and that is
     * a set to walk rather than a property of the network. It is deliberately not a {@link #TERMINAL}: an access
     * block is a place a player interacts with the network, and a Tool Link is a block the network interacts
     * with the <em>world</em> through — a terminal lists it rather than being it.
     */
    STATION("station");

    private static final NodeKind[] VALUES = values();

    private final String serializedName;

    NodeKind(String serializedName) {
        this.serializedName = serializedName;
    }

    public String getSerializedName() {
        return this.serializedName;
    }

    /** The kind with this serialized name, or {@code null} if there is none. */
    public static NodeKind byName(String name) {
        for (NodeKind kind : VALUES) {
            if (kind.serializedName.equals(name)) {
                return kind;
            }
        }
        return null;
    }
}
