package vstorage.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class BackpackRecipeChoicesTest {
    @Test
    void everyMatchingOutputIsReachableAndPartialRowsNeverSelectAnotherRecipe() {
        for (int count = 1; count <= 100; count++) {
            var seen = new HashSet<Integer>();
            for (int offset = -1; offset <= count; offset++) {
                var popup = BackpackRecipeChoices.fit(200, 140, count, offset);
                assertNotNull(popup);
                for (int row = 0; row < popup.rows(); row++) {
                    for (int column = 0; column < popup.columns(); column++) {
                        int x = popup.x() + TerminalGeometry.WELL_PAD + column * TerminalGeometry.CELL;
                        int y = popup.y() + TerminalGeometry.WELL_PAD + row * TerminalGeometry.CELL;
                        int expected = popup.first() + row * popup.columns() + column;
                        if (expected >= count) {
                            assertEquals(-1, popup.at(x, y), "blank trailing cell selected a recipe");
                        } else {
                            assertEquals(expected, popup.at(x, y));
                            assertEquals(expected, popup.at(x + 17.99, y + 17.99));
                            seen.add(expected);
                        }
                    }
                }
            }
            assertEquals(count, seen.size(), "scrolling omitted matching outputs");
        }
    }

    @Test
    void popupFitsAboveShortestCraftingWellAndRejectsItsBordersAndOutsideClicks() {
        int craftingTop = TerminalGeometry.craftingTop(TerminalLayout.MIN_ROWS);
        for (int count : new int[] {1, 2, 3, 4, 12, 13, 100}) {
            var popup = BackpackRecipeChoices.fit(200, craftingTop, count, Integer.MAX_VALUE);
            assertNotNull(popup);
            assertTrue(popup.y() >= TerminalGeometry.GRID_TOP);
            assertTrue(popup.y() + popup.height() < craftingTop);
            assertEquals(200, popup.x() + popup.width());
            assertTrue(popup.contains(popup.x(), popup.y()));
            assertEquals(-1, popup.at(popup.x(), popup.y()));
            assertEquals(-1, popup.at(popup.x() + popup.width() - 0.01, popup.y() + 3));
            assertEquals(-1, popup.at(popup.x() + 3, popup.y() + popup.height() - 0.01));
            assertFalse(popup.contains(200, popup.y()));
            assertFalse(popup.contains(popup.x(), popup.y() + popup.height()));
            assertEquals(-1, popup.at(popup.x() - 0.01, popup.y() + 3));
        }
        assertNull(BackpackRecipeChoices.fit(200, craftingTop, 0, 99));
        var shortened = BackpackRecipeChoices.fit(200, craftingTop, 2, 99);
        assertNotNull(shortened);
        assertEquals(0, shortened.first());
    }
}
