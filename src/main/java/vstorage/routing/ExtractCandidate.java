package vstorage.routing;

/**
 * One cluster, as the extract algorithm sees it (OVERVIEW §5.2).
 *
 * @param clusterKey    the packed position of the cluster's Storage Link — stable, and the final tiebreak
 * @param priority      the cluster's extract priority (§5.4), independent of its insert priority
 * @param available     how much of the item this cluster can currently give up
 * @param partialAmount how much of {@code available} sits in stacks that are not full. Non-zero is what
 *                      {@link ExtractStrategy#CONSOLIDATE} prefers, and it is why the default strategy slowly
 *                      tidies a network instead of scattering half-stacks through it
 * @param distance      trim distance from the access block being used, for {@link ExtractStrategy#NEAREST}
 */
public record ExtractCandidate(
        long clusterKey, int priority, int available, int partialAmount, int distance) {
    public ExtractCandidate {
        if (available < 0 || partialAmount < 0 || distance < 0) {
            throw new IllegalArgumentException("Extract candidate figures are counts and cannot be negative");
        }
    }

    public boolean hasPartialStacks() {
        return this.partialAmount > 0;
    }
}
