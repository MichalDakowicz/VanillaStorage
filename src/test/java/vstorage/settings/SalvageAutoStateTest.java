package vstorage.settings;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SalvageAutoStateTest {
    @Test
    void readinessReportsActualGateInsteadOfEnabledSwitchAlone() {
        assertEquals(SalvageAutoState.SERVER_DISABLED, SalvageAutoState.choose(false, true, true, true, true, 8));
        assertEquals(SalvageAutoState.OFF, SalvageAutoState.choose(true, false, true, true, true, 8));
        assertEquals(SalvageAutoState.FILTER_REQUIRED, SalvageAutoState.choose(true, true, false, true, true, 8));
        assertEquals(SalvageAutoState.OFFLINE, SalvageAutoState.choose(true, true, true, false, true, 8));
        assertEquals(SalvageAutoState.REDSTONE, SalvageAutoState.choose(true, true, true, true, false, 8));
        assertEquals(SalvageAutoState.NO_ELIGIBLE, SalvageAutoState.choose(true, true, true, true, true, 0));
        assertEquals(SalvageAutoState.READY, SalvageAutoState.choose(true, true, true, true, true, 8));
    }

    @Test
    void emptyAllowListStaysSafeButExplicitBlockListCanProcessAllEligibleGear() {
        assertFalse(SalvageAutoState.filterReady(false, true));
        assertTrue(SalvageAutoState.filterReady(true, true));
        assertTrue(SalvageAutoState.filterReady(false, false));
        assertTrue(SalvageAutoState.filterReady(true, false));
    }
}
