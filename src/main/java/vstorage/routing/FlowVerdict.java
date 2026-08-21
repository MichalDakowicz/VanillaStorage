package vstorage.routing;

/**
 * Why one cluster did or did not get the item, for the Flow tab (OVERVIEW §6, tab 3).
 *
 * <p>An enum rather than a sentence, so the server never ships prose and a resource pack can rephrase every
 * line. The order matters: the Flow tab sorts by it, so the winners are at the top and the reasons a cluster
 * was never in the running are at the bottom, which is the order a player reads the answer in.
 */
public enum FlowVerdict {
    /** Pass 1 took it: the cluster already holds this item and had room in those stacks (§5.1). */
    CHOSEN_TOP_UP,

    /** Pass 2 took it: the cluster gave the item a new home (§5.1). */
    CHOSEN_NEW_HOME,

    /**
     * Pass 2 took it, and the cluster <em>does</em> already hold the item — its stacks of it are simply full.
     *
     * <p>Its own verdict because the plain "new home" line on a chest visibly containing the item looks like the
     * top-up pass failing. It is the same decision; this says which chest it was made about.
     */
    CHOSEN_NEW_HOME_HELD,

    /** Extraction took it from here (§5.2). */
    CHOSEN_EXTRACT,

    /** It qualified on every rule and simply lost the sort — usually to a higher priority. */
    ELIGIBLE,

    /** Insert: nothing left to fill, once the capacity guard has had its share. */
    NO_ROOM,

    /** Insert: sticky, and this cluster does not already hold the item (§5.4). */
    STICKY,

    /** Extract: the cluster does not hold the item at all. */
    ABSENT,

    /** The mode forbids this direction — read-only, insert-only, extract-only (§5.4). */
    MODE,

    /** The cluster's filter rejects the item (§5.4). */
    FILTER,

    /** The chunk is not loaded, so the cluster is listed but cannot move anything (§3.3). */
    OFFLINE,

    /** An explicit void sink would have destroyed the leftover rather than storing it (§5.4). */
    VOID_SINK;

    public boolean chosen() {
        return this == CHOSEN_TOP_UP
                || this == CHOSEN_NEW_HOME
                || this == CHOSEN_NEW_HOME_HELD
                || this == CHOSEN_EXTRACT;
    }

    /** The translation key for the one-line reason the tab prints beside the cluster. */
    public String translationKey() {
        return "gui.vstorage.hub.flow.verdict." + this.name().toLowerCase(java.util.Locale.ROOT);
    }
}
