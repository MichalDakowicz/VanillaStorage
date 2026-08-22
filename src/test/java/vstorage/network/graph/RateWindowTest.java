package vstorage.network.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Unit coverage for {@link RateWindow}, the sliding-minute counter behind the Diagnostics tab's "structural
 * rebuilds per minute" (OVERVIEW §6, tab 6).
 *
 * <p>It had none, which is how the rewind bug below survived: the class is Minecraft-free arithmetic and the
 * house rule is that a bug in one of those leaves a test behind. The interesting properties are all about
 * <em>time</em>, and none of them need a world to state — a window that never expires, a window that expires
 * too eagerly, and a window that freezes are three different wrong answers and the arithmetic can be asked
 * about all three in a millisecond.
 */
class RateWindowTest {
    /** One bucket, in ticks. Mirrors the class's own constant; a change to it should fail here loudly. */
    private static final int BUCKET = 100;

    /** The whole window, in ticks: twelve buckets of a hundred, i.e. a minute. */
    private static final int WINDOW = 12 * BUCKET;

    @Test
    void anUntouchedWindowIsZero() {
        RateWindow window = new RateWindow();
        assertEquals(0.0F, window.perMinute(0L));
        assertEquals(0.0F, window.perMinute(1_000_000L));
    }

    @Test
    void recentEventsCount() {
        RateWindow window = new RateWindow();
        window.record(1_000L);
        window.record(1_000L);
        window.record(1_050L, 3);
        assertEquals(5.0F, window.perMinute(1_050L));
    }

    @Test
    void eventsExpireOnceTheWindowHasPassed() {
        RateWindow window = new RateWindow();
        window.record(1_000L, 7);

        assertEquals(7.0F, window.perMinute(1_000L + WINDOW - BUCKET), "still inside the minute");
        assertEquals(0.0F, window.perMinute(1_000L + WINDOW), "a full window later, nothing is left");
    }

    @Test
    void aLongSilenceClearsTheWholeWindowRatherThanWrapping() {
        RateWindow window = new RateWindow();
        window.record(1_000L, 4);
        // An hour of nothing. Twelve buckets get cleared, not thirty-six thousand, and the answer is zero
        // rather than the four coming back round because the modulo landed on its own bucket again.
        assertEquals(0.0F, window.perMinute(1_000L + 72_000L));
    }

    @Test
    void readingDoesNotNeedRecordingToAdvanceTheWindow() {
        RateWindow window = new RateWindow();
        window.record(1_000L, 2);
        assertEquals(0.0F, window.perMinute(1_000L + WINDOW), "expiry happens on read, not only on record");
        assertEquals(0.0F, window.perMinute(1_000L + WINDOW), "and reading twice does not resurrect it");
    }

    /**
     * The regression this class was missing.
     *
     * <p>{@code advanceTo} refused to rewind — right — but did not clear, so the window kept a high-water mark
     * it could not reach: nothing expired and nothing advanced until game time climbed back past it. Recording
     * after a backwards jump therefore piled up with no expiry at all, and the tab that exists to be
     * trustworthy about cost reported a number that only ever went up.
     */
    @Test
    void aBackwardsJumpStartsTheWindowAgainInsteadOfFreezingIt() {
        RateWindow window = new RateWindow();
        window.record(100_000L, 9);
        assertEquals(9.0F, window.perMinute(100_000L));

        window.record(50L, 1);
        assertEquals(1.0F, window.perMinute(50L), "the old clock's events are gone, the new one's is counted");

        // And the window works normally from there: a minute after the jump, the post-jump event has expired.
        assertEquals(0.0F, window.perMinute(50L + WINDOW), "expiry resumes against the new clock");
    }

    @Test
    void aBackwardsJumpSeenOnlyByAReadAlsoClears() {
        RateWindow window = new RateWindow();
        window.record(100_000L, 5);
        assertEquals(0.0F, window.perMinute(50L), "a read is enough to notice the discontinuity");
    }

    @Test
    void countsAccumulateAcrossBucketsInsideOneWindow() {
        RateWindow window = new RateWindow();
        int total = 0;
        for (int i = 0; i < 12; i++) {
            window.record(1_000L + (long) i * BUCKET, i + 1);
            total += i + 1;
        }
        // Every sample is inside the minute ending at the last one, so all twelve buckets are live.
        assertEquals((float) total, window.perMinute(1_000L + 11L * BUCKET));
    }

    @Test
    void theOldestBucketDropsOffOneAtATime() {
        RateWindow window = new RateWindow();
        window.record(0L, 1);
        window.record(BUCKET, 10);
        window.record(2L * BUCKET, 100);

        assertEquals(111.0F, window.perMinute(2L * BUCKET));
        assertEquals(110.0F, window.perMinute(WINDOW), "the bucket at tick 0 has aged out, the other two have not");
        assertEquals(100.0F, window.perMinute(WINDOW + BUCKET));
        assertEquals(0.0F, window.perMinute(WINDOW + 2L * BUCKET));
    }

    @Test
    void negativeGameTimeIsHandledLikeAnyOtherClock() {
        // floorMod rather than %, which is the reason this works at all: -1 % 12 is -1 and would index out of
        // the array. Not a case a running level produces, but the arithmetic should not be the thing that says
        // so — and a test that pins it means the operator cannot quietly become % again.
        RateWindow window = new RateWindow();
        window.record(-5_000L, 3);
        assertEquals(3.0F, window.perMinute(-5_000L));
        assertEquals(0.0F, window.perMinute(-5_000L + WINDOW));
    }

    @Test
    void perMinuteNeverGoesNegativeOrNonFinite() {
        RateWindow window = new RateWindow();
        for (int i = 0; i < 200; i++) {
            window.record((long) i * 37L, i % 5);
        }
        float rate = window.perMinute(200L * 37L);
        assertTrue(rate >= 0.0F && Float.isFinite(rate), "rate was " + rate);
    }
}
