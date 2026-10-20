package vstorage.settings;

/**
 * Where every part of a terminal sits, for a grid of a given size (OVERVIEW §7).
 *
 * <p><b>A terminal is several detached tiles, not one slab.</b> The mod's own card, the player's inventory
 * card, an icon rail down the left with the equipment card under it, the scrollbar in a card of its own and the
 * side tabs beside it each carry their own frame, and each ends where its own content ends. Drawing them as one panel meant one width
 * governed both halves — a nine-wide grid gave the inventory a 176-pixel strip with 14 pixels of nothing in it,
 * and a sixteen-wide grid gave it 302 with 140 — which is what made the old screen read as a chest with a grid
 * stuck to the bottom of it. Two cards cannot disagree about a width they no longer share.
 *
 * <p><b>One source of the arithmetic, and it has no Minecraft in it.</b> The menu places the player's real slots
 * from these numbers and the screen draws the cards from them, so a disagreement between the two is slots
 * hanging off a card. It is also why {@link #rowsThatFit} — the inverse of {@link #height}, and the thing that
 * keeps a tall default from putting the resize grip below the bottom of a small screen — can be unit-tested.
 *
 * <p>Coordinates are panel-local: the origin is the top-left of the whole composition, which is the rail's
 * corner rather than the mod card's. Pixels are Minecraft's GUI pixels — the units {@code Screen.width} and
 * {@code height} are already in, which is why {@link #rowsThatFit} takes a screen height with no scale factor.
 */
public final class TerminalGeometry {

    /** One slot. */
    public static final int CELL = 18;

    /** Slot coordinates identify the 16px item; its 18px background starts one pixel earlier (§7). */
    public static final int SLOT_INSET = 1;

    /** Between two cards. Three, because at two the bevels of neighbouring cards read as one seam. */
    public static final int GAP = 3;

    /**
     * One tile of the icon rail, and the width of both side columns.
     *
     * <p>A slot's width, deliberately: a rail of tiles beside an 18-pixel grid lines up with it. Twenty-two —
     * the first attempt — made seven tiles taller than the whole item grid and the column read as a toolbar
     * bolted to the side rather than as part of the same object.
     */
    public static final int TILE = 18;

    /** The margin inside a card, between its bevel and its contents. */
    public static final int CARD_PAD = 5;

    /** The border of a sunken well, which every list and grid sits in. */
    public static final int WELL_PAD = 2;

    /** One line of text plus its leading: the height of a header row or a status strip. */
    public static final int LINE = 11;

    /** The search box's own height, and the well it sits in is two more. */
    public static final int SEARCH_HEIGHT = 12;

    /** How many slots the equipment card holds: four armour, then the offhand (§7). */
    public static final int EQUIP_SLOTS = 5;

    /**
     * The equipment card's inner margin, which is narrower than {@link #CARD_PAD}.
     *
     * <p>Three rather than five because this card's height is not free: it stands beside the inventory card and
     * has to end no lower, or the whole composition grows and {@link #rowsThatFit} hands back a shorter grid.
     * At five the five slots are 108 pixels against the inventory card's 101, which costs a row of the item
     * grid at 1080p — see {@link #EQUIP_HEIGHT}.
     */
    public static final int EQUIP_PAD = 3;

    /** The equipment card: one column of slots, its well, and its margins. */
    public static final int EQUIP_WIDTH = EQUIP_PAD * 2 + WELL_PAD * 2 + CELL;

    /**
     * The equipment card, top to bottom — and it must stay under {@link #INVENTORY_CARD_HEIGHT}.
     *
     * <p><b>One well of five, not four and one.</b> Vanilla's own inventory puts the offhand somewhere else
     * entirely, and separating the two here — a second well with a border of its own — is 104 pixels against
     * the inventory card's 101. Three pixels of separation is not worth a row of the item grid on the window
     * most people play on, and vanilla's empty-slot sprites already say which slot is which: a shield outline
     * under four pieces of armour is not something anyone mistakes for a fifth piece of armour.
     */
    public static final int EQUIP_HEIGHT = EQUIP_PAD * 2 + WELL_PAD * 2 + EQUIP_SLOTS * CELL;

    /**
     * The left-hand column, which holds both the icon rail and the equipment card.
     *
     * <p>Wide enough for the wider of the two. The rail's tiles keep their {@link #TILE} width and are pushed
     * to the column's right edge (see {@link #RAIL_LEFT}), so the rail still sits exactly {@link #GAP} from the
     * mod's card the way it did before there was anything else in this column — the alternative, centring them,
     * would have moved the rail away from the thing it operates to line it up with a card it has nothing to do
     * with.
     */
    public static final int LEFT_COLUMN = Math.max(TILE, EQUIP_WIDTH);

    /** The equipment card's default left edge; resized layouts use {@link #equipLeft(int)} (§7). */
    public static final int EQUIP_LEFT = 0;

    /** The icon rail: the left-hand column of tiles, right-aligned in {@link #LEFT_COLUMN}. */
    public static final int RAIL_LEFT = LEFT_COLUMN - TILE;

    /** The mod's own card starts past the left column. */
    public static final int PANEL_LEFT = LEFT_COLUMN + GAP;

    // ---------------------------------------------------------------- inside the mod's card

    /** The title and the search box share this row — see {@link #searchLeft}. */
    public static final int TITLE_Y = CARD_PAD + 2;

    /** The search box's well, at the right-hand end of the title row. */
    public static final int SEARCH_WELL_Y = CARD_PAD;

    /** The grid's well, below the title row. */
    public static final int GRID_WELL_TOP = CARD_PAD + SEARCH_HEIGHT + WELL_PAD + 2;

    /** The first row of items. */
    public static final int GRID_TOP = GRID_WELL_TOP + WELL_PAD;

    /** The network grid's left edge; the fixed-width player inventory is centered separately. */
    public static final int GRID_LEFT = PANEL_LEFT + CARD_PAD + WELL_PAD;

    /**
     * The whole 3x3 section on a Crafting Terminal (§4.5): its header, its well, three rows, and the margin
     * under them.
     *
     * <p>A section with a header and a well of its own, which is the change round 5 made to it. It used to
     * float between the item grid and the inventory with nothing saying where one ended and the next began —
     * three rows of slots that looked like a short shelf of the network rather than like a workbench.
     */
    // Same compact three-row well serves crafting and vanilla workstation pages. Taller native pages scroll.
    public static final int CRAFT_BLOCK_HEIGHT = LINE + WELL_PAD * 2 + 3 * CELL + 2;

    // ---------------------------------------------------------------- the inventory card

    /**
     * The inventory card's height: a header row, the twenty-seven in a well, the hotbar in a second one.
     *
     * <p>The two wells share a border rather than being three pixels apart, because vanilla's own
     * {@code addStandardInventorySlots} puts the hotbar 58 pixels below the first row and that number is not
     * ours to change: a gap wide enough to read would put the hotbar's well two pixels off its slots.
     */
    public static final int INVENTORY_BLOCK = WELL_PAD + 3 * CELL + WELL_PAD * 2 + CELL + WELL_PAD;

    public static final int INVENTORY_CARD_HEIGHT = CARD_PAD * 2 + LINE + INVENTORY_BLOCK;

    /** How far into its card the first inventory slot sits. */
    public static final int INVENTORY_INSET_Y = CARD_PAD + LINE + WELL_PAD + SLOT_INSET;

    /**
     * The narrowest the mod's card is ever drawn.
     *
     * <p>A nine-column grid is 176 pixels of card, and the title and the search box have to share the row above
     * it. Below this the two would overlap, which is the collision the old single-panel layout solved by being
     * 194 wide whatever the grid did.
     */
    public static final int MIN_PANEL_WIDTH = 176;

    /** The grid a player who has never resized gets — see {@link TerminalLayout#DEFAULT} for the reasoning. */
    public static final int DEFAULT_ROWS = 8;

    public static final int DEFAULT_COLUMNS = 9;

    private TerminalGeometry() {}

    // ---------------------------------------------------------------- widths

    /** The mod's own card: the grid's well plus the card's margins. */
    public static int panelWidth(int columns) {
        return Math.max(MIN_PANEL_WIDTH, CARD_PAD * 2 + WELL_PAD * 2 + columns * CELL);
    }

    /** The inventory card, which is nine slots wide however wide the grid is. */
    public static int inventoryCardWidth() {
        return inventoryCardWidth(CARD_PAD);
    }

    // The same four numbers for a screen whose card uses a different inner margin — the Hub's is wider,
    // because a 320-pixel panel with a 5-pixel margin reads as a poster with no border. They live here rather
    // than beside the drawing code because a menu places real slots from them, and a menu runs on the server.

    public static int inventoryCardWidth(int pad) {
        return pad * 2 + WELL_PAD * 2 + 9 * CELL;
    }

    /** Center a fixed nine-slot card beneath a wider content panel (§7). */
    public static int centeredInventoryLeft(int panelLeft, int panelWidth, int pad) {
        return panelLeft + (panelWidth - inventoryCardWidth(pad)) / 2;
    }

    public static int inventoryCardLeft(int columns) {
        return centeredInventoryLeft(PANEL_LEFT, panelWidth(columns), CARD_PAD);
    }

    public static int inventoryLeft(int columns) {
        return inventoryCardLeft(columns) + inventorySlotsLeft(CARD_PAD);
    }

    /** Equipment follows the inventory card, while the upper icon rail keeps its own column. */
    public static int equipLeft(int columns) {
        return inventoryCardLeft(columns) - GAP - EQUIP_WIDTH;
    }

    public static int inventoryCardHeight(int pad) {
        return pad * 2 + LINE + INVENTORY_BLOCK;
    }

    /** How far below the card's top edge the first inventory slot sits. */
    public static int inventorySlotsTop(int pad) {
        return pad + LINE + WELL_PAD + SLOT_INSET;
    }

    /** How far right of the card's left edge the first inventory slot sits. */
    public static int inventorySlotsLeft(int pad) {
        return pad + WELL_PAD + SLOT_INSET;
    }

    public static int equipInset() { return EQUIP_PAD + WELL_PAD + SLOT_INSET; }

    /** The right-hand column: the scrollbar's card, then Crafting and workstation side tabs. */
    public static int rightLeft(int columns) {
        return PANEL_LEFT + panelWidth(columns) + GAP;
    }

    /** Keep-list icons sit one card gap from the player's inventory at every grid size. */
    public static int keepRailLeft(int columns) {
        return inventoryCardLeft(columns) + inventoryCardWidth() + GAP;
    }

    /** Plain terminals offset station tabs so they cannot cover the keep icons beside inventory. */
    public static int stationTabsLeft(int columns, boolean crafting) {
        return rightLeft(columns) + (crafting ? 0 : TILE + GAP);
    }

    /**
     * How many columns of workstation tabs there may be before the overflow tile appears (§4.10).
     *
     * <p>Two. The overflow tile used to take the last slot of the first column, which on a Crafting Terminal
     * meant a player with four furnaces was already paging. The user's call was that a second column "will be
     * enough for most users", with the overflow tile kept for the ones it is not enough for. The second column
     * stands outside {@link #width}, which is fixed by the menu before the station list has arrived; the screen
     * tells JEI about it instead, so the recipe list moves out of its way.
     */
    public static final int STATION_TAB_COLUMNS = 2;

    /**
     * How many station tabs are drawn in {@code slots} tile slots, after {@code leading} slots taken by tabs of
     * the terminal's own (the Crafting tab).
     *
     * <p>All of them when they fit. When they do not, one fewer than fits, because the last slot becomes the
     * overflow tile — a tab that pages to the rest — rather than a tab for a station. Except with a single free
     * slot: giving that one to the overflow tile would leave a tile that pages through zero stations at a time,
     * so it shows a station and the mouse wheel does the paging.
     */
    public static int visibleStationTabs(int slots, int leading, int stations) {
        int room = Math.max(0, slots - leading);
        if (stations <= room) {
            return stations;
        }
        return room >= 2 ? room - 1 : room;
    }

    /** Whether {@link #visibleStationTabs} left the slot after the last station tab for the overflow tile. */
    public static boolean hasOverflowTile(int slots, int leading, int stations) {
        int visible = visibleStationTabs(slots, leading, stations);
        return visible < stations && leading + visible < slots;
    }

    /** The whole composition, left rail to keep-list icon column. */
    public static int width(int columns) {
        return width(columns, false);
    }

    public static int width(int columns, boolean crafting) {
        return Math.max(stationTabsLeft(columns, crafting), keepRailLeft(columns)) + TILE;
    }

    /** Where the search box starts: past the title, hard against the card's right margin. */
    public static int searchLeft(int columns, int searchWidth) {
        return PANEL_LEFT + panelWidth(columns) - CARD_PAD - searchWidth;
    }

    // ---------------------------------------------------------------- heights

    /** The bottom of the grid's well, which is where everything below the grid is measured from. */
    public static int gridWellBottom(int rows) {
        return GRID_TOP + rows * CELL + WELL_PAD;
    }

    /** The status strip: item types, slots, and the chips that explain the network in one line. */
    public static int statusY(int rows) {
        return gridWellBottom(rows) + 3;
    }

    /** The 3x3's own header, on a Crafting Terminal. */
    public static int craftingHeaderY(int rows) {
        return statusY(rows) + LINE;
    }

    /** The 3x3's well. */
    public static int craftingWellTop(int rows) {
        return craftingHeaderY(rows) + LINE;
    }

    /** The 3x3's top-left slot, panel-local. {@code NetworkCraftingGrid} places the nine from this. */
    public static int craftingTop(int rows) {
        return craftingWellTop(rows) + WELL_PAD;
    }

    /** The mod's card, top to bottom. */
    public static int panelCardHeight(int rows, boolean crafting) {
        return statusY(rows) + LINE + (crafting ? CRAFT_BLOCK_HEIGHT : 0) + CARD_PAD;
    }

    /** The inventory card's own top edge. */
    public static int inventoryCardTop(int rows, boolean crafting) {
        return panelCardHeight(rows, crafting) + GAP;
    }

    /** Where the player's first inventory slot goes — what the menu passes to vanilla's slot placer. */
    public static int inventoryTop(int rows, boolean crafting) {
        return inventoryCardTop(rows, crafting) + INVENTORY_INSET_Y;
    }

    /** The equipment card's first slot, panel-local. The menu places five real {@code Slot}s from this. */
    public static int equipSlotsLeft(int columns) {
        return equipLeft(columns) + equipInset();
    }

    /**
     * The equipment card's first slot's top edge.
     *
     * <p>The card's own top is the inventory card's, so the two read as one row of the composition rather than
     * as a tile that happens to be nearby.
     */
    public static int equipSlotsTop(int rows, boolean crafting) {
        return inventoryCardTop(rows, crafting) + equipInset();
    }

    public static int height(int rows, boolean crafting) {
        return inventoryCardTop(rows, crafting) + INVENTORY_CARD_HEIGHT;
    }

    /**
     * The tallest grid whose composition still fits inside a screen this tall — the inverse of {@link #height}.
     *
     * <p>Why this exists: the default grid is deliberately taller than the 240-pixel screen vanilla guarantees
     * (see {@link TerminalLayout#DEFAULT}), so on a small window or a large GUI scale the cards would hang off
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
        // Solved by subtracting everything height() adds that is not the grid itself, rather than by inverting
        // the formula by hand: the layout above has changed twice already, and an inverse written out longhand
        // is an inverse that silently stops matching.
        int fixed = height(0, crafting);
        return Math.clamp((screenHeight - fixed) / CELL, TerminalLayout.MIN_ROWS, TerminalLayout.MAX_ROWS);
    }
}
