package vstorage.automation;

/**
 * The arithmetic behind one automation operation (OVERVIEW §4.7), with no Minecraft in it.
 *
 * <p>Three small decisions, kept here for the same reason the routing planners are kept out of
 * {@code NetworkRouter}: they are the part that can be wrong in a way tests can catch, and a world is not
 * needed to catch it.
 */
public final class NodeMath {
    private NodeMath() {}

    /**
     * The candidate to try on the {@code offset}-th attempt of one operation, starting from {@code cursor}.
     *
     * <p>Walking from the cursor rather than from zero is the whole of round-robin: an operation still tries
     * every candidate before giving up — a node must not stall because the one slot it happened to land on was
     * empty — but it starts somewhere new each time, so a filter listing four items moves all four instead of
     * draining the first.
     */
    public static int candidate(int cursor, int size, int offset) {
        if (size <= 0) {
            return -1;
        }
        return Math.floorMod(cursor + offset, size);
    }

    /**
     * Where the cursor should sit after an operation worked on candidate {@code used}.
     *
     * <p>With round-robin off the cursor stays put, which is what makes "always drain the first match" the
     * behaviour a single-item line wants: it does not become "first match, then second match" merely because
     * the first one ran dry for one operation.
     */
    public static int advance(int used, int size, boolean roundRobin) {
        if (size <= 0) {
            return 0;
        }
        return roundRobin ? Math.floorMod(used + 1, size) : 0;
    }

    /**
     * Whether a rate-limited thing may act again.
     *
     * <p><b>This exists because the obvious spelling is broken.</b> {@code gameTime - lastRun >= interval}
     * with {@code lastRun} initialised to {@link Long#MIN_VALUE} — the natural sentinel for "never ran" —
     * overflows: a game time of a few thousand minus {@code Long.MIN_VALUE} wraps to a large <em>negative</em>
     * number, so the interval never looks elapsed and the node never runs once, ever. That was the whole of
     * "the nodes do not move anything" in the third test round, in one subtraction.
     *
     * <p>A game time that has moved backwards — a world restored from a backup, a {@code /time set} — is also
     * treated as elapsed rather than as a wait of two hundred million years.
     */
    public static boolean intervalElapsed(long last, long now, int interval) {
        return last == Long.MIN_VALUE || now < last || now - last >= interval;
    }

    /**
     * How many more of an item a Stock Node should push to reach its target.
     *
     * <p>Never negative: a container holding more than the target is not drained back. A Stock Node is a floor,
     * not a level — it is there so a machine never runs dry, and taking items back out again would fight
     * whatever put them there.
     */
    public static int shortfall(long held, int target, int perOperation) {
        if (held >= target) {
            return 0;
        }
        return (int) Math.min(perOperation, target - held);
    }
}
