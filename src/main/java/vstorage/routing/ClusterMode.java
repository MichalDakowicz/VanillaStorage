package vstorage.routing;

/**
 * What routing is allowed to do with a cluster (OVERVIEW §5.4).
 *
 * <p>Read-only is the interesting one, and it is the default for furnace-likes: their contents have to be
 * <em>listed</em> in the terminal, or a furnace full of iron would look like iron you do not own, but nothing
 * automatic may take the fuel out from under a smelt (§4.2).
 *
 * <p>Minecraft-free, like the rest of this package: the routing core is ordinary arithmetic over numbers, and
 * keeping it that way is what lets the insert and extract order be tested without a world.
 */
public enum ClusterMode {
    /** Insert and extract both allowed. The default for ordinary storage. */
    BOTH(true, true),

    /** Accepts items but never gives them up — an overflow sink, an archive you fill and leave. */
    INSERT_ONLY(true, false),

    /** Gives items up but is never filled — a buffer another system stocks. */
    EXTRACT_ONLY(false, true),

    /** Listed, searchable, never touched. Furnace-likes and brewing stands default here. */
    READ_ONLY(false, false);

    private final boolean insert;
    private final boolean extract;

    ClusterMode(boolean insert, boolean extract) {
        this.insert = insert;
        this.extract = extract;
    }

    public boolean allowsInsert() {
        return this.insert;
    }

    public boolean allowsExtract() {
        return this.extract;
    }
}
