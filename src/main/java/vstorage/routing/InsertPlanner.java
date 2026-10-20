package vstorage.routing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The insert algorithm (OVERVIEW §5.1), as pure arithmetic over {@link InsertCandidate}s.
 *
 * <pre>
 * PASS 1 — top-up:   clusters that ALREADY contain the item and can merge into an existing
 *                    non-full slot
 * PASS 2 — new home: clusters with a free slot
 *
 * within each pass, sort by:
 *    insertPriority DESC
 *    then fewest free slots remaining   (fill up, don't smear)
 *         [spreadInstead: most free slots, for round-robin]
 *    then stable cluster key            (deterministic, no target flicker)
 * </pre>
 *
 * <p><b>Why the top-up pass is the whole of "drawer-first needs no configuration".</b> A limited barrel or a
 * drawer already contains its item, so pass 1 finds it before any chest is even considered — no tag, no
 * priority, no player decision required. Priorities then override the details rather than having to express the
 * basic behaviour. {@code strict.noTopUpPass} (§13.6) turns pass 1 off for players who want blunt control, and
 * that is the only thing that switch does.
 *
 * <p><b>Why the tiebreak counts slots rather than space.</b> "Fewest free slots" fills a nearly-full chest
 * before an empty one, so storage compacts instead of smearing one stack into every container on the network.
 * Counting free <em>space</em> instead would rank a chest with one empty slot for a stack-of-16 item above a
 * chest with one empty slot for a stack-of-64 item, which is not a difference a player would recognise.
 *
 * <p><b>Why every sort ends on the cluster key.</b> §5.6: a stable final tiebreak is what stops two equally
 * good targets from alternating between calls, which would scatter a delivery across both and make routing
 * unpredictable to watch.
 */
public final class InsertPlanner {
    private InsertPlanner() {}

    /**
     * Ordered capacity caps including fallbacks, since real handlers may reject an earlier destination.
     * Each cap is bounded by the request independently; there is no sum that can overflow on large networks.
     * Execution stops as soon as the request is filled.
     */
    public static List<RoutingStep> withFallbacks(
            List<InsertCandidate> candidates, int amount, boolean topUpPass, boolean spreadInstead) {
        if (amount <= 0) return List.of();
        List<RoutingStep> result = new ArrayList<>();
        if (topUpPass) {
            for (InsertCandidate candidate : sorted(candidates, InsertCandidate::canTopUp, spreadInstead)) {
                result.add(new RoutingStep(candidate.clusterKey(), Math.min(amount, candidate.topUpSpace()),
                        RoutingStep.Reason.TOP_UP));
            }
        }
        for (InsertCandidate candidate : sorted(candidates, InsertCandidate::canHouse, spreadInstead)) {
            result.add(new RoutingStep(candidate.clusterKey(), Math.min(amount, candidate.freeSpace()),
                    RoutingStep.Reason.NEW_HOME));
        }
        return result;
    }

    /**
     * Plans where {@code amount} of one item should go.
     *
     * @param candidates    clusters already filtered for mode, filter, sticky, capacity guard and online state
     * @param amount        how much to place, positive
     * @param topUpPass     whether pass 1 runs. False mirrors {@code strict.noTopUpPass}
     * @param spreadInstead sort ties by <em>most</em> free slots rather than fewest, i.e. round-robin spreading
     *                      rather than filling up. The {@code insertFillOrder} config
     * @return the steps to attempt, in order. Shorter than the request when the network cannot hold it all,
     *         and empty when nothing accepts it — which is a rejection, never a void (§5.6)
     */
    public static List<RoutingStep> plan(
            List<InsertCandidate> candidates, int amount, boolean topUpPass, boolean spreadInstead) {
        if (amount <= 0 || candidates.isEmpty()) {
            return List.of();
        }

        List<RoutingStep> plan = new ArrayList<>(Math.min(4, candidates.size()));
        int remaining = amount;

        if (topUpPass) {
            remaining = allocate(
                    plan,
                    sorted(candidates, InsertCandidate::canTopUp, spreadInstead),
                    remaining,
                    InsertCandidate::topUpSpace,
                    RoutingStep.Reason.TOP_UP);
        }

        if (remaining > 0) {
            // Deliberately re-considers clusters that already took part in pass 1: a drawer that filled its
            // existing stacks can still have an empty slot, and refusing to use it would send the overflow to a
            // chest while the right container sat there with room.
            remaining = allocate(
                    plan,
                    sorted(candidates, InsertCandidate::canHouse, spreadInstead),
                    remaining,
                    InsertCandidate::freeSpace,
                    RoutingStep.Reason.NEW_HOME);
        }

        return plan;
    }

    /** Walks a sorted pass, taking as much as each cluster's capacity allows until the request is met. */
    private static int allocate(
            List<RoutingStep> plan,
            List<InsertCandidate> pass,
            int remaining,
            java.util.function.ToIntFunction<InsertCandidate> capacity,
            RoutingStep.Reason reason) {
        for (InsertCandidate candidate : pass) {
            if (remaining <= 0) {
                break;
            }
            int room = capacity.applyAsInt(candidate);
            if (room <= 0) {
                continue;
            }
            int moved = Math.min(remaining, room);
            plan.add(new RoutingStep(candidate.clusterKey(), moved, reason));
            remaining -= moved;
        }
        return remaining;
    }

    private static List<InsertCandidate> sorted(
            List<InsertCandidate> candidates,
            java.util.function.Predicate<InsertCandidate> eligible,
            boolean spreadInstead) {
        List<InsertCandidate> pass = new ArrayList<>(candidates.size());
        for (InsertCandidate candidate : candidates) {
            if (eligible.test(candidate)) {
                pass.add(candidate);
            }
        }
        pass.sort(comparator(spreadInstead));
        return pass;
    }

    /** The §5.1 sort, as one comparator so both passes are provably ordered the same way. */
    public static Comparator<InsertCandidate> comparator(boolean spreadInstead) {
        Comparator<InsertCandidate> byFreeSlots = spreadInstead
                ? Comparator.comparingInt(InsertCandidate::freeSlots).reversed()
                : Comparator.comparingInt(InsertCandidate::freeSlots);
        return Comparator.comparingInt(InsertCandidate::priority)
                .reversed()
                .thenComparing(byFreeSlots)
                .thenComparingLong(InsertCandidate::clusterKey);
    }
}
