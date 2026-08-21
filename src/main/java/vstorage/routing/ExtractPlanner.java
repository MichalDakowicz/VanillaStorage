package vstorage.routing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The extract algorithm (OVERVIEW §5.2), as pure arithmetic over {@link ExtractCandidate}s.
 *
 * <pre>
 * sort by:
 *    extractPriority DESC
 *    then extractStrategy:
 *         CONSOLIDATE (default) — partial stacks first, so storage self-tidies
 *         DRAIN_FULL            — fullest cluster first
 *         NEAREST               — shortest trim distance from the terminal in use
 *    then stable cluster key
 * </pre>
 *
 * <p>Insert and extract priorities are independent fields (§5.2), so nothing here consults the insert side:
 * drawers can be first to fill <em>and</em> first to empty, or split, and both are ordinary configurations
 * rather than special cases.
 *
 * <p><b>Reserves are not applied here.</b> A reserve is a network-wide floor on an <em>item</em> (§5.3), not a
 * property of a cluster, so it caps the requested amount before a plan is ever made. Doing it that way is what
 * makes "automation silently routes around a reserve" and "a player may break one with a confirmation" the same
 * arithmetic with a different caller, instead of two rules that could drift apart.
 */
public final class ExtractPlanner {
    private ExtractPlanner() {}

    /**
     * Plans where {@code amount} of one item should come from.
     *
     * @param candidates clusters already filtered for mode, filter and online state, each carrying what it can
     *                   currently give up
     * @param amount     how much to take, positive
     * @param strategy   the tiebreak within a priority group
     * @return the steps to attempt, in order; shorter than the request when the network does not hold that much
     */
    public static List<RoutingStep> plan(
            List<ExtractCandidate> candidates, int amount, ExtractStrategy strategy) {
        if (amount <= 0 || candidates.isEmpty()) {
            return List.of();
        }

        List<ExtractCandidate> sorted = new ArrayList<>(candidates.size());
        for (ExtractCandidate candidate : candidates) {
            if (candidate.available() > 0) {
                sorted.add(candidate);
            }
        }
        sorted.sort(comparator(strategy));

        List<RoutingStep> plan = new ArrayList<>(Math.min(4, sorted.size()));
        int remaining = amount;
        for (ExtractCandidate candidate : sorted) {
            if (remaining <= 0) {
                break;
            }
            int taken = Math.min(remaining, candidate.available());
            plan.add(new RoutingStep(candidate.clusterKey(), taken, RoutingStep.Reason.EXTRACT));
            remaining -= taken;
        }
        return plan;
    }

    /** The §5.2 sort. Public so the Flow tab (§6, tab 3) can show the same ordering it explains. */
    public static Comparator<ExtractCandidate> comparator(ExtractStrategy strategy) {
        Comparator<ExtractCandidate> tiebreak = switch (strategy) {
            // Clusters holding partial stacks first, and among those the emptiest, so a withdrawal finishes
            // off scattered remnants rather than opening a fresh full stack somewhere else.
            case CONSOLIDATE -> Comparator
                    .comparing((ExtractCandidate candidate) -> !candidate.hasPartialStacks())
                    .thenComparingInt(ExtractCandidate::available);
            case DRAIN_FULL -> Comparator.comparingInt(ExtractCandidate::available).reversed();
            case NEAREST -> Comparator.comparingInt(ExtractCandidate::distance);
        };
        return Comparator.comparingInt(ExtractCandidate::priority)
                .reversed()
                .thenComparing(tiebreak)
                .thenComparingLong(ExtractCandidate::clusterKey);
    }
}
