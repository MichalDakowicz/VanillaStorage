package vstorage.settings;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HeldGridTest {
    private record Row(String item, int count) {}

    private static HeldGrid<Row, String> grid() {
        return new HeldGrid<>(Row::item, row -> new Row(row.item(), 0));
    }

    @Test
    void repeatedWithdrawalsKeepTargetInSameCellAndCountsLive() {
        var grid = grid();
        var original = List.of(new Row("iron", 100), new Row("gold", 90));
        grid.update(original, original, false);
        var changed = List.of(new Row("gold", 90), new Row("iron", 36));
        assertEquals(List.of(new Row("iron", 36), new Row("gold", 90)), grid.update(changed, changed, true));
        var depleted = List.of(new Row("gold", 90));
        assertEquals(List.of(new Row("iron", 0), new Row("gold", 90)), grid.update(depleted, depleted, true));
        assertEquals(depleted, grid.update(depleted, depleted, false));
    }

    @Test
    void newCraftedPinsWaitForReleaseAndReappearingItemRestoresSameCell() {
        var grid = grid();
        var original = List.of(new Row("iron", 1), new Row("gold", 2));
        grid.update(original, original, false);
        var fresh = List.of(new Row("crafted", 64), new Row("gold", 2));
        grid.update(fresh, fresh, true);
        var restored = List.of(new Row("crafted", 64), new Row("gold", 2), new Row("iron", 8));
        assertEquals(List.of(new Row("iron", 8), new Row("gold", 2)), grid.update(restored, restored, true));
        assertEquals(restored, grid.update(restored, restored, false));
    }

    @Test
    void crossingCountFilterKeepsTrueCountDuringHold() {
        var grid = grid();
        var original = List.of(new Row("iron", 100));
        grid.update(original, original, false);
        var current = List.of(new Row("iron", 36));
        assertEquals(current, grid.update(List.of(), current, true));
        assertTrue(grid.update(List.of(), current, false).isEmpty());
    }

    @Test
    void explicitViewChangeResetsHoldAndInitialSnapshotCanArriveWithShiftDown() {
        var grid = grid();
        assertTrue(grid.update(List.of(), List.of(), true).isEmpty());
        var original = List.of(new Row("iron", 4), new Row("gold", 2));
        assertEquals(original, grid.update(original, original, true));
        grid.reset();
        var searched = List.of(new Row("gold", 2));
        assertEquals(searched, grid.update(searched, original, true));
        assertTrue(grid.holding());
        grid.update(original, original, false);
        assertFalse(grid.holding());
    }
}
