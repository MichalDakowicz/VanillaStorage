package vstorage.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The terminal's layout arithmetic, and mostly its inverse (OVERVIEW §7).
 *
 * <p>{@link TerminalGeometry#rowsThatFit} is the interesting one: it is what keeps the deliberately over-tall
 * default grid from putting the resize grip below the bottom of a small window, and an off-by-one there is a
 * terminal a player cannot shrink. So the property tested here is the one that matters — whatever
 * {@code rowsThatFit} returns must actually fit, and one more row must not.
 *
 * <p>Deliberately almost no assertions on particular pixel values. The layout has already changed twice; a test
 * that pinned every constant would have to be rewritten each time and would be checking that the numbers are
 * the numbers rather than that the screen holds together.
 */
class TerminalGeometryTest {

    private static final int MIN_ROWS = TerminalLayout.MIN_ROWS;
    private static final int MAX_ROWS = TerminalLayout.MAX_ROWS;

    @Test
    void stationTabsThatFitAreAllDrawnWithNoOverflowTile() {
        // Two columns of five on a Crafting Terminal: the Crafting tab, then nine stations exactly.
        assertEquals(9, TerminalGeometry.visibleStationTabs(10, 1, 9));
        assertFalse(TerminalGeometry.hasOverflowTile(10, 1, 9));
        assertEquals(3, TerminalGeometry.visibleStationTabs(10, 1, 3));
        assertFalse(TerminalGeometry.hasOverflowTile(10, 1, 3));
    }

    @Test
    void oneStationTooManyGivesUpTheLastSlotToTheOverflowTile() {
        assertEquals(8, TerminalGeometry.visibleStationTabs(10, 1, 10));
        assertTrue(TerminalGeometry.hasOverflowTile(10, 1, 10));
        assertEquals(8, TerminalGeometry.visibleStationTabs(10, 1, 40));
        assertTrue(TerminalGeometry.hasOverflowTile(10, 1, 40));
    }

    @Test
    void aSingleFreeSlotShowsAStationRatherThanAnOverflowTileThatPagesNothing() {
        assertEquals(1, TerminalGeometry.visibleStationTabs(2, 1, 5));
        assertFalse(TerminalGeometry.hasOverflowTile(2, 1, 5));
    }

    @Test
    void noRoomAtAllDrawsNoStationTabs() {
        assertEquals(0, TerminalGeometry.visibleStationTabs(1, 1, 5));
        assertFalse(TerminalGeometry.hasOverflowTile(1, 1, 5));
        assertEquals(0, TerminalGeometry.visibleStationTabs(0, 1, 5));
        assertFalse(TerminalGeometry.hasOverflowTile(0, 1, 5));
    }

    @Test
    void heightGrowsByOneCellPerRow() {
        assertEquals(TerminalGeometry.CELL, TerminalGeometry.height(6, false) - TerminalGeometry.height(5, false));
    }

    @Test
    void craftingCostsExactlyItsBlock() {
        assertEquals(
                TerminalGeometry.CRAFT_BLOCK_HEIGHT,
                TerminalGeometry.height(5, true) - TerminalGeometry.height(5, false));
    }

    /** The two cards are separate objects, and the inventory's does not follow the grid's width. */
    @Test
    void theInventoryCardIsNineSlotsWhateverTheGridDoes() {
        int narrow = TerminalGeometry.inventoryCardWidth();
        assertEquals(narrow, TerminalGeometry.inventoryCardWidth());
        assertTrue(TerminalGeometry.width(16) > TerminalGeometry.width(9));
        assertTrue(TerminalGeometry.panelWidth(16) > narrow);
    }

    @Test
    void thePanelNeverGoesBelowTheWidthItsOwnTitleRowNeeds() {
        assertEquals(TerminalGeometry.MIN_PANEL_WIDTH, TerminalGeometry.panelWidth(TerminalLayout.MIN_COLUMNS));
        assertTrue(TerminalGeometry.panelWidth(TerminalLayout.MAX_COLUMNS) > TerminalGeometry.MIN_PANEL_WIDTH);
    }

    /** The scrollbar, station tabs, and keep controls stay in separate columns outside the card. */
    @Test
    void theRailAndTheScrollColumnAreOutsideTheCard() {
        for (int columns = TerminalLayout.MIN_COLUMNS; columns <= TerminalLayout.MAX_COLUMNS; columns++) {
            assertTrue(TerminalGeometry.rightLeft(columns) >= TerminalGeometry.PANEL_LEFT
                    + TerminalGeometry.panelWidth(columns));
            int keep = TerminalGeometry.keepRailLeft(columns);
            int station = TerminalGeometry.rightLeft(columns);
            assertEquals(TerminalGeometry.inventoryCardLeft(columns) + TerminalGeometry.inventoryCardWidth()
                    + TerminalGeometry.GAP, keep);
            assertTrue(TerminalGeometry.stationTabsLeft(columns, false) >= keep + TerminalGeometry.TILE);
            assertEquals(station, TerminalGeometry.stationTabsLeft(columns, true));
            assertTrue(TerminalGeometry.width(columns) >= keep + TerminalGeometry.TILE);
            assertTrue(TerminalGeometry.width(columns) >= station + TerminalGeometry.TILE);
            assertTrue(TerminalGeometry.width(columns, true) >= keep + TerminalGeometry.TILE);
        }
    }

    /**
     * The equipment card costs the composition nothing (§7).
     *
     * <p>It stands beside the inventory card, so the moment it is taller than one the whole screen grows and
     * {@link TerminalGeometry#rowsThatFit} starts handing back a shorter grid. That is what a header line or a
     * second well for the offhand would buy, and this is the assertion that would catch it.
     */
    @Test
    void theEquipmentCardFitsInsideTheInventoryCardsHeight() {
        assertTrue(
                TerminalGeometry.EQUIP_HEIGHT <= TerminalGeometry.INVENTORY_CARD_HEIGHT,
                "the equipment card is taller than the inventory card, which costs the grid a row");
        assertEquals(
                TerminalGeometry.height(6, false),
                TerminalGeometry.inventoryCardTop(6, false) + TerminalGeometry.INVENTORY_CARD_HEIGHT);
    }

    /** The left column holds both the rail and the equipment card, and the rail still hugs the mod's card. */
    @Test
    void theRailIsPushedToTheRightOfTheLeftColumn() {
        assertEquals(TerminalGeometry.LEFT_COLUMN + TerminalGeometry.GAP, TerminalGeometry.PANEL_LEFT);
        assertEquals(TerminalGeometry.LEFT_COLUMN - TerminalGeometry.TILE, TerminalGeometry.RAIL_LEFT);
        assertTrue(TerminalGeometry.EQUIP_LEFT + TerminalGeometry.EQUIP_WIDTH <= TerminalGeometry.LEFT_COLUMN);
        assertTrue(TerminalGeometry.RAIL_LEFT >= 0);
    }

    @Test
    void inventoryIsCenteredUnderEveryPanelWidthAndItsSideCardsFollow() {
        for (int columns = TerminalLayout.MIN_COLUMNS; columns <= TerminalLayout.MAX_COLUMNS; columns++) {
            int left = TerminalGeometry.inventoryCardLeft(columns);
            int leftMargin = left - TerminalGeometry.PANEL_LEFT;
            int rightMargin = TerminalGeometry.PANEL_LEFT + TerminalGeometry.panelWidth(columns)
                    - left - TerminalGeometry.inventoryCardWidth();
            assertTrue(Math.abs(leftMargin - rightMargin) <= 1);
            assertEquals(TerminalGeometry.GAP, left - TerminalGeometry.equipLeft(columns) - TerminalGeometry.EQUIP_WIDTH);
            assertEquals(TerminalGeometry.GAP, TerminalGeometry.keepRailLeft(columns)
                    - left - TerminalGeometry.inventoryCardWidth());
            assertTrue(TerminalGeometry.equipLeft(columns) >= 0);
        }
        for (int width : new int[] {176, 220, 320, 362}) {
            for (int pad : new int[] {5, 8}) {
                if (width < TerminalGeometry.inventoryCardWidth(pad)) continue;
                int left = TerminalGeometry.centeredInventoryLeft(0, width, pad);
                assertTrue(Math.abs(left - (width - left - TerminalGeometry.inventoryCardWidth(pad))) <= 1);
            }
        }
    }

    @Test
    void visibleEquipmentAndInventoryCellsHaveSymmetricMargins() {
        int visibleEquipmentStart = TerminalGeometry.equipInset() - TerminalGeometry.SLOT_INSET;
        assertEquals(visibleEquipmentStart, TerminalGeometry.EQUIP_WIDTH
                - visibleEquipmentStart - TerminalGeometry.CELL);
        assertEquals(visibleEquipmentStart, TerminalGeometry.EQUIP_HEIGHT
                - visibleEquipmentStart - TerminalGeometry.EQUIP_SLOTS * TerminalGeometry.CELL);
        for (int pad : new int[] {5, 8}) {
            int visibleInventoryStart = TerminalGeometry.inventorySlotsLeft(pad) - TerminalGeometry.SLOT_INSET;
            assertEquals(visibleInventoryStart, TerminalGeometry.inventoryCardWidth(pad)
                    - visibleInventoryStart - 9 * TerminalGeometry.CELL);
            int wellTop = pad + TerminalGeometry.LINE;
            int firstCell = TerminalGeometry.inventorySlotsTop(pad) - TerminalGeometry.SLOT_INSET;
            int wellHeight = 3 * TerminalGeometry.CELL + 2 * TerminalGeometry.WELL_PAD;
            assertEquals(firstCell - wellTop, wellTop + wellHeight - firstCell - 3 * TerminalGeometry.CELL);
        }
    }

    /** The whole point of the class: what it says fits, fits — and it is the tallest such grid. */
    @Test
    void whatFitsActuallyFits() {
        for (boolean crafting : new boolean[] {false, true}) {
            for (int screenHeight = 200; screenHeight <= 900; screenHeight++) {
                int rows = TerminalGeometry.rowsThatFit(screenHeight, crafting);
                if (rows > MIN_ROWS) {
                    assertTrue(
                            TerminalGeometry.height(rows, crafting) <= screenHeight,
                            "rows " + rows + " overflow a " + screenHeight + "px screen, crafting=" + crafting);
                }
                if (rows < MAX_ROWS) {
                    assertTrue(
                            TerminalGeometry.height(rows + 1, crafting) > screenHeight,
                            "rows " + rows + " left room for another on a " + screenHeight + "px screen");
                }
            }
        }
    }

    /** A screen too short for the smallest grid gets the smallest grid, not zero rows and not a negative one. */
    @Test
    void aTinyScreenStillGetsAGrid() {
        assertEquals(MIN_ROWS, TerminalGeometry.rowsThatFit(0, false));
        assertEquals(MIN_ROWS, TerminalGeometry.rowsThatFit(120, true));
    }

    @Test
    void aHugeScreenIsCappedByTheSpecsBound() {
        assertEquals(MAX_ROWS, TerminalGeometry.rowsThatFit(4000, false));
        assertEquals(MAX_ROWS, TerminalGeometry.rowsThatFit(4000, true));
    }

    /**
     * The window sizes the default was chosen against.
     *
     * <p>1080p at the GUI scale Minecraft picks for it is 270 logical pixels tall, and 720p at its own is 240 —
     * the floor vanilla guarantees. The eight-row default fits neither, which is why the clamp exists. What
     * these pin down is the shape of the trade: on the common window the player gains a row on the old five-row
     * default, and on the smallest window vanilla supports they get exactly that old default back rather than a
     * broken screen.
     *
     * <p>TerminalLayout.DEFAULT itself is off limits here: reading it runs the record's static initialiser,
     * which builds a codec, which needs Minecraft on the classpath.
     */
    @Test
    void theDefaultClampsToSomethingTallerThanTheOldDefault() {
        assertEquals(8, TerminalGeometry.DEFAULT_ROWS);
        assertEquals(6, TerminalGeometry.rowsThatFit(270, false));
        assertEquals(5, TerminalGeometry.rowsThatFit(240, false));
        // A Crafting Terminal pays for its 3x3 out of the same height and lands on the floor at 1080p. That is
        // the cost of the crafting section having a header and a well of its own, and it is recorded here so
        // that a future trim of the chrome shows up as this number going back up.
        assertEquals(3, TerminalGeometry.rowsThatFit(270, true));
    }
}
