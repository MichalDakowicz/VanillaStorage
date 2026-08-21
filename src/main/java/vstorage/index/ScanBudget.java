package vstorage.index;

/**
 * The diff scan's arithmetic, on its own so it can be asserted without a world (OVERVIEW §10).
 *
 * <p>Two numbers decide whether a very large network costs the tick loop anything, and both are here rather
 * than inline in {@link IndexScanner}: how many clusters one tick may read, and how long a cluster that never
 * changes may sit out. Everything else about scanning is bookkeeping around these.
 *
 * <p>The property that matters is that <b>cost is bounded by config, not by how much storage was built</b>. A
 * network of 512 clusters and one of 50,000 both read at most {@code maxScansPerTick} clusters per tick; the
 * larger one simply takes longer to come round again. That is the difference between a mod that scales and one
 * that is fine until somebody builds a real base.
 */
public final class ScanBudget {
    private ScanBudget() {}

    /**
     * How many clusters this tick should read.
     *
     * <p>Enough to cover the whole network once per {@code scanInterval} — so the promise "external changes are
     * noticed within a second" holds for small networks — but never more than {@code maxScansPerTick}, which is
     * the hard ceiling that keeps a large one from ever being expensive.
     */
    public static int scansThisTick(int clusters, int scanInterval, int maxScansPerTick) {
        if (clusters <= 0) {
            return 0;
        }
        int fairShare = Math.ceilDiv(clusters, Math.max(1, scanInterval));
        return Math.min(Math.max(1, fairShare), Math.max(1, maxScansPerTick));
    }

    /**
     * How long, in whole scan intervals, a cluster should wait before its next read.
     *
     * <p>Doubling with a ceiling: a chest somebody is actively using stays at the base interval, while a wall of
     * archive shulkers nobody touches drifts out to {@code maxScanInterval} and stops costing anything. Any
     * observed change resets it to 1, which is what keeps "late, never lost" true.
     *
     * @param previousMultiplier the cluster's current multiplier, 0 or 1 for one that has never backed off
     */
    public static int nextBackOffMultiplier(int previousMultiplier, int scanInterval, int maxScanInterval) {
        int ceiling = Math.max(1, Math.max(scanInterval, maxScanInterval) / Math.max(1, scanInterval));
        return Math.min(Math.max(1, previousMultiplier * 2), ceiling);
    }

    /**
     * The worst-case ticks between two reads of the same cluster, given the budget.
     *
     * <p>The number to look at when asking "could the terminal be a minute out of date": it is the round-trip
     * of the cursor when every cluster is due at once.
     */
    public static int worstCaseInterval(int clusters, int scanInterval, int maxScansPerTick) {
        int perTick = scansThisTick(clusters, scanInterval, maxScansPerTick);
        return perTick == 0 ? 0 : Math.ceilDiv(clusters, perTick);
    }
}
