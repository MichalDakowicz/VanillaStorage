package vstorage.settings;

/**
 * The complete terminal composition beside a backpack (OVERVIEW §9.1).
 *
 * <p>The earlier strip sized itself from the backpack's height and became a small card even on a large screen.
 * This layout uses the regular terminal's card, grid and crafting geometry, without a duplicate player inventory.
 * Its independent height centers beside the backpack; both detached rails are included when fitting the left margin.
 */
public record BackpackTerminalLayout(int x, int y, int columns, int rows, boolean fits) {
    public static final int DEFAULT_ROWS = 10;
    public static final int RAIL = TerminalGeometry.TILE + TerminalGeometry.GAP;
    public static final int RIGHT_RAIL = BackpackStationTabs.width();
    public static final int LEFT_RAIL = TerminalGeometry.PANEL_LEFT;
    public static final int MIN_HEIGHT = TerminalGeometry.GRID_TOP + 7 * RAIL + TerminalGeometry.EQUIP_HEIGHT;
    public static final int MARGIN = 2;

    public static BackpackTerminalLayout fit(int right, int screenHeight, int backpackTop, int backpackHeight,
            int requestedColumns, int requestedRows) {
        int fittingColumns = Math.min(TerminalLayout.MAX_COLUMNS,
                (right - MARGIN - LEFT_RAIL - RIGHT_RAIL - TerminalGeometry.CARD_PAD * 2 - TerminalGeometry.WELL_PAD * 2)
                        / TerminalGeometry.CELL);
        int fittingRows = Math.min(TerminalLayout.MAX_ROWS,
                (screenHeight - MARGIN * 2 - TerminalGeometry.panelCardHeight(0, true)) / TerminalGeometry.CELL);
        boolean fits = fittingColumns >= TerminalLayout.MIN_COLUMNS && fittingRows >= TerminalLayout.MIN_ROWS
                && screenHeight >= MIN_HEIGHT + MARGIN * 2;
        int columns = Math.clamp(requestedColumns == 0 ? TerminalLayout.MIN_COLUMNS : requestedColumns,
                TerminalLayout.MIN_COLUMNS, Math.max(TerminalLayout.MIN_COLUMNS, fittingColumns));
        int rows = Math.clamp(requestedRows == 0 ? DEFAULT_ROWS : requestedRows,
                TerminalLayout.MIN_ROWS, Math.max(TerminalLayout.MIN_ROWS, fittingRows));
        int width = TerminalGeometry.panelWidth(columns) + LEFT_RAIL + RIGHT_RAIL;
        int height = Math.max(MIN_HEIGHT, TerminalGeometry.panelCardHeight(rows, true));
        int top = Math.clamp(backpackTop + (backpackHeight - height) / 2,
                MARGIN, Math.max(MARGIN, screenHeight - height - MARGIN));
        return new BackpackTerminalLayout(right - width, top, columns, rows, fits);
    }

    public int width() {
        return TerminalGeometry.panelWidth(this.columns) + LEFT_RAIL + RIGHT_RAIL;
    }

    public int height() {
        return Math.max(MIN_HEIGHT, TerminalGeometry.panelCardHeight(this.rows, true));
    }
}
