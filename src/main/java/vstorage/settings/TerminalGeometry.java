package vstorage.settings;

/**
 * Where every part of a terminal panel sits, for a grid of a given size (OVERVIEW §7).
 *
 * <p><b>One source of the arithmetic, and it has no Minecraft in it.</b> The menu places the player's real
 * slots from these numbers and the screen draws the background from them, so a disagreement between the two is
 * slots hanging off the panel. That was already true when the constants lived on {@code TerminalMenu}; what
 * moving them here buys is {@link #rowsThatFit}, which is the inverse of {@link #height} and is the one piece
 * of this arithmetic that can be wrong in a way nobody notices until a player on a small window opens a
 * terminal whose resize grip is below the bottom of their screen. An inverse worth a unit test is an inverse
 * worth a game-free class.
 *
 * <p>Pixels are Minecraft's GUI pixels — the units {@code Screen.width}/{@code height} are already in, which is
 * why {@link #rowsThatFit} can take a screen height without a scale factor.
 */
public final class TerminalGeometry {

    /** The grid's left edge, panel-relative, and the panel's own side margin. */
    public static final int GRID_LEFT = 8;

    /** The grid's top edge: below the title and the search box. */
    public static final int GRID_TOP = 32;

    /** One slot. */
    public static final int CELL = 18;

    /** The scrollbar's column, to the right of the grid. Part of the panel's width wherever the grid ends. */
    public static final int SCROLLBAR_WIDTH = 8;

    /** Distance from the last grid row to the player inventory's first row, room for its label included. */
    public static final int INVENTORY_GAP = 19;

    /** Player inventory plus hotbar plus the panel's bottom edge. */
    public static final int INVENTORY_BLOCK = 83;

    /** Gap above the 3x3 on a Crafting Terminal (§4.5). */
    public static final int CRAFT_TOP_GAP = 6;

    /** The whole 3x3 block: the gap, three rows, and the rule under it. */
    public static final int CRAFT_BLOCK_HEIGHT = CRAFT_TOP_GAP + 3 * CELL + 4;

    /**
     * The narrowest the panel is ever drawn.
     *
     * <p>Vanilla's chest width. A nine-column grid is narrower than the title, the search box and the sort
     * button need together, so the floor is what stops the top row of controls from overlapping at the
     * smallest size the player can drag to.
     */
    public static final int MIN_WIDTH = 194;

    /**
     * The grid a player who has never resized gets — see {@link TerminalLayout#DEFAULT} for the reasoning.
     *
     * <p>Here rather than on the record because the argument for the number is entirely geometric, and because
     * {@code TerminalLayout.DEFAULT} cannot be read from a Minecraft-free test: touching it runs the record's
     * static initialiser, which builds a codec.
     */
    public static final int DEFAULT_ROWS = 8;

    public static final int DEFAULT_COLUMNS = 9;

    private TerminalGeometry() {}

    public static int width(int columns) {
        return Math.max(MIN_WIDTH, GRID_LEFT * 2 + columns * CELL + SCROLLBAR_WIDTH + 6);
    }

    public static int inventoryTop(int rows, boolean crafting) {
        return GRID_TOP + rows * CELL + (crafting ? CRAFT_BLOCK_HEIGHT : 0) + INVENTORY_GAP;
    }

    public static int height(int rows, boolean crafting) {
        return inventoryTop(rows, crafting) + INVENTORY_BLOCK;
    }

    /** The 3x3's top edge, panel-relative. Meaningless on a plain Storage Terminal, and never asked for there. */
    public static int craftingTop(int rows) {
        return GRID_TOP + rows * CELL + CRAFT_TOP_GAP;
    }

    /**
     * The tallest grid whose panel still fits inside a screen this tall — the inverse of {@link #height}.
     *
     * <p>Why this exists: the default grid is deliberately taller than the 240-pixel screen vanilla guarantees
     * (see {@link TerminalLayout#DEFAULT}), so on a small window or a large GUI scale the panel would hang off
     * both edges — and since the resize grip sits at the grid's bottom-right corner, it would hang off *below
     * the mouse's reach*, leaving the player no gesture to shrink it with. Clamping to what fits is the only
     * version of a tall default that cannot trap somebody.
     *
     * <p>Clamped to {@link TerminalLayout}'s own bounds at both ends: a screen too short for even three rows
     * gets three rows and an overflowing panel, because the alternative is a terminal with no grid in it.
     *
     * @param screenHeight the screen's height in GUI pixels, i.e. {@code Screen.height}
     * @param crafting     whether the 3x3 is taking a slice of it (§4.5)
     */
    public static int rowsThatFit(int screenHeight, boolean crafting) {
        int forGrid = screenHeight
                - GRID_TOP
                - INVENTORY_GAP
                - INVENTORY_BLOCK
                - (crafting ? CRAFT_BLOCK_HEIGHT : 0);
        return Math.clamp(forGrid / CELL, TerminalLayout.MIN_ROWS, TerminalLayout.MAX_ROWS);
    }
}
