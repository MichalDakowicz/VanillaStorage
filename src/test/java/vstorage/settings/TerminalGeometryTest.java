package vstorage.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The terminal panel's arithmetic, and mostly its inverse (OVERVIEW §7).
 *
 * <p>{@link TerminalGeometry#rowsThatFit} is the interesting one: it is what keeps the deliberately over-tall
 * default grid from putting the resize grip below the bottom of a small window, and an off-by-one there is a
 * terminal a player cannot shrink. So the property tested here is the one that matters — whatever
 * {@code rowsThatFit} returns must actually fit, and one more row must not.
 */
class TerminalGeometryTest {

    private static final int MIN_ROWS = TerminalLayout.MIN_ROWS;
    private static final int MAX_ROWS = TerminalLayout.MAX_ROWS;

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

    @Test
    void widthNeverGoesBelowVanillasChest() {
        assertEquals(TerminalGeometry.MIN_WIDTH, TerminalGeometry.width(TerminalLayout.MIN_COLUMNS));
        assertTrue(TerminalGeometry.width(TerminalLayout.MAX_COLUMNS) > TerminalGeometry.MIN_WIDTH);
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
     * The two window sizes the default was chosen against.
     *
     * <p>1080p at the GUI scale Minecraft picks for it is 270 logical pixels tall, and 720p at its own is 240 —
     * the floor vanilla guarantees. The eight-row default fits neither, which is why the clamp exists. What
     * these pin down is the shape of the trade: on the common window the player gains two rows, and on the
     * smallest window vanilla supports they get exactly the old default back rather than a broken panel.
     * That 240 lands on five and not six is the reason the default was not simply set to six.
     */
    @Test
    void theDefaultClampsToSomethingTallerThanTheOldDefault() {
        // TerminalLayout.DEFAULT itself is off limits here: reading it runs the record's static
        // initialiser, which builds a codec, which needs Minecraft on the classpath.
        assertEquals(8, TerminalGeometry.DEFAULT_ROWS);
        assertEquals(7, TerminalGeometry.rowsThatFit(270, false));
        assertEquals(5, TerminalGeometry.rowsThatFit(240, false));
        // A Crafting Terminal pays for its 3x3 out of the same height, and lands on §4.5's own four rows.
        assertEquals(4, TerminalGeometry.rowsThatFit(270, true));
    }
}
