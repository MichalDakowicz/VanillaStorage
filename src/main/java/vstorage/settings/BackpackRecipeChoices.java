package vstorage.settings;

import org.jspecify.annotations.Nullable;

/**
 * Bounded matching-recipe popup geometry for the backpack terminal (OVERVIEW §9.1).
 *
 * <p><b>Blank cells and borders never select a recipe.</b> Rendering, slot coverage, JEI hover and clicks share
 * this rectangle so a displayed choice cannot also click the network cell underneath it. Four visible rows
 * fit above the crafting well at the terminal's minimum height; longer lists use a clamped row offset.
 */
public record BackpackRecipeChoices(int x, int y, int columns, int rows, int first, int count) {
    private static final int CELL = TerminalGeometry.CELL;
    private static final int PAD = TerminalGeometry.WELL_PAD;

    public static @Nullable BackpackRecipeChoices fit(int right, int craftingTop, int count, int requestedRow) {
        if (count <= 0) return null;
        int columns = Math.min(3, count);
        int totalRows = (count + columns - 1) / columns;
        int rows = Math.min(4, totalRows);
        int first = Math.clamp(requestedRow, 0, totalRows - rows) * columns;
        return new BackpackRecipeChoices(right - columns * CELL - 2 * PAD,
                craftingTop - TerminalGeometry.GAP - rows * CELL - 2 * PAD, columns, rows, first, count);
    }

    public int width() { return this.columns * CELL + 2 * PAD; }
    public int height() { return this.rows * CELL + 2 * PAD; }

    public boolean contains(double mouseX, double mouseY) {
        return mouseX >= this.x && mouseX < this.x + this.width()
                && mouseY >= this.y && mouseY < this.y + this.height();
    }

    public int at(double mouseX, double mouseY) {
        double localX = mouseX - this.x - PAD;
        double localY = mouseY - this.y - PAD;
        if (localX < 0 || localY < 0 || localX >= this.columns * CELL || localY >= this.rows * CELL) return -1;
        int index = this.first + (int) localY / CELL * this.columns + (int) localX / CELL;
        return index < this.count ? index : -1;
    }
}
