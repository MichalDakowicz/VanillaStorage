package vstorage.settings;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HubClusterLayoutTest {
    @Test
    void settingsNeverCoverSearchOrOtherControls() {
        for (var control : HubClusterLayout.Control.values()) {
            var bounds = HubClusterLayout.bounds(control, 304);
            assertTrue(bounds.y() + bounds.height() <= HubClusterLayout.SEARCH_Y);
            assertTrue(bounds.x() >= 0 && bounds.x() + bounds.width() <= 304);
            for (var other : HubClusterLayout.Control.values()) {
                if (other == control) continue;
                var second = HubClusterLayout.bounds(other, 304);
                assertFalse(bounds.x() < second.x() + second.width() && second.x() < bounds.x() + bounds.width()
                        && bounds.y() < second.y() + second.height() && second.y() < bounds.y() + bounds.height());
            }
        }
    }

    @Test
    void inputRowCannotToggleSettings() {
        for (int x = 0; x < 304; x++) assertNull(HubClusterLayout.at(x, HubClusterLayout.SEARCH_Y + 2, 304));
        for (var control : HubClusterLayout.Control.values()) {
            var bounds = HubClusterLayout.bounds(control, 304);
            assertEquals(control, HubClusterLayout.at(bounds.x() + 2, bounds.y() + 2, 304));
        }
    }
}
