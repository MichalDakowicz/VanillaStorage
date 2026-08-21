package vstorage.routing;

/**
 * One line of a routing plan: move this much through this cluster.
 *
 * <p>A plan is a list of these in the order they should be attempted. The amounts are <em>caps</em>, not
 * promises — a container can refuse more than its reported capacity suggested, and the executor is expected to
 * carry the shortfall on to the next step rather than assume the plan was right (§5.6: nothing is voided
 * because arithmetic disagreed with a handler).
 *
 * @param clusterKey the cluster's link position
 * @param amount     the most this step should move, always positive
 * @param reason     why this cluster was chosen, for the routing inspector (§5.6) and the Flow tab (§6, tab 3)
 */
public record RoutingStep(long clusterKey, int amount, Reason reason) {
    public RoutingStep {
        if (amount <= 0) {
            throw new IllegalArgumentException("A routing step that moves nothing should not exist");
        }
    }

    /** The rule that put a step in the plan. Kept as an enum so the UI can phrase it, rather than as text. */
    public enum Reason {
        /** Pass 1: the cluster already holds the item and had room in those stacks (§5.1). */
        TOP_UP,

        /** Pass 2: the cluster had a free slot to give the item a new home (§5.1). */
        NEW_HOME,

        /** Extraction: the cluster holds the item and won its priority group (§5.2). */
        EXTRACT
    }
}
