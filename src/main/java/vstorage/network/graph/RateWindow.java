package vstorage.network.graph;

/**
 * A count of events over the last minute (OVERVIEW §6, tab 6).
 *
 * <p>The Diagnostics tab promises "structural rebuilds per minute", and a cumulative counter cannot answer
 * that: a world that has been running for a week would report the week. So this keeps a sliding window of
 * buckets and reports what actually happened recently, which is the number a player tuning a laggy base needs.
 *
 * <p>Buckets are advanced lazily, on record and on read, because a rate counter that needed its own per-tick
 * call would be exactly the kind of recurring cost §10 is written against. A window that nothing has touched
 * for an hour costs one loop bounded by the bucket count the next time somebody looks at it.
 */
public final class RateWindow {
    /** One minute, split finely enough that the figure moves while you watch it. */
    private static final int BUCKETS = 12;

    private static final int TICKS_PER_BUCKET = 100;

    private final int[] counts = new int[BUCKETS];

    /** The bucket index the newest sample landed in, or {@link Long#MIN_VALUE} before anything was recorded. */
    private long newestBucket = Long.MIN_VALUE;

    public void record(long gameTime) {
        this.record(gameTime, 1);
    }

    public void record(long gameTime, int amount) {
        long bucket = gameTime / TICKS_PER_BUCKET;
        this.advanceTo(bucket);
        this.counts[(int) Math.floorMod(bucket, BUCKETS)] += amount;
    }

    /** Events in the last minute. A float because a rate of "one every ten seconds" is worth saying. */
    public float perMinute(long gameTime) {
        this.advanceTo(gameTime / TICKS_PER_BUCKET);
        int total = 0;
        for (int count : this.counts) {
            total += count;
        }
        return total;
    }

    /**
     * Zeroes every bucket that has expired since the last touch.
     *
     * <p>Bounded by the bucket count however long the gap was — a window read after an hour of silence clears
     * twelve slots, not thirty-six thousand.
     */
    private void advanceTo(long bucket) {
        if (this.newestBucket == Long.MIN_VALUE) {
            this.newestBucket = bucket;
            return;
        }
        if (bucket == this.newestBucket) {
            return;
        }
        if (bucket < this.newestBucket) {
            // Game time running backwards is a discontinuity, and the whole window is measured against the
            // clock that just stopped existing — so it is thrown away rather than kept.
            //
            // **This used to return here without clearing anything**, which was worse than it looks: the
            // window then had a high-water mark it could not reach, so nothing expired and nothing advanced
            // until game time climbed back past it. "Rebuilds per minute" would accumulate with no expiry —
            // for hours, if the jump was a big one — and the tab that exists to be trustworthy about cost
            // would be reporting a number that only ever went up.
            //
            // <b>The old comment blamed {@code /time set}, and that is not what does it:</b> in 26.2 that
            // command moves a {@code WorldClock} through {@code ServerClockManager} and never touches
            // {@code getGameTime()}, which is monotonic for a running level. Nor does a reload, since this is
            // not persisted. So this branch is defensive rather than a case anyone has hit — kept because a
            // rate counter that goes wrong quietly is exactly the kind of diagnostic that starts lying.
            java.util.Arrays.fill(this.counts, 0);
            this.newestBucket = bucket;
            return;
        }

        long steps = Math.min(bucket - this.newestBucket, BUCKETS);
        for (long i = 1; i <= steps; i++) {
            this.counts[(int) Math.floorMod(this.newestBucket + i, BUCKETS)] = 0;
        }
        this.newestBucket = bucket;
    }
}
