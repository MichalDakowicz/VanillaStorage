package vstorage.settings;

/**
 * Two vertical columns of workstation shortcuts beside the backpack terminal (OVERVIEW §9.1).
 *
 * <p>Crafting always occupies the first tile. Only an overflowing list reserves the last tile for paging;
 * page offsets stay aligned after a shorter list arrives so no station becomes unreachable by the next button.
 */
public final class BackpackStationTabs {
    private BackpackStationTabs() {}

    public static final int ROWS = 3;
    public static final int COLUMNS = 2;
    public static final int TILES = ROWS * COLUMNS;
    private static final int STEP = TerminalGeometry.TILE + TerminalGeometry.GAP;

    public static int width() { return COLUMNS * STEP; }
    public static int x(int tile) { return tile / ROWS * STEP; }
    public static int y(int tile) { return tile % ROWS * STEP; }
    public static boolean more(int count) { return count > TILES - 1; }
    public static boolean moreTile(int tile, int count) { return tile == TILES - 1 && more(count); }

    private static int pageSize(int count) { return TILES - 1 - (more(count) ? 1 : 0); }

    public static int pageStart(int count, int offset) {
        if (!more(count)) return 0;
        int size = pageSize(count);
        int last = (count - 1) / size * size;
        return Math.clamp(offset, 0, last) / size * size;
    }

    public static int nextPage(int count, int offset) {
        int next = pageStart(count, offset) + pageSize(count);
        return next >= count ? 0 : next;
    }

    public static int scrollPage(int count, int offset, double delta) {
        return pageStart(count, pageStart(count, offset) - (int) Math.signum(delta) * pageSize(count));
    }

    public static int stationIndex(int tile, int count, int offset) {
        if (tile <= 0 || tile >= TILES || moreTile(tile, count)) return -1;
        int index = pageStart(count, offset) + tile - 1;
        return index < count ? index : -1;
    }
}
