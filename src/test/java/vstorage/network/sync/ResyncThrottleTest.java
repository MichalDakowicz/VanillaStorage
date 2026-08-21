package vstorage.network.sync;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** §10 — the resync throttle, and the overflow that made it refuse everything for ever. */
class ResyncThrottleTest {
    @Test
    void firstAskIsAlwaysAllowed() {
        // The regression this class exists for: the old arithmetic subtracted Long.MIN_VALUE and refused here,
        // which stranded a terminal that had lost its snapshot with no way back.
        assertTrue(new ResyncThrottle(20).allow(0L));
        assertTrue(new ResyncThrottle(20).allow(1_000L));
        assertTrue(new ResyncThrottle(20).allow(Long.MAX_VALUE / 2));
    }

    @Test
    void asksInsideTheCooldownAreRefused() {
        ResyncThrottle throttle = new ResyncThrottle(20);
        assertTrue(throttle.allow(100L));
        assertFalse(throttle.allow(101L));
        assertFalse(throttle.allow(119L));
        assertTrue(throttle.allow(120L));
    }

    @Test
    void aRefusalDoesNotExtendTheCooldown() {
        // A refused ask must not count as an ask, or a client asking every tick would never be answered.
        ResyncThrottle throttle = new ResyncThrottle(20);
        assertTrue(throttle.allow(0L));
        for (long tick = 1; tick < 20; tick++) {
            assertFalse(throttle.allow(tick));
        }
        assertTrue(throttle.allow(20L));
    }

    @Test
    void timeGoingBackwardsIsAnAsk() {
        // A world reload can hand us a smaller game time than the one we recorded. Answering is the safe
        // reading: the alternative is a terminal refused for as many ticks as the clock jumped back.
        ResyncThrottle throttle = new ResyncThrottle(20);
        assertTrue(throttle.allow(1_000L));
        assertTrue(throttle.allow(5L));
    }
}
