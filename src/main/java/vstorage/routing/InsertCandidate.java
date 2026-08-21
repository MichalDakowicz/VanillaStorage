package vstorage.routing;

/**
 * One cluster, as the insert algorithm sees it (OVERVIEW §5.1).
 *
 * <p>Everything that could <em>disqualify</em> a cluster — mode, filter, sticky, capacity guard, being offline
 * — has already been applied by the time one of these exists. What is left is arithmetic, which is exactly the
 * split that lets {@link InsertPlanner} be tested without a world.
 *
 * @param clusterKey   the packed position of the cluster's Storage Link. Stable across the cluster growing, and
 *                     the final tiebreak, so a tie never flickers between two targets from one call to the next
 * @param priority     the cluster's insert priority (§5.4)
 * @param topUpSpace   how many more of <em>this</em> item fit into slots that already hold it. Non-zero is what
 *                     makes a cluster a pass-1 candidate, and is the whole of why drawer-first needs no config
 * @param freeSlots    empty slots left after the capacity guard. The fill-up tiebreak counts slots rather than
 *                     items, so a nearly-full chest wins over an empty one regardless of stack size
 * @param freeSpace    how many of this item those free slots could hold
 */
public record InsertCandidate(long clusterKey, int priority, int topUpSpace, int freeSlots, int freeSpace) {
    public InsertCandidate {
        if (topUpSpace < 0 || freeSlots < 0 || freeSpace < 0) {
            throw new IllegalArgumentException("Insert capacities are counts and cannot be negative");
        }
    }

    /** Whether this cluster can take part in the top-up pass. */
    public boolean canTopUp() {
        return this.topUpSpace > 0;
    }

    /** Whether this cluster can be a new home for the item. */
    public boolean canHouse() {
        return this.freeSlots > 0 && this.freeSpace > 0;
    }
}
