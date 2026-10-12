package vstorage.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The insert order of OVERVIEW §5.1, asserted as arithmetic. */
class InsertPlannerTest {
    private static InsertCandidate cluster(long key, int priority, int topUp, int freeSlots, int freeSpace) {
        return new InsertCandidate(key, priority, topUp, freeSlots, freeSpace);
    }

    @Test
    @DisplayName("the top-up pass beats priority — this is why drawer-first needs no configuration")
    void topUpBeatsPriority() {
        // A drawer at priority 0 that already holds the item, against a chest configured far above it.
        InsertCandidate drawer = cluster(1L, 0, 64, 0, 0);
        InsertCandidate chest = cluster(2L, 100, 0, 27, 1728);

        List<RoutingStep> plan = InsertPlanner.plan(List.of(chest, drawer), 32, true, false);

        assertEquals(1, plan.size());
        assertEquals(1L, plan.getFirst().clusterKey());
        assertEquals(RoutingStep.Reason.TOP_UP, plan.getFirst().reason());
    }

    @Test
    @DisplayName("strict.noTopUpPass hands the same items to priority instead")
    void noTopUpPassFallsBackToPriority() {
        InsertCandidate drawer = cluster(1L, 0, 64, 1, 64);
        InsertCandidate chest = cluster(2L, 100, 0, 27, 1728);

        List<RoutingStep> plan = InsertPlanner.plan(List.of(chest, drawer), 32, false, false);

        assertEquals(1, plan.size());
        assertEquals(2L, plan.getFirst().clusterKey());
        assertEquals(RoutingStep.Reason.NEW_HOME, plan.getFirst().reason());
    }

    @Test
    @DisplayName("ties fill the fullest container first rather than smearing across both")
    void fillUpRatherThanSmear() {
        InsertCandidate nearlyFull = cluster(1L, 0, 0, 1, 64);
        InsertCandidate empty = cluster(2L, 0, 0, 27, 1728);

        List<RoutingStep> plan = InsertPlanner.plan(List.of(empty, nearlyFull), 64, true, false);

        assertEquals(1L, plan.getFirst().clusterKey());
    }

    @Test
    @DisplayName("spread mode inverts exactly that tiebreak and nothing else")
    void spreadModeInvertsTheTiebreak() {
        InsertCandidate nearlyFull = cluster(1L, 0, 0, 1, 64);
        InsertCandidate empty = cluster(2L, 0, 0, 27, 1728);

        List<RoutingStep> plan = InsertPlanner.plan(List.of(nearlyFull, empty), 64, true, true);

        assertEquals(2L, plan.getFirst().clusterKey());
    }

    @Test
    @DisplayName("a cluster that topped up can still be a new home for the overflow")
    void topUpThenNewHomeInTheSameCluster() {
        InsertCandidate drawer = cluster(1L, 20, 10, 2, 128);

        List<RoutingStep> plan = InsertPlanner.plan(List.of(drawer), 40, true, false);

        assertEquals(2, plan.size());
        assertEquals(new RoutingStep(1L, 10, RoutingStep.Reason.TOP_UP), plan.get(0));
        assertEquals(new RoutingStep(1L, 30, RoutingStep.Reason.NEW_HOME), plan.get(1));
    }

    @Test
    @DisplayName("a plan never promises more than the request")
    void neverOverAllocates() {
        List<InsertCandidate> candidates = List.of(
                cluster(1L, 10, 0, 27, 1728), cluster(2L, 5, 0, 27, 1728), cluster(3L, 0, 0, 27, 1728));

        List<RoutingStep> plan = InsertPlanner.plan(candidates, 100, true, false);

        assertEquals(100, plan.stream().mapToInt(RoutingStep::amount).sum());
    }

    @Test
    @DisplayName("nothing accepting the item is an empty plan — a rejection, never a void")
    void fullNetworkRejects() {
        List<InsertCandidate> full = List.of(cluster(1L, 10, 0, 0, 0), cluster(2L, 0, 0, 0, 0));

        assertTrue(InsertPlanner.plan(full, 64, true, false).isEmpty());
    }

    @Test
    @DisplayName("fallbacks retain every destination after three or more rejecting containers")
    void fallbacksDoNotStopAtThreeRefusals() {
        var candidates = List.of(cluster(1, 40, 0, 27, 1728), cluster(2, 30, 0, 27, 1728),
                cluster(3, 20, 0, 27, 1728), cluster(4, 10, 0, 27, 1728), cluster(5, 0, 4, 0, 0));
        var plan = InsertPlanner.withFallbacks(candidates, 12, true, false);
        assertEquals(List.of(5L, 1L, 2L, 3L, 4L), plan.stream().map(RoutingStep::clusterKey).toList());
        assertEquals(4, plan.getFirst().amount());
        assertEquals(12, plan.getLast().amount());
    }

    @Test
    @DisplayName("fallback capacity does not overflow even when total storage exceeds an integer")
    void hugeFallbackCapacities() {
        var plan = InsertPlanner.withFallbacks(List.of(cluster(1, 1, Integer.MAX_VALUE, 1, Integer.MAX_VALUE),
                cluster(2, 0, 0, 1, Integer.MAX_VALUE)), Integer.MAX_VALUE, true, false);
        assertEquals(3, plan.size());
        assertTrue(plan.stream().allMatch(step -> step.amount() == Integer.MAX_VALUE));
        assertTrue(InsertPlanner.withFallbacks(List.of(), 0, true, false).isEmpty());
    }

    @Test
    @DisplayName("equal candidates order by cluster key, so a target never flickers between calls")
    void stableOrderOnEqualCandidates() {
        InsertCandidate low = cluster(7L, 0, 0, 5, 320);
        InsertCandidate high = cluster(9L, 0, 0, 5, 320);

        List<RoutingStep> first = InsertPlanner.plan(List.of(high, low), 1, true, false);
        List<RoutingStep> second = InsertPlanner.plan(List.of(low, high), 1, true, false);

        assertEquals(7L, first.getFirst().clusterKey());
        assertEquals(first, second);
    }
}
