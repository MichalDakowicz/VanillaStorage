package vstorage.salvage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The config-facing half of {@link Rounding}.
 *
 * <p>{@link SalvageMathTest} covers the arithmetic exhaustively; what is pinned here is the pair of questions
 * the config asks, because getting one of them wrong crashed a server rather than misrounding an ingot.
 * NeoForge's {@code ModConfigSpec.correct()} calls a value spec's validator with {@code null} for every key the
 * file on disk is missing, so a validator that cannot take a null is a crash on the first world that upgrades.
 */
class RoundingTest {
    @Test
    @DisplayName("A missing config value is not a name, and asking does not throw")
    void nullIsNotAName() {
        assertFalse(Rounding.isName(null), "null has to answer false rather than throw: it is how NeoForge asks"
                + " whether a key absent from the file needs the default writing in");
        assertFalse(Rounding.isName(""));
        assertFalse(Rounding.isName("nearest"));
    }

    @Test
    @DisplayName("Every mode's serialized name is accepted, so the config cannot reject its own default")
    void everyModeIsAName() {
        for (Rounding rounding : Rounding.values()) {
            assertTrue(Rounding.isName(rounding.getSerializedName()), rounding + " must be settable in the config");
        }
    }

    @Test
    @DisplayName("A read of a mangled value carries on with floor rather than failing")
    void byNameFallsBack() {
        assertEquals(Rounding.FLOOR, Rounding.byName("nonsense"));
        assertEquals(Rounding.CEIL, Rounding.byName("ceil"));
    }
}
