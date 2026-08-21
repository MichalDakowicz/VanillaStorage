package vstorage.station;

/**
 * Which workstation a Tool Link adopts, and which Tool Link owns a workstation (OVERVIEW §4.10).
 *
 * <p>§4.10's rule is two sentences and both of them are decisions a player will test: <b>exactly one</b> station
 * per Tool Link, and <b>exactly one</b> Tool Link per station. Neither is stored anywhere — a Tool Link has no
 * block entity and remembers nothing — so both are re-derived, which means they have to be derived the same way
 * every time or a furnace would change hands as the chunk reloaded.
 *
 * <p>Game-free so the tie-breaks are pinned by tests rather than by building six furnaces in a world. The
 * caller does the looking; this decides.
 */
public final class StationRules {
    private StationRules() {}

    /** No face qualified. */
    public static final int NO_FACE = -1;

    /**
     * The face whose neighbour a Tool Link adopts, given which of its six neighbours qualify.
     *
     * <p><b>The first qualifying face wins, in the caller's fixed order.</b> Not "the nearest" — they are all
     * one block away — and not "whichever was placed first", which nothing records. A fixed order is the only
     * rule that gives the same answer after a reload, and the order being arbitrary is fine: what matters is
     * that a Tool Link wedged between a furnace and an anvil keeps opening the same one of the two.
     *
     * @param qualifies one entry per face, in the caller's own iteration order
     * @return the index into {@code qualifies}, or {@link #NO_FACE} when nothing beside it can be linked
     */
    public static int adoptedFace(boolean[] qualifies) {
        for (int face = 0; face < qualifies.length; face++) {
            if (qualifies[face]) {
                return face;
            }
        }
        return NO_FACE;
    }

    /**
     * Whether {@code link} is the Tool Link that owns a station also touched by {@code competitors}.
     *
     * <p><b>The lowest packed position wins.</b> Arbitrary, deterministic, and independent of who was placed
     * first — which is the point, because placement order is not recorded and a network that reshuffled its
     * stations on reload would be a network you could not build a base around. The loser is not broken: it has
     * no station and says so, which is a state a player can see and fix by moving one block.
     *
     * @param link        the Tool Link asking, as a packed position
     * @param competitors every Tool Link adjacent to the same station, {@code link} included or not
     */
    public static boolean claims(long link, long[] competitors) {
        for (long competitor : competitors) {
            if (competitor < link) {
                return false;
            }
        }
        return true;
    }
}
