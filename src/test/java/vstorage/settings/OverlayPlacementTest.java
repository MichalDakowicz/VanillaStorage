package vstorage.settings;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import vstorage.settings.OverlayPlacement.Bounds;

class OverlayPlacementTest {
    @Test void freeCornerStaysPut() {
        var original = new Bounds(0, 0, 51, 17);
        assertEquals(original, OverlayPlacement.find(original, 320, 240, List.of(new Bounds(70, 30, 180, 180))).orElseThrow());
    }

    @Test void expandedToolPaneMovesSidebarOutsideItsHitbox() {
        var pane = new Bounds(0, 0, 160, 200);
        var result = OverlayPlacement.find(new Bounds(0, 0, 51, 17), 320, 240, List.of(pane)).orElseThrow();
        assertEquals(new Bounds(163, 0, 51, 17), result);
        assertFalse(result.overlaps(pane));
    }

    @Test void detachedInventorySpaceCanFitOverlay() {
        var occupied = List.of(new Bounds(0, 0, 280, 100), new Bounds(60, 120, 176, 100));
        var result = OverlayPlacement.find(new Bounds(0, 0, 34, 17), 300, 240, occupied).orElseThrow();
        assertTrue(occupied.stream().noneMatch(result::overlaps));
        assertTrue(result.x() >= 0 && result.y() >= 0 && result.x() + result.width() <= 300 && result.y() + result.height() <= 240);
    }

    @Test void oversizedOrCompletelyOccupiedScreenHasNoFreePlacement() {
        assertTrue(OverlayPlacement.find(new Bounds(0, 0, 34, 17), 30, 100, List.of()).isEmpty());
        assertTrue(OverlayPlacement.find(new Bounds(0, 0, 34, 17), 100, 100, List.of(new Bounds(0, 0, 100, 100))).isEmpty());
    }
}
