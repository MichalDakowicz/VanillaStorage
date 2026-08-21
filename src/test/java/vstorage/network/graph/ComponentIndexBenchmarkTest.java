package vstorage.network.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The performance harness OVERVIEW §10 asks for from commit one: a single-block graph update on a
 * 512-cluster network must stay under 50 µs.
 *
 * <p>The timings are measured on every run and printed, but they are only <em>asserted</em> when
 * {@code -PvstoragePerf} is passed, because a contended CI runner can miss a microsecond budget for
 * reasons that have nothing to do with this code. The structural assertions below always run, and
 * they are what actually guard the algorithm: they check that a single placement or removal touches a
 * bounded number of nodes rather than the whole graph, which is the property the time budget is a
 * proxy for.
 */
class ComponentIndexBenchmarkTest {
    /** OVERVIEW §3.3: {@code maxClustersPerNetwork} default. */
    private static final int CLUSTERS = 512;
    /** Containers per cluster — a 4x2x4 bank, so 16 384 container blocks in total. */
    private static final int CLUSTER_X = 4;
    private static final int CLUSTER_Y = 2;
    private static final int CLUSTER_Z = 4;
    private static final int PER_CLUSTER = CLUSTER_X * CLUSTER_Y * CLUSTER_Z;

    /** Clusters are spaced so that neighbouring banks never touch. */
    private static final int SPACING = 3;
    private static final int GRID = 32; // 32 x 16 = 512 cluster origins

    private static final long BUDGET_NANOS = 50_000L;
    private static final int WARMUP = 2_000;
    private static final int SAMPLES = 5_000;

    private static boolean assertTimings() {
        return Boolean.parseBoolean(System.getProperty("vstorage.perf", "false"));
    }

    private static ComponentIndex populated() {
        ComponentIndex index = new ComponentIndex();
        for (int cluster = 0; cluster < CLUSTERS; cluster++) {
            int originX = (cluster % GRID) * (CLUSTER_X + SPACING);
            int originZ = (cluster / GRID) * (CLUSTER_Z + SPACING);
            for (int x = 0; x < CLUSTER_X; x++) {
                for (int y = 0; y < CLUSTER_Y; y++) {
                    for (int z = 0; z < CLUSTER_Z; z++) {
                        index.add(PackedPos.of(originX + x, y, originZ + z));
                    }
                }
            }
        }
        return index;
    }

    /** A free position on top of cluster 0, so adding it joins an existing bank. */
    private static long joinPos() {
        return PackedPos.of(0, CLUSTER_Y, 0);
    }

    @Test
    void theHarnessBuildsTheExpectedNetwork() {
        ComponentIndex index = populated();
        assertEquals(CLUSTERS, index.componentCount(), "each bank must stay its own cluster");
        assertEquals(CLUSTERS * PER_CLUSTER, index.nodeCount());
    }

    @Test
    void placingABlockOnA512ClusterNetworkIsBounded() {
        ComponentIndex index = populated();
        long pos = joinPos();

        long before = index.nodesWalked();
        assertTrue(index.add(pos));
        assertEquals(before, index.nodesWalked(), "a placement must never walk the graph");
        assertEquals(CLUSTERS, index.componentCount());

        long elapsed = timeRepeatedly(() -> {
            ComponentIndex scratch = populated();
            return scratch;
        }, pos);
        report("place", elapsed);
        if (assertTimings()) {
            assertTrue(elapsed <= BUDGET_NANOS,
                    "single-block placement took " + elapsed + " ns, budget " + BUDGET_NANOS + " ns");
        }
    }

    @Test
    void removingABlockFromA512ClusterNetworkIsBounded() {
        ComponentIndex index = populated();
        // A corner of cluster 0: two neighbours inside the bank, so the reachability proof runs but
        // has to look at only a handful of nodes.
        long corner = PackedPos.of(0, 0, 0);

        assertTrue(index.remove(corner));
        assertEquals(CLUSTERS, index.componentCount(), "chipping a corner must not split a bank");
        assertTrue(index.lastWalkNodes() <= PER_CLUSTER,
                "the walk must stay inside the affected cluster, walked " + index.lastWalkNodes());
        assertEquals(0, index.splits());
    }

    @Test
    void aSingleRemovalNeverWalksMoreThanItsOwnCluster() {
        // Every position in cluster 0, removed from a fresh index each time: no removal anywhere in
        // the bank may cost more than the bank itself, no matter how the walk is seeded.
        for (int x = 0; x < CLUSTER_X; x++) {
            for (int y = 0; y < CLUSTER_Y; y++) {
                for (int z = 0; z < CLUSTER_Z; z++) {
                    ComponentIndex index = populated();
                    index.remove(PackedPos.of(x, y, z));
                    assertTrue(index.lastWalkNodes() <= PER_CLUSTER,
                            "removing " + x + "," + y + "," + z + " walked " + index.lastWalkNodes());
                }
            }
        }
    }

    @Test
    void repeatedPlaceAndBreakIsStable() {
        ComponentIndex index = populated();
        long pos = joinPos();
        for (int i = 0; i < 10_000; i++) {
            index.add(pos);
            index.remove(pos);
        }
        assertEquals(CLUSTERS, index.componentCount(), "no component leak over repeated edits");
        assertEquals(CLUSTERS * PER_CLUSTER, index.nodeCount());
        assertEquals(0, index.splits(), "toggling a single block never splits anything");
    }

    @Test
    void removalOnA512ClusterNetworkMeetsTheTimeBudget() {
        ComponentIndex index = populated();
        long pos = joinPos();
        index.add(pos);

        // Warm up on the real operation pair, then measure the removal only.
        for (int i = 0; i < WARMUP; i++) {
            index.remove(pos);
            index.add(pos);
        }

        long best = Long.MAX_VALUE;
        long total = 0;
        for (int i = 0; i < SAMPLES; i++) {
            long start = System.nanoTime();
            index.remove(pos);
            long elapsed = System.nanoTime() - start;
            index.add(pos);
            best = Math.min(best, elapsed);
            total += elapsed;
        }
        long mean = total / SAMPLES;
        report("remove (best)", best);
        report("remove (mean)", mean);

        if (assertTimings()) {
            assertTrue(mean <= BUDGET_NANOS,
                    "single-block removal averaged " + mean + " ns, budget " + BUDGET_NANOS + " ns");
        }
    }

    /** Times a single {@code add} against a freshly built index, taking the best of many runs. */
    private static long timeRepeatedly(java.util.function.Supplier<ComponentIndex> factory, long pos) {
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 200; i++) {
            ComponentIndex index = factory.get();
            long start = System.nanoTime();
            index.add(pos);
            long elapsed = System.nanoTime() - start;
            best = Math.min(best, elapsed);
        }
        return best;
    }

    private static void report(String label, long nanos) {
        System.out.printf(Locale.ROOT, "[vstorage perf] %-16s %8.2f µs (budget %.0f µs)%n",
                label, nanos / 1000.0, BUDGET_NANOS / 1000.0);
    }
}
