package vstorage.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The extract order of OVERVIEW §5.2. */
class ExtractPlannerTest {
    private static ExtractCandidate cluster(long key, int priority, int available, int partial, int distance) {
        return new ExtractCandidate(key, priority, available, partial, distance);
    }

    @Test
    @DisplayName("priority decides before any strategy does")
    void priorityFirst() {
        ExtractCandidate archive = cluster(1L, -50, 640, 640, 1);
        ExtractCandidate drawer = cluster(2L, 20, 640, 0, 40);

        List<RoutingStep> plan = ExtractPlanner.plan(List.of(archive, drawer), 64, ExtractStrategy.CONSOLIDATE);

        assertEquals(2L, plan.getFirst().clusterKey());
    }

    @Test
    @DisplayName("CONSOLIDATE finishes off partial stacks first, so storage tidies itself")
    void consolidatePrefersPartialStacks() {
        ExtractCandidate fullStacks = cluster(1L, 0, 640, 0, 0);
        ExtractCandidate remnant = cluster(2L, 0, 17, 17, 0);

        List<RoutingStep> plan = ExtractPlanner.plan(List.of(fullStacks, remnant), 8, ExtractStrategy.CONSOLIDATE);

        assertEquals(2L, plan.getFirst().clusterKey());
    }

    @Test
    @DisplayName("DRAIN_FULL takes from the fullest cluster instead")
    void drainFullPrefersTheFullest() {
        ExtractCandidate fullStacks = cluster(1L, 0, 640, 0, 0);
        ExtractCandidate remnant = cluster(2L, 0, 17, 17, 0);

        List<RoutingStep> plan = ExtractPlanner.plan(List.of(remnant, fullStacks), 8, ExtractStrategy.DRAIN_FULL);

        assertEquals(1L, plan.getFirst().clusterKey());
    }

    @Test
    @DisplayName("NEAREST takes from the closest cluster to the terminal in use")
    void nearestPrefersShortestDistance() {
        ExtractCandidate far = cluster(1L, 0, 640, 640, 90);
        ExtractCandidate near = cluster(2L, 0, 64, 0, 3);

        List<RoutingStep> plan = ExtractPlanner.plan(List.of(far, near), 8, ExtractStrategy.NEAREST);

        assertEquals(2L, plan.getFirst().clusterKey());
    }

    @Test
    @DisplayName("a request larger than the network holds plans everything there is and stops")
    void partialFulfilment() {
        List<ExtractCandidate> candidates =
                List.of(cluster(1L, 0, 30, 30, 0), cluster(2L, 0, 12, 12, 0));

        List<RoutingStep> plan = ExtractPlanner.plan(candidates, 100, ExtractStrategy.CONSOLIDATE);

        assertEquals(42, plan.stream().mapToInt(RoutingStep::amount).sum());
    }

    @Test
    @DisplayName("clusters holding none of the item never enter a plan")
    void emptyClustersAreSkipped() {
        assertTrue(ExtractPlanner.plan(List.of(cluster(1L, 50, 0, 0, 0)), 4, ExtractStrategy.CONSOLIDATE)
                .isEmpty());
    }

    @Test
    @DisplayName("equal candidates order by cluster key under every strategy")
    void stableOrderUnderEveryStrategy() {
        ExtractCandidate low = cluster(3L, 0, 64, 64, 5);
        ExtractCandidate high = cluster(8L, 0, 64, 64, 5);

        for (ExtractStrategy strategy : ExtractStrategy.values()) {
            assertEquals(
                    3L,
                    ExtractPlanner.plan(List.of(high, low), 1, strategy).getFirst().clusterKey(),
                    strategy.name());
        }
    }
}
