package vstorage.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Full terminal placement beside another menu (OVERVIEW §9.1).
 *
 * <p>The regressions are a window shrunk to the backpack's height, rails omitted from fitting, and saved
 * dimensions putting crafting slots or the resize grip beyond the screen. These tests assert those bounds
 * across different screens and preferences rather than pinning every decorative pixel.
 */
class BackpackTerminalLayoutTest {
    @Test
    void defaultIsFullHeightEvenBesideASmallBackpack() {
        var layout = BackpackTerminalLayout.fit(340, 480, 144, 176, 0, 0);
        assertTrue(layout.fits());
        assertEquals(9, layout.columns());
        assertEquals(10, layout.rows());
        assertTrue(layout.height() > 176);
        assertEquals(144 + 176 / 2, layout.y() + layout.height() / 2);
    }

    @Test
    void everyFittedSizeKeepsBothRailsAndCraftingWithinScreen() {
        for (int right = 0; right <= 800; right += 7) {
            for (int screenHeight = 0; screenHeight <= 720; screenHeight += 11) {
                for (int preference : new int[] {0, 6, 12, 1000}) {
                    var layout = BackpackTerminalLayout.fit(right, screenHeight, screenHeight / 3, 176,
                            preference, preference);
                    if (!layout.fits()) {
                        continue;
                    }
                    assertTrue(layout.x() >= BackpackTerminalLayout.MARGIN);
                    assertEquals(right, layout.x() + layout.width());
                    assertTrue(layout.y() >= BackpackTerminalLayout.MARGIN);
                    assertTrue(layout.y() + layout.height() <= screenHeight - BackpackTerminalLayout.MARGIN);
                    assertTrue(layout.columns() >= TerminalLayout.MIN_COLUMNS
                            && layout.columns() <= TerminalLayout.MAX_COLUMNS);
                    assertTrue(layout.rows() >= TerminalLayout.MIN_ROWS && layout.rows() <= TerminalLayout.MAX_ROWS);
                    assertTrue(TerminalGeometry.craftingTop(layout.rows()) + 3 * TerminalGeometry.CELL < layout.height());
                }
            }
        }
    }

    @Test
    void minimumMustFitCompleteCardAndBothDetachedRails() {
        int right = TerminalGeometry.panelWidth(TerminalLayout.MIN_COLUMNS)
                + BackpackTerminalLayout.LEFT_RAIL + BackpackTerminalLayout.RIGHT_RAIL + BackpackTerminalLayout.MARGIN;
        int height = BackpackTerminalLayout.MIN_HEIGHT
                + 2 * BackpackTerminalLayout.MARGIN;
        assertTrue(BackpackTerminalLayout.fit(right, height, 0, 176, 0, 0).fits());
        assertFalse(BackpackTerminalLayout.fit(right - 1, height, 0, 176, 0, 0).fits());
        assertFalse(BackpackTerminalLayout.fit(right, height - 1, 0, 176, 0, 0).fits());
    }

    @Test
    void oldStripPreferencesNormalizeToFullTerminalWidth() {
        var layout = BackpackTerminalLayout.fit(340, 480, 144, 176, 6, 0);
        assertTrue(layout.fits());
        assertEquals(TerminalLayout.MIN_COLUMNS, layout.columns());
        assertEquals(BackpackTerminalLayout.DEFAULT_ROWS, layout.rows());
    }

    @Test
    void widerResizeGrowsAwayFromBackpackAndRemainsRightAnchored() {
        var original = BackpackTerminalLayout.fit(500, 600, 144, 176, 9, 10);
        var resized = BackpackTerminalLayout.fit(500, 600, 144, 176, 14, 11);
        assertTrue(resized.x() < original.x());
        assertEquals(original.x() + original.width(), resized.x() + resized.width());
        assertTrue(resized.height() > original.height());
        assertEquals(original.y() + original.height() / 2, resized.y() + resized.height() / 2);
    }

    @Test
    void verticalPlacementClampsNearEitherScreenEdge() {
        var top = BackpackTerminalLayout.fit(340, 480, 0, 176, 0, 0);
        var bottom = BackpackTerminalLayout.fit(340, 480, 460, 176, 0, 0);
        assertEquals(BackpackTerminalLayout.MARGIN, top.y());
        assertEquals(480 - BackpackTerminalLayout.MARGIN, bottom.y() + bottom.height());
    }
}
