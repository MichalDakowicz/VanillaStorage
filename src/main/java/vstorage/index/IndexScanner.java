package vstorage.index;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ServerLevel;
import vstorage.config.VSConfig;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NodeKind;

/**
 * The staggered diff scan (OVERVIEW §10) — how the index notices changes nobody told us about.
 *
 * <p>Our own moves update the index synchronously and are always right. This exists for everything else: a
 * player emptying a chest by hand, a hopper feeding a barrel, another mod writing into a container. There is no
 * hook that reliably covers those, so the index re-reads clusters on a schedule — and the entire design of that
 * schedule is about the cost being bounded and visible rather than proportional to how much storage you built.
 *
 * <p><b>Round-robin rather than a due-time queue.</b> Each tick the scanner advances a cursor through the link
 * list and reads {@code ceil(clusters / scanInterval)} of them, capped by {@code maxScansPerTick}. Every
 * cluster is therefore visited once per {@code scanInterval} with no per-tick pass over the whole network and
 * no priority queue to maintain — the stagger falls out of the cursor instead of being scheduled.
 *
 * <p><b>Adaptive back-off.</b> A cluster that comes back unchanged earns a doubling number of turns to sit out,
 * up to {@code maxScanInterval}; any change resets it. A wall of archive shulkers nobody touches settles at one
 * read every ten seconds, while the chest you are actively using stays at the base interval. Skipping is
 * bounded so that a fully backed-off network cannot make one tick walk the entire list looking for work.
 *
 * <p><b>Offline clusters cost nothing.</b> A cluster whose chunks are gone reads as "no handlers" and its
 * snapshot is left alone (§3.3), so a network stretching across unloaded terrain is not a per-tick tax.
 */
public final class IndexScanner {
    /** How many cursor steps one tick may take looking for work, as a multiple of its scan budget. */
    private static final int SKIP_BUDGET_FACTOR = 4;

    /** How often the link order is rebuilt even when the count has not changed, in ticks. */
    private static final int ORDER_REBUILD_INTERVAL = 200;

    private final LongArrayList order = new LongArrayList();

    /**
     * The earliest tick each cluster may be read again.
     *
     * <p>The budget bounds how many clusters a tick may read; this bounds how often <em>one</em> cluster is
     * read, and both are needed. Without it a three-cluster network came round every three ticks whatever
     * {@code scanInterval} said, so the config value that is supposed to trade freshness for cost did nothing
     * at all on exactly the networks small enough for the cursor to lap them.
     */
    private final Long2LongMap dueAt = new Long2LongOpenHashMap();

    private final Long2IntMap backOff = new Long2IntOpenHashMap();

    private int cursor;
    private long orderBuiltAt = Long.MIN_VALUE;

    // Diagnostics for the Hub screen's Diagnostics tab (§6, tab 6), which reports measured cost rather than
    // the configured budget — a laggy setup should be diagnosable by the player, not a mystery.
    private double averageTickNanos;
    private long lastTickNanos;
    private long ticksScanned;

    /**
     * How many samples the moving average spans. Short on purpose: the number is "what is this costing now",
     * and a window long enough to still carry the first post-load sample answers a different question.
     */
    private static final long AVERAGE_WINDOW = 20L;

    /**
     * One tick of scanning.
     *
     * @param gameTime the level's game time, used to stagger and to decide when the link order is stale
     */
    public void tick(ServerLevel level, NetworkGraphData data, long gameTime) {
        VSConfig.Server config = VSConfig.SERVER;

        this.refreshOrder(data, gameTime);
        if (this.order.isEmpty()) {
            return;
        }

        int budget = ScanBudget.scansThisTick(
                this.order.size(), config.scanInterval.get(), config.maxScansPerTick.get());
        if (budget <= 0) {
            return;
        }

        long startedAt = System.nanoTime();
        int steps = 0;
        int maxSteps = budget * SKIP_BUDGET_FACTOR;
        int scanned = 0;

        while (scanned < budget && steps < maxSteps) {
            steps++;
            long linkPos = this.order.getLong(this.cursor);
            this.cursor = (this.cursor + 1) % this.order.size();

            if (gameTime < this.dueAt.get(linkPos)) {
                continue;
            }

            scanned++;
            this.scan(level, data, linkPos, config, gameTime);
        }

        if (scanned > 0) {
            this.record(System.nanoTime() - startedAt);
        }
    }

    /**
     * Reads one network's clusters now, for the moment a screen opens on it.
     *
     * <p>Only the ones the index has never seen, which is what keeps this from being a network-wide read on
     * every right-click: a link that has been scanned once has a snapshot, and the staggered pass keeps it
     * fresh. A link that has not — a terminal placed onto a wall of chests a moment ago, a cluster whose chunk
     * has just come back — would otherwise show an empty terminal until the round-robin cursor reached it,
     * which is AG2's "doesn't always find items on place".
     *
     * <p>Bounded by the number of unscanned links, which is zero on every network that has been open once.
     */
    public void prime(ServerLevel level, NetworkGraphData data, LongList links, long gameTime) {
        VSConfig.Server config = VSConfig.SERVER;
        for (int i = 0; i < links.size(); i++) {
            long linkPos = links.getLong(i);
            if (!data.index().hasSnapshot(linkPos)) {
                this.scan(level, data, linkPos, config, gameTime);
            }
        }
    }

    private void scan(
            ServerLevel level, NetworkGraphData data, long linkPos, VSConfig.Server config, long gameTime) {
        // membersOf re-derives the cluster if the cache marked it dirty, which is the same bounded flood fill
        // a placement would have paid for. It is deliberately part of the scan budget rather than free work.
        LongSet members = data.clusters().membersOf(linkPos);
        boolean changed = data.index().refresh(level, linkPos, members);

        int interval = Math.max(1, config.scanInterval.get());
        if (!config.adaptiveBackOff.get() || changed) {
            // A cluster that just changed is a cluster somebody is using, so it goes back to the base rate.
            this.backOff.remove(linkPos);
            this.dueAt.put(linkPos, gameTime + interval);
            return;
        }

        // Doubling, expressed in whole scan intervals so the config reads the way it is documented: a cluster
        // at back-off level n is visited every scanInterval * 2^n ticks, up to maxScanInterval.
        int next = ScanBudget.nextBackOffMultiplier(
                this.backOff.get(linkPos), interval, config.effectiveMaxScanInterval());
        this.backOff.put(linkPos, next);
        this.dueAt.put(linkPos, gameTime + (long) interval * next);
    }

    /**
     * Rebuilds the round-robin order when the link set may have moved under us.
     *
     * <p>Rebuilding on a count change catches the ordinary cases immediately; the periodic rebuild catches the
     * one it cannot see, a link removed and another placed in the same tick. Scanning a link that has since
     * been removed is harmless — it has no cluster, so the scan reads nothing — which is why "eventually" is
     * an acceptable answer here and a hook on every link placement is not needed.
     */
    private void refreshOrder(NetworkGraphData data, long gameTime) {
        LongSet links = data.wiring().positionsOfKind(NodeKind.LINK);
        boolean stale = links.size() != this.order.size() || gameTime - this.orderBuiltAt >= ORDER_REBUILD_INTERVAL;
        if (!stale) {
            return;
        }

        this.order.clear();
        for (LongIterator it = links.iterator(); it.hasNext();) {
            this.order.add(it.nextLong());
        }
        this.orderBuiltAt = gameTime;
        if (this.cursor >= this.order.size()) {
            this.cursor = 0;
        }

        // Back-off state for links that no longer exist would otherwise accumulate forever on a world where
        // storage is rebuilt often.
        this.dueAt.keySet().removeIf((long pos) -> !links.contains(pos));
        this.backOff.keySet().removeIf((long pos) -> !links.contains(pos));
    }

    private void record(long nanos) {
        // An exponential moving average rather than a total: the tab shows "cost per tick right now", and a
        // world that has been running for a week should not report its average since load. Ticks that scanned
        // nothing are not averaged in — they are free, and counting them would flatter the figure.
        //
        // The first few samples after a world loads are dominated by class loading and first capability
        // resolution and read far above the steady-state cost. That is honest rather than a defect: the number
        // is what the server is actually paying right now, and it settles within seconds.
        this.ticksScanned++;
        this.lastTickNanos = nanos;
        this.averageTickNanos += (nanos - this.averageTickNanos) / Math.min(this.ticksScanned, AVERAGE_WINDOW);
    }

    // ------------------------------------------------------------ diagnostics

    /** Measured scan cost per tick in milliseconds — the number §10 promises the player can see. */
    public double averageTickMillis() {
        return this.averageTickNanos / 1_000_000.0;
    }

    /** The most recent scanning tick's cost, in milliseconds. The average's raw material. */
    public double lastTickMillis() {
        return this.lastTickNanos / 1_000_000.0;
    }

    public int scheduledClusterCount() {
        return this.order.size();
    }

    /** How many clusters have backed off to a longer interval than the base one. */
    public int backedOffClusterCount() {
        return this.backOff.size();
    }
}
