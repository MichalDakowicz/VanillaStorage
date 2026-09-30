package vstorage.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class BackpackStationTabsTest {
    @Test
    void everyStationRemainsReachableAcrossPagesAndPagingWraps() {
        for (int count = 0; count <= 100; count++) {
            var seen = new HashSet<Integer>();
            int offset = 0;
            int pages = 0;
            do {
                assertEquals(-1, BackpackStationTabs.stationIndex(0, count, offset), "crafting is never a station");
                for (int tile = 1; tile < BackpackStationTabs.TILES; tile++) {
                    int station = BackpackStationTabs.stationIndex(tile, count, offset);
                    if (station >= 0) {
                        assertTrue(station < count);
                        assertTrue(seen.add(station), "station repeated across pages");
                    }
                }
                offset = BackpackStationTabs.nextPage(count, offset);
                assertTrue(++pages <= 26, "paging failed to wrap");
            } while (offset != 0);
            assertEquals(count, seen.size(), "a station cannot be reached");
        }
    }

    @Test
    void shortenedListsAndScrollKeepOffsetsOnValidPages() {
        assertEquals(0, BackpackStationTabs.pageStart(5, 99));
        assertFalse(BackpackStationTabs.more(5));
        assertTrue(BackpackStationTabs.more(6));
        assertEquals(4, BackpackStationTabs.pageStart(6, 99));
        assertEquals(4, BackpackStationTabs.scrollPage(9, 0, -1));
        assertEquals(8, BackpackStationTabs.scrollPage(9, 4, -1));
        assertEquals(8, BackpackStationTabs.scrollPage(9, 8, -1));
        assertEquals(4, BackpackStationTabs.scrollPage(9, 8, 1));
        assertEquals(0, BackpackStationTabs.scrollPage(9, 0, 1));
    }

    @Test
    void bothVerticalColumnsFitInsideEveryFittedTerminalWithoutCoveringCraftingSlots() {
        var columns = new HashSet<Integer>();
        var rows = new HashSet<Integer>();
        for (int right = 0; right <= 700; right += 13) {
            var layout = BackpackTerminalLayout.fit(right, 400, 100, 176, 16, 12);
            if (!layout.fits()) continue;
            int bodyRight = layout.x() + BackpackTerminalLayout.LEFT_RAIL + TerminalGeometry.panelWidth(layout.columns());
            for (int tile = 0; tile < BackpackStationTabs.TILES; tile++) {
                int x = bodyRight + TerminalGeometry.GAP + BackpackStationTabs.x(tile);
                int y = layout.y() + TerminalGeometry.craftingTop(layout.rows()) + BackpackStationTabs.y(tile);
                assertTrue(x >= bodyRight + TerminalGeometry.GAP);
                assertTrue(x + TerminalGeometry.TILE <= right);
                assertTrue(y + TerminalGeometry.TILE < layout.y() + layout.height());
                columns.add(BackpackStationTabs.x(tile));
                rows.add(BackpackStationTabs.y(tile));
            }
        }
        assertEquals(2, columns.size());
        assertEquals(3, rows.size());
    }
}
