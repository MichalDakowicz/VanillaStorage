package vstorage.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The four redstone modes of OVERVIEW §4.7. */
class RedstoneModeTest {
    @Test
    @DisplayName("ALWAYS ignores the signal entirely")
    void alwaysRuns() {
        assertTrue(RedstoneMode.ALWAYS.allows(false, false));
        assertTrue(RedstoneMode.ALWAYS.allows(true, false));
    }

    @Test
    @DisplayName("HIGH and LOW are exact opposites, so a lever can pause a line either way round")
    void highAndLowAreOpposites() {
        for (boolean powered : new boolean[] {false, true}) {
            assertEquals(
                    powered,
                    RedstoneMode.HIGH.allows(powered, false),
                    "HIGH runs exactly while powered");
            assertEquals(
                    !powered,
                    RedstoneMode.LOW.allows(powered, false),
                    "LOW runs exactly while unpowered");
        }
    }

    @Test
    @DisplayName("PULSE reads the recorded edge, not the current level")
    void pulseReadsTheEdge() {
        assertFalse(RedstoneMode.PULSE.allows(true, false), "a signal that is merely up is not an edge");
        assertTrue(RedstoneMode.PULSE.allows(false, true), "an edge counts even after the signal dropped");
    }

    @Test
    @DisplayName("only PULSE spends a pulse, so nothing else can accidentally swallow one")
    void onlyPulseConsumes() {
        assertTrue(RedstoneMode.PULSE.consumesPulse());
        assertFalse(RedstoneMode.ALWAYS.consumesPulse());
        assertFalse(RedstoneMode.HIGH.consumesPulse());
        assertFalse(RedstoneMode.LOW.consumesPulse());
    }

    @Test
    @DisplayName("cycling the button reaches every mode and comes back")
    void cycleVisitsEveryMode() {
        RedstoneMode mode = RedstoneMode.ALWAYS;
        for (int step = 0; step < RedstoneMode.values().length; step++) {
            mode = mode.next();
        }
        assertEquals(RedstoneMode.ALWAYS, mode);
    }

    @Test
    @DisplayName("an unknown saved name loads as ALWAYS rather than failing a world")
    void unknownNameFallsBack() {
        assertEquals(RedstoneMode.PULSE, RedstoneMode.byName("pulse"));
        assertEquals(RedstoneMode.ALWAYS, RedstoneMode.byName("comparator"));
    }
}
