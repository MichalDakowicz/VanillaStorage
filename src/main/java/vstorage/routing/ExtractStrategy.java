package vstorage.routing;

/**
 * How extraction breaks a priority tie (OVERVIEW §5.2).
 *
 * <p>Priority always wins first; this only decides the order among clusters that are equally preferred. The
 * default is deliberately the one that tidies rather than the one that is fastest: a network that keeps
 * finishing off partial stacks slowly consolidates itself, which is work a player would otherwise do by hand.
 */
public enum ExtractStrategy {
    /** Partial stacks first, so storage self-tidies. The default. */
    CONSOLIDATE,

    /** Fullest cluster first — fewer containers touched per withdrawal. */
    DRAIN_FULL,

    /** Shortest trim distance from the access block in use. */
    NEAREST
}
