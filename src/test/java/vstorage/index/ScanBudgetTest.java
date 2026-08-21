package vstorage.index;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The scan budget of OVERVIEW §10, asserted structurally.
 *
 * <p>The timing half of §10's target — under 0.5 ms per tick — is measured in a real world, because a diff
 * scan's cost is the cost of reading other mods' containers and no Minecraft-free test can stand in for that.
 * {@code /vstorage index} reports the measured figure, and the Diagnostics tab will show the same number.
 *
 * <p>What <em>is</em> asserted here is the property that makes the timing hold at all: the per-tick work is
 * bounded by configuration and does not grow with the size of the network. A bound that is structural rather
 * than measured cannot be invalidated by a faster CI runner.
 */
class ScanBudgetTest {
    private static final int DEFAULT_SCAN_INTERVAL = 20;
    private static final int DEFAULT_MAX_SCANS_PER_TICK = 8;
    private static final int DEFAULT_MAX_SCAN_INTERVAL = 200;

    @Test
    @DisplayName("a small network is fully covered once per scan interval")
    void smallNetworkCoveredEveryInterval() {
        int clusters = 40;
        int perTick = ScanBudget.scansThisTick(clusters, DEFAULT_SCAN_INTERVAL, DEFAULT_MAX_SCANS_PER_TICK);

        assertEquals(2, perTick);
        assertEquals(
                DEFAULT_SCAN_INTERVAL,
                ScanBudget.worstCaseInterval(clusters, DEFAULT_SCAN_INTERVAL, DEFAULT_MAX_SCANS_PER_TICK));
    }

    @Test
    @DisplayName("per-tick cost is capped by config, not by how much storage was built")
    void costDoesNotGrowWithTheNetwork() {
        int capped = ScanBudget.scansThisTick(512, DEFAULT_SCAN_INTERVAL, DEFAULT_MAX_SCANS_PER_TICK);
        int cappedHarder = ScanBudget.scansThisTick(50_000, DEFAULT_SCAN_INTERVAL, DEFAULT_MAX_SCANS_PER_TICK);

        assertEquals(DEFAULT_MAX_SCANS_PER_TICK, capped);
        assertEquals(capped, cappedHarder, "a network 100x larger must not cost 100x more per tick");
    }

    @Test
    @DisplayName("a very large network trades freshness for cost, and says so in the round-trip")
    void largeNetworkTakesLongerToComeRound() {
        int roundTrip = ScanBudget.worstCaseInterval(512, DEFAULT_SCAN_INTERVAL, DEFAULT_MAX_SCANS_PER_TICK);

        assertEquals(64, roundTrip);
        assertTrue(roundTrip > DEFAULT_SCAN_INTERVAL, "the budget, not the interval, is what binds here");
    }

    @Test
    @DisplayName("an empty level costs nothing at all")
    void emptyLevelIsFree() {
        assertEquals(0, ScanBudget.scansThisTick(0, DEFAULT_SCAN_INTERVAL, DEFAULT_MAX_SCANS_PER_TICK));
        assertEquals(0, ScanBudget.worstCaseInterval(0, DEFAULT_SCAN_INTERVAL, DEFAULT_MAX_SCANS_PER_TICK));
    }

    @Test
    @DisplayName("back-off doubles up to the configured ceiling and then stops")
    void backOffDoublesToTheCeiling() {
        int multiplier = 0;
        for (int i = 0; i < 20; i++) {
            multiplier = ScanBudget.nextBackOffMultiplier(
                    multiplier, DEFAULT_SCAN_INTERVAL, DEFAULT_MAX_SCAN_INTERVAL);
        }

        // 200 / 20 = 10 intervals, and doubling from 1 lands on 8 before the ceiling clamps it.
        assertEquals(10, multiplier);
    }

    @Test
    @DisplayName("a ceiling set below the interval never produces a multiplier under one")
    void misconfiguredCeilingStillScans() {
        assertEquals(1, ScanBudget.nextBackOffMultiplier(0, 20, 5));
        assertEquals(1, ScanBudget.nextBackOffMultiplier(8, 20, 5));
    }
}
