package vstorage.settings;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class QuickDepositLatchTest {
    @Test void jumpHeldWhenOpeningCannotDumpUntilReleasedAndPressedAgain() {
        var latch = new QuickDepositLatch(true);
        assertFalse(latch.press());
        assertFalse(latch.press());
        latch.release();
        assertTrue(latch.press());
        assertFalse(latch.press());
    }

    @Test void freshPressWorksOnceAndSearchPressCannotBecomeDumpOnRepeat() {
        var latch = new QuickDepositLatch(false);
        assertTrue(latch.press());
        assertFalse(latch.press());
        latch.release();
        assertTrue(latch.press());
    }
}
