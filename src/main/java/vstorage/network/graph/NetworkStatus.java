package vstorage.network.graph;

/**
 * Whether a connected graph of network-carrying blocks is a working network (OVERVIEW §3.3).
 *
 * <p>There is no partial-function state on purpose: a graph with no hub does nothing, a graph with two
 * hubs does nothing and says so. Failures are never silent, because a storage network that half works is
 * worse to diagnose than one that plainly refuses.
 */
public enum NetworkStatus {
    /** No hub on the graph. Inert: it carries nothing and no terminal on it opens. */
    INERT,

    /** Exactly one hub. The normal state. */
    ACTIVE,

    /**
     * Two or more hubs on one graph. Both are outlined red and warn in chat; the network does not
     * partially function while the conflict stands.
     */
    HUB_CONFLICT;

    public boolean isActive() {
        return this == ACTIVE;
    }

    /** The status implied by a hub count, which is the whole of the single-hub invariant. */
    public static NetworkStatus forHubCount(int hubs) {
        if (hubs == 0) {
            return INERT;
        }
        return hubs == 1 ? ACTIVE : HUB_CONFLICT;
    }
}
