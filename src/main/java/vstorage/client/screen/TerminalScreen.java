package vstorage.client.screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import vstorage.client.VSKeyMappings;
import vstorage.config.VSConfig;
import vstorage.menu.NetworkCraftingGrid;
import vstorage.menu.TerminalMenu;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.ReserveWarningPayload;
import vstorage.network.payload.KeepListPayload;
import vstorage.network.payload.TerminalActionPayload;
import vstorage.network.payload.TerminalLayoutPayload;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import vstorage.network.sync.NetworkItemEntry;
import vstorage.network.sync.StationEntry;
import vstorage.settings.KeepList;
import vstorage.settings.TerminalGeometry;
import vstorage.settings.TerminalLayout;

/**
 * The Storage Terminal's screen (OVERVIEW §7).
 *
 * <p>The grid is not made of slots — see {@link TerminalMenu} for why — so this class owns the hit testing,
 * the scrolling and the click semantics that vanilla would otherwise provide. What it gains for that is a view
 * that costs nothing per tick and a list that can be re-filtered on every keystroke without touching the
 * server (§10).
 *
 * <p>Click semantics follow §7 exactly, because they are the ones a player already knows from other storage
 * mods: left takes a stack, right takes half, middle takes a full stack, shift sends it to the inventory, and a
 * click with something on the cursor deposits it. Nothing here can destroy an item — a refused deposit stays on
 * the cursor (§5.6), and a withdrawal that will not fit comes back to the network.
 */
public class TerminalScreen extends AbstractContainerScreen<TerminalMenu> {

    /** The resize grip's square, in the bottom-right corner of the grid's well. */
    private static final int GRIP = 8;

    private static final int SEARCH_HEIGHT = TerminalGeometry.SEARCH_HEIGHT;

    /**
     * The search box, at the right-hand end of the title row.
     *
     * <p>A fixed width rather than "whatever is left", because the card is as wide as the grid and the grid
     * resizes: a box that grew with it would be a box whose caret moved every time the terminal did.
     */
    private static final int SEARCH_WIDTH = 100;

    /**
     * Four side tabs fit beside the card. A Crafting Terminal uses the first for its own 3×3 (§7).
     *
     * <p>The Workstations rail tile still opens the full list. Three direct links beside a Crafting Terminal
     * are preferable to a fifth tab growing below the card and looking like it belongs to player inventory.
     */
    private static final int MAX_SIDE_TABS = 4;

    private EditBox search;
    private Button sortButton;

    private TerminalView.Sort sort = TerminalView.Sort.NAME;
    private boolean descending;

    /** The filtered, ordered cells the grid draws, rebuilt only when the list or the query changed. */
    private List<TerminalCell> visible = List.of();

    /** So the "no sync yet" note below is one line per screen rather than one per frame. */
    private boolean loggedStuck;

    /** Ticks this screen has been open without a single snapshot, and how many times it has asked again. */
    private int ticksWithoutSync;
    private int resyncRequests;

    /**
     * How long the screen waits before its first ask, and how long between the asks after that.
     *
     * <p>The first ask used to be a whole second away, on the reasoning that a snapshot is one tick behind the
     * screen and asking sooner would be asking for work the server is already doing. In practice the drop this
     * exists for happens *on open* — the snapshot goes out in the same tick the menu does, and a client that
     * has not finished opening the screen discards it without a word (VSPayloads#terminalSync) — so the wait
     * was a second of "Reading the network" in the one case it was written for. Two ticks is still after the
     * ordinary snapshot has landed, and it is not a wait a player reads as being stuck.
     */
    private static final int FIRST_RESYNC_TICKS = 2;

    /** Between asks after the first, so a screen may not make the server rebuild a snapshot on a loop. */
    private static final int RESYNC_AFTER_TICKS = 20;

    /** Three asks and then silence: a screen may not make the server rebuild a snapshot on a loop. */
    private static final int MAX_RESYNC_REQUESTS = 3;

    /**
     * Which non-stackable groups are open (§4.13).
     *
     * <p>Kept by item rather than by resource, because the group is the item: a pickaxe group stays open while
     * the particular pickaxes inside it come and go.
     */
    private final Set<Item> expandedGroups = new HashSet<>();

    private long viewRevision = Long.MIN_VALUE;
    private String appliedQuery = "";
    private int scrollRow;

    /** The last query either side of the search sync sent, so the two boxes cannot chase each other (§9.3). */
    private String lastBridgeQuery = "";

    /**
     * The query, sort and scroll a resize is carrying across the reopen.
     *
     * <p>Applying a new grid size means a new menu — slot positions are final once built — so the screen is
     * rebuilt from scratch. Losing what you had typed at that moment would make resizing feel like a mistake,
     * so the three pieces of view state that are the player's, rather than the network's, are handed over.
     */
    private static String carriedQuery = "";

    private static TerminalView.Sort carriedSort;

    private static boolean carriedDescending;

    /** The size being dragged out, or null when no resize is in progress. */
    private @Nullable TerminalLayout dragLayout;

    public TerminalScreen(TerminalMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, menu.imageWidth(), menu.imageHeight());
        // Both labels belong to their own card now, not to a shared panel's corners: the title heads the mod's
        // card and "Inventory" heads the player's.
        this.titleLabelX = TerminalGeometry.PANEL_LEFT + TerminalGeometry.CARD_PAD;
        this.titleLabelY = TerminalGeometry.TITLE_Y;
        this.inventoryLabelX = TerminalGeometry.PANEL_LEFT + TerminalGeometry.CARD_PAD;
        this.inventoryLabelY = menu.inventoryCardTop() + TerminalGeometry.CARD_PAD;
    }

    /** §4.6 — the crafting planner, drawn over the grid when it is open. */
    private @Nullable PlannerOverlay planner;

    /** §4.10 — the Workstations view, drawn over the grid when it is open. */
    private @Nullable StationOverlay stations;

    /** §4.10 — the button that opens it, present only while the network carries a Tool Link. */
    private @Nullable Button stationButton;

    /** A Tool Link list is now asked for once when side tabs become relevant, rather than only after opening W. */
    private boolean stationListRequested;

    /** Whether clicking a grid item asks the planner about it instead of withdrawing it. */
    private boolean craftMode;

    private @Nullable Button craftButton;

    @Override
    protected void init() {
        super.init();
        this.planner = new PlannerOverlay(this.menu, this.font);
        this.stations = new StationOverlay(this.menu, this.font);

        // §7 — the icon rail: help, sort, craft mode, workstations, quick deposit. Every control on it is a
        // feature that already existed and was crowded into the panel's top row, where it competed with the
        // title and the search box for the one row that has neither to spare. A column beside the grid is space
        // nothing else wanted.
        //
        // Five tiles, not the reference's seven. The two that are missing are a settings tile — the three
        // settings it would open are client config with no screen of ours to open them in — and a jobs tile,
        // since craft mode already opens the planner by clicking the item you want. The reference asks which
        // two to cut; these are the two with nothing behind them.
        //
        // §11 — "every screen has a '?' that opens the relevant page" is the first tile, because the manual is
        // what a player looks for when nothing else on the screen has helped.
        this.addRenderableWidget(VSPanel.helpTile(this, this.railX(), this.railY(0), "quick_start"));

        this.search = new EditBox(
                this.font,
                this.leftPos + TerminalGeometry.searchLeft(this.menu.gridColumns(), SEARCH_WIDTH) + 1,
                this.topPos + TerminalGeometry.SEARCH_WELL_Y + 1,
                SEARCH_WIDTH - 2,
                SEARCH_HEIGHT,
                Component.translatable("gui.vstorage.search"));
        this.search.setBordered(false);
        this.search.setMaxLength(64);
        this.search.setHint(Component.translatable("gui.vstorage.search.hint"));

        // §7, §9.3 — two-way search sync. Opening the terminal adopts whatever the recipe viewer is already
        // filtering on, so "I was looking for redstone in JEI" carries into the terminal without retyping.
        // Behind a client option since round 4 asked for one: for anybody using the two searches for different
        // jobs at once, a box that rewrites itself from another screen is a box fighting you.
        String existing = jeiLinked() ? SearchBridge.pull() : null;
        if (existing != null && !existing.isBlank()) {
            this.search.setValue(existing);
            this.lastBridgeQuery = existing;
        }
        this.search.setResponder(this::onSearchChanged);

        if (!carriedQuery.isEmpty()) {
            // Coming back from a resize, not opening fresh.
            this.search.setValue(carriedQuery);
            carriedQuery = "";
        }

        // §9.1 — coming back from a backpack strip's swap button. Same idea as the resize above and as the JEI
        // bridge before it: a terminal that made you retype what you were already looking at would make the
        // swap feel like starting again rather than like the same view getting bigger.
        String fromStrip = vstorage.client.BackpackStripView.takeCarriedQuery();
        if (fromStrip != null) {
            this.search.setValue(fromStrip);
        }
        if (carriedSort != null) {
            this.sort = carriedSort;
            this.descending = carriedDescending;
            carriedSort = null;
        }

        // Focused on open: the first thing anybody does with a terminal is look for something. §7 has always
        // called this a toggle and round 4 asked for it — an auto-focused box swallows every keypress, the space
        // bar quick deposit is bound to included, which is a real reason to want it off.
        if (VSConfig.CLIENT.searchAutoFocus.get()) {
            this.setInitialFocus(this.search);
        }
        this.addRenderableWidget(this.search);

        // Rail tile 2 — sort. A tile is eighteen pixels, so the label is the sort's initial and its direction
        // arrow rather than its name; the tooltip carries the name and the shift gesture, which is where the
        // second axis lived before there was a rail to put it on.
        this.sortButton = Button.builder(this.sortTile(), button -> this.cycleSort())
                .bounds(this.railX(), this.railY(1), TerminalGeometry.TILE, TerminalGeometry.TILE)
                .build();
        this.refreshSortTile();
        this.addRenderableWidget(this.sortButton);

        // §4.6 — rail tile 3, the Craft toggle.
        this.craftButton = Button.builder(
                        Component.translatable("gui.vstorage.craft.toggle.short"),
                        button -> this.toggleCraftMode())
                .bounds(this.railX(), this.railY(2), TerminalGeometry.TILE, TerminalGeometry.TILE)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.craft.toggle")))
                .build();
        this.craftButton.visible = this.menu.canCraft();
        this.addRenderableWidget(this.craftButton);

        // §4.10 — rail tile 4, Workstations. Hidden the same way it always was: a network with no Tool Link has
        // nothing to list, and a button that opens an empty panel is a worse promise than no button.
        this.stationButton = Button.builder(
                        Component.translatable("gui.vstorage.stations.toggle.short"),
                        button -> this.openStations())
                .bounds(this.railX(), this.railY(3), TerminalGeometry.TILE, TerminalGeometry.TILE)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.stations.toggle")))
                .build();
        this.stationButton.visible = this.menu.hasStations();
        this.addRenderableWidget(this.stationButton);

        // §7 — rail tile 5, quick deposit. It has been a keybind since the first round and nothing on the
        // screen said so, which is the same shape of problem as the sort direction: a feature behind a gesture
        // nobody was told about. The tooltip names the key, so the tile teaches the keybind rather than
        // replacing it.
        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.deposit.short"),
                        button -> this.send(
                                TerminalActionPayload.Action.DEPOSIT_ALL, ItemResource.EMPTY, 0, false))
                .bounds(this.railX(), this.railY(4), TerminalGeometry.TILE, TerminalGeometry.TILE)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.deposit.tooltip")))
                .build());

        // §4.5 — Refill and Clear, stacked between the 3x3 and the long arrow. Both are gestures nobody would
        // guess: Clear exists because the grid persists across a close, and Refill because a recipe laid out
        // one item per slot crafts exactly once.
        if (this.menu.hasCraftingGrid()) {
            int buttonsX = this.leftPos + TerminalMenu.GRID_LEFT + NetworkCraftingGrid.GRID_BUTTONS_OFFSET_X;
            int buttonsY = this.topPos + this.menu.craftingTop() + 9;
            this.addRenderableWidget(Button.builder(
                            Component.literal("\u2193"),
                            button -> this.send(
                                    TerminalActionPayload.Action.REFILL_GRID, ItemResource.EMPTY, 0, false))
                    .bounds(buttonsX, buttonsY, 16, 16)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                            Component.translatable("gui.vstorage.craft.refill")))
                    .build());
            this.addRenderableWidget(Button.builder(
                            Component.literal("x"),
                            button -> this.send(
                                    TerminalActionPayload.Action.CLEAR_GRID, ItemResource.EMPTY, 0, false))
                    .bounds(buttonsX, buttonsY + 18, 16, 16)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                            Component.translatable("gui.vstorage.craft.clear")))
                    .build());
        }

        this.clampToWindow();
    }

    /**
     * Shrinks an over-tall grid to what this window can actually show (§7).
     *
     * <p>The default grid is eight rows, which is taller than the 240 pixels vanilla guarantees a screen — see
     * {@link TerminalLayout#DEFAULT} for why that is the right default. This is the other half of it. Without
     * this the panel hangs off both edges of a small window, and because the resize grip sits at the grid's
     * bottom-right corner it hangs off <i>below where the mouse can go</i>: the player is left with a terminal
     * they cannot read and no gesture to fix it with. A stored size too tall for the window is the same
     * situation, so this is not only about the default.
     *
     * <p>Only ever shrinks. Growing back when the window is enlarged would be this screen overwriting a size the
     * player chose by hand, and the grip is right there for that. The saved layout does get overwritten by the
     * smaller one, which is the price: a player who drags out twelve rows on a big monitor and then opens a
     * terminal in a small window keeps the small size afterwards. Better than the trap.
     *
     * <p>Runs at the end of {@code init}, which is also every window resize — that is deliberate, and it cannot
     * loop: the size it asks for fits by construction, so the {@code init} that follows finds nothing to do.
     */
    private void clampToWindow() {
        int fits = TerminalGeometry.rowsThatFit(this.height, this.menu.hasCraftingGrid());
        if (fits >= this.menu.gridRows()) {
            return;
        }
        this.requestLayout(new TerminalLayout(fits, this.menu.gridColumns()));
    }

    /**
     * Asks the server for a grid size, carrying this screen's view state across the reopen.
     *
     * <p>Applying a size builds a new menu, so the screen is thrown away and rebuilt; the query and sort are
     * the player's rather than the network's and would otherwise be lost. Shared by the resize drag and by
     * {@link #clampToWindow}, because a clamp that silently cleared your search would read as a bug rather than
     * as a fit.
     */
    private void requestLayout(TerminalLayout requested) {
        if (requested.equals(this.menu.layout())) {
            return;
        }
        carriedQuery = this.search == null ? "" : this.search.getValue();
        carriedSort = this.sort;
        carriedDescending = this.descending;
        ClientPacketDistributor.sendToServer(new TerminalLayoutPayload(this.menu.containerId, requested));
    }

    /**
     * Turns the grid from "click to withdraw" into "click to plan" (§4.6).
     *
     * <p>A mode rather than a modifier, because the two actions are not variations of each other: one takes
     * items out and one asks a question, and a shift-click that sometimes emptied a chest and sometimes opened a
     * diagram would be the worst of both.
     */
    private void toggleCraftMode() {
        this.craftMode = !this.craftMode;
        if (!this.craftMode && this.planner != null) {
            this.planner.close();
        }
    }

    /**
     * Opens the Workstations view (§4.10).
     *
     * <p>Closes the planner on the way: two overlays over one grid would be two panels drawn on top of each
     * other, and the click handling would belong to whichever was checked first rather than to what the player
     * can see.
     */
    private void openStations() {
        if (this.stations == null) {
            return;
        }
        if (this.planner != null) {
            this.planner.close();
        }
        if (this.stations.isOpen()) {
            this.stations.close();
        } else {
            this.stations.open();
        }
    }

    private void sendKeepList(KeepList keepList) {
        ClientPacketDistributor.sendToServer(new KeepListPayload(this.menu.containerId, keepList));
    }

    private Component sortLabel() {
        return Component.translatable(
                "gui.vstorage.sort",
                Component.translatable(this.sort.translationKey()),
                Component.literal(this.descending ? "▼" : "▲"));
    }

    /**
     * One button, two axes: clicking cycles the sort, and shift-clicking flips the direction.
     *
     * <p>A separate direction toggle would be a second control for something a player changes far less often
     * than the sort itself, on a screen where horizontal space is the scarce thing.
     */
    private void cycleSort() {
        if (this.minecraft != null && this.minecraft.hasShiftDown()) {
            this.descending = !this.descending;
        } else {
            this.sort = this.sort.next();
        }
        this.refreshSortTile();
        this.viewRevision = Long.MIN_VALUE;
    }

    /**
     * The sort tile's face and its tooltip, which have to be set together.
     *
     * <p>A letter and an arrow is all eighteen pixels hold, so the tooltip is where the sort's name lives — and
     * with it the shift gesture, which is the second axis nobody was told about: round 4 asked for a-z and z-a
     * and the mod already had them.
     */
    private void refreshSortTile() {
        this.sortButton.setMessage(this.sortTile());
        this.sortButton.setTooltip(
                net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.sort.tile", this.sortLabel())));
    }

    // ------------------------------------------------------------------- state

    @Override
    protected void containerTick() {
        super.containerTick();
        this.requestSyncIfStranded();
        this.syncSearchFromBridge();
        this.refreshView();
        // §7's visible station shortcuts need the list before the Workstations overlay has ever been opened.
        // Asking once on the transition avoids reading every Tool Link on each inventory-index update (§10).
        // The overlay still asks afresh whenever opened, because a workstation may have changed in the world.
        if (!this.menu.hasStations()) {
            this.stationListRequested = false;
        } else if (!this.stationListRequested) {
            this.stationListRequested = true;
            ClientPacketDistributor.sendToServer(new vstorage.network.payload.StationActionPayload(
                    this.menu.containerId,
                    vstorage.network.payload.StationActionPayload.Action.LIST,
                    0L));
        }
        if (this.planner != null) {
            this.planner.tick();
        }
        if (this.stations != null) {
            this.stations.tick();
        }
        if (this.stationButton != null) {
            // Appears when a Tool Link joins the network and goes when the last one leaves, exactly as the
            // Craft button tracks the bench. The open view closes with it, because it would be a list of
            // something the network no longer has.
            this.stationButton.visible = this.menu.hasStations();
            if (!this.menu.hasStations() && this.stations != null && this.stations.isOpen()) {
                this.stations.close();
            }
        }
        if (this.craftButton != null) {
            // The button appears the moment a bench joins the network and goes when it leaves; the mode goes
            // with it, so a network that stopped being able to craft cannot leave the grid in planning mode.
            this.craftButton.visible = this.menu.canCraft();
            this.craftButton.setMessage(toggleLabel("gui.vstorage.craft.toggle.short", this.craftMode));
            if (!this.menu.canCraft() && this.craftMode) {
                this.craftMode = false;
                if (this.planner != null) {
                    this.planner.close();
                }
            }
        }
    }

    /**
     * Asks for the list again when none has arrived (§7, §10).
     *
     * <p>The delta stream assumes the client has the first snapshot, and there was no way back from that being
     * wrong: one dropped snapshot and the terminal read "Reading the network" until it was reopened, because
     * the server had already recorded the list as sent and nothing had changed since. The screen is the only
     * side that can tell, so it is the side that asks — after a second, at most three times, and never once a
     * snapshot has landed.
     */
    private void requestSyncIfStranded() {
        if (this.menu.hasSynced()) {
            return;
        }
        this.ticksWithoutSync++;
        // Counted from the first ask rather than from zero, so the asks land at 2, 22 and 42 ticks: every one
        // of them is outside the server's own cooldown, which would otherwise refuse the second of a pair
        // eighteen ticks apart and spend one of the three tries on nothing.
        int since = this.ticksWithoutSync - FIRST_RESYNC_TICKS;
        if (since < 0 || since % RESYNC_AFTER_TICKS != 0 || this.resyncRequests >= MAX_RESYNC_REQUESTS) {
            return;
        }
        this.resyncRequests++;
        this.send(TerminalActionPayload.Action.RESYNC, ItemResource.EMPTY, 0, false);
    }

    private static Component toggleLabel(String key, boolean on) {
        return Component.translatable(key)
                .withStyle(on ? net.minecraft.ChatFormatting.WHITE : net.minecraft.ChatFormatting.DARK_GRAY);
    }

    /** The terminal's half of the sync: our query goes out to the recipe viewer as it is typed. */
    private void onSearchChanged(String query) {
        if (!jeiLinked()) {
            return;
        }
        if (!query.equals(this.lastBridgeQuery)) {
            this.lastBridgeQuery = query;
            SearchBridge.push(query);
        }
    }

    /**
     * Whether the search boxes are allowed to talk to each other (§7, §9.3).
     *
     * <p>Checked at every crossing rather than once on open, so turning the option off mid-session stops the
     * link immediately instead of at the next reopen — and so a half-linked state, where typing here pushes but
     * the poll no longer pulls, cannot exist.
     */
    private static boolean jeiLinked() {
        return VSConfig.CLIENT.jeiSearchSync.get();
    }

    /**
     * The other half: a query typed into the recipe viewer comes back here.
     *
     * <p>Polled rather than pushed because JEI has no "filter text changed" callback, and guarded by the last
     * value either side sent so the two boxes cannot chase each other in a loop.
     */
    private void syncSearchFromBridge() {
        if (this.search == null || !jeiLinked() || !SearchBridge.isConnected()) {
            return;
        }
        String external = SearchBridge.pull();
        if (external == null || external.equals(this.lastBridgeQuery)) {
            return;
        }
        this.lastBridgeQuery = external;
        this.search.setValue(external);
    }

    /** Rebuilds the filtered list, but only when the synced list or the query actually changed. */
    private void refreshView() {
        String query = this.search == null ? "" : this.search.getValue();
        if (this.viewRevision == this.menu.clientRevision() && query.equals(this.appliedQuery)) {
            return;
        }
        this.viewRevision = this.menu.clientRevision();
        this.appliedQuery = query;
        this.visible = TerminalView.build(
                this.menu.entries(),
                query,
                this.sort,
                this.descending,
                this.expandedGroups);
        this.scrollRow = Math.min(this.scrollRow, this.maxScrollRow());
    }

    private int maxScrollRow() {
        int rows = Math.ceilDiv(this.visible.size(), this.menu.gridColumns());
        return Math.max(0, rows - this.menu.gridRows());
    }

    /**
     * One grid cell and where it is on screen, for recipe viewers (§9.3).
     *
     * <p>The grid is not made of slots, so JEI cannot find what the mouse is over on its own; this is what it
     * is told instead.
     */
    public record HoveredCell(ItemResource resource, int x, int y) {}

    /**
     * The cell under the mouse, in screen coordinates, or {@code null}.
     *
     * <p><b>Whatever is drawn on top owns the answer.</b> The planner and the Workstations view are panels over
     * the grid, so asking the grid what the mouse is over while one of them is open returns an item the player
     * cannot even see — and round 4 reported the consequence as the Artisan Bench not working with JEI, because
     * the planner is the bench's crafting interface and pressing R on one of its ingredient rows looked up a
     * grid cell hidden behind the panel.
     *
     * <p>The planner answers for its own rows. The Workstations view answers with nothing: its rows are blocks
     * at coordinates rather than network items, and a recipe lookup on "Furnace at 12, 64, -8" would be JEI
     * being told about a thing that is not what the row means.
     */
    public @org.jspecify.annotations.Nullable HoveredCell hoveredCell(double mouseX, double mouseY) {
        if (this.stations != null && this.stations.isOpen()) {
            return null;
        }
        if (this.planner != null && this.planner.isOpen()) {
            PlannerOverlay.Hovered hovered = this.planner.hovered(
                    mouseX, mouseY, this.leftPos, this.topPos, this.menu.imageWidth());
            return hovered == null
                    ? null
                    : new HoveredCell(hovered.resource(), hovered.x(), hovered.y());
        }
        int index = this.cellAt(mouseX, mouseY);
        if (index < 0) {
            return null;
        }
        int column = ((int) mouseX - this.leftPos - TerminalMenu.GRID_LEFT) / TerminalMenu.CELL;
        int row = ((int) mouseY - this.topPos - TerminalMenu.GRID_TOP) / TerminalMenu.CELL;
        return new HoveredCell(
                this.visible.get(index).resource(),
                this.leftPos + TerminalMenu.GRID_LEFT + column * TerminalMenu.CELL,
                this.topPos + TerminalMenu.GRID_TOP + row * TerminalMenu.CELL);
    }

    /** The row index at a screen position, or -1 if the position is not over the grid. */
    private int cellAt(double mouseX, double mouseY) {
        int x = (int) mouseX - this.leftPos - TerminalMenu.GRID_LEFT;
        int y = (int) mouseY - this.topPos - TerminalMenu.GRID_TOP;
        if (x < 0 || y < 0) {
            return -1;
        }
        int column = x / TerminalMenu.CELL;
        int row = y / TerminalMenu.CELL;
        if (column >= this.menu.gridColumns() || row >= this.menu.gridRows()) {
            return -1;
        }
        int index = (this.scrollRow + row) * this.menu.gridColumns() + column;
        return index < this.visible.size() ? index : -1;
    }

    // ----------------------------------------------------------------- drawing

    /**
     * The cards, the wells and the slot sprites (§7).
     *
     * <p><b>Several tiles, not one panel.</b> Every frame drawn here is its own card: the mod's, the player's,
     * the scrollbar's and each workstation's. The old screen was one slab whose width governed both halves, so
     * a nine-wide grid gave the player's inventory a strip with fourteen pixels of nothing in it and a
     * sixteen-wide grid gave it a hundred and forty. Two cards cannot disagree about a width they do not share.
     */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        super.extractBackground(graphics, mouseX, mouseY, partial);

        int columns = this.menu.gridColumns();
        int rows = this.menu.gridRows();
        int panelLeft = this.leftPos + TerminalGeometry.PANEL_LEFT;
        int panelWidth = this.menu.panelWidth();

        // The mod's card: the title row, the search box, the grid and the status strip.
        VSPanel.panel(graphics, panelLeft, this.topPos, panelWidth, this.menu.panelCardHeight());
        VSPanel.inset(
                graphics,
                this.leftPos + TerminalGeometry.searchLeft(columns, SEARCH_WIDTH) - 1,
                this.topPos + TerminalGeometry.SEARCH_WELL_Y - 1,
                SEARCH_WIDTH + 2,
                SEARCH_HEIGHT + 2);

        // The grid's own well contains nothing but the grid — the scrollbar moved out to a card of its own,
        // which is what makes the well read as the list rather than as the list and its furniture.
        VSPanel.inset(
                graphics,
                this.leftPos + TerminalMenu.GRID_LEFT - TerminalGeometry.WELL_PAD,
                this.topPos + TerminalGeometry.GRID_WELL_TOP,
                columns * TerminalMenu.CELL + TerminalGeometry.WELL_PAD * 2,
                rows * TerminalMenu.CELL + TerminalGeometry.WELL_PAD * 2);
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                VSPanel.slot(
                        graphics,
                        this.leftPos + TerminalMenu.GRID_LEFT + column * TerminalMenu.CELL,
                        this.topPos + TerminalMenu.GRID_TOP + row * TerminalMenu.CELL);
            }
        }

        if (this.menu.hasCraftingGrid()) {
            this.drawCraftingSection(graphics, panelLeft, panelWidth, rows);
        }

        this.drawInventoryCard(graphics);
        this.drawKeepTiles(graphics, mouseX, mouseY);
        this.drawEquipmentCard(graphics);
        this.drawScrollCard(graphics);
        this.drawStationTiles(graphics, mouseX, mouseY);
        this.drawGrip(graphics);

        for (int i = 0; i < this.menu.slots.size(); i++) {
            VSPanel.slot(
                    graphics,
                    this.leftPos + this.menu.slots.get(i).x,
                    this.topPos + this.menu.slots.get(i).y);
        }
    }

    /**
     * The 3x3's own well and the long arrow into the result (§4.5).
     *
     * <p>A section rather than three rows floating between the grid and the inventory. It used to be exactly
     * that — nine slots with nothing saying where the network ended and the workbench began, which reads as a
     * short shelf of the network rather than as a bench.
     */
    private void drawCraftingSection(GuiGraphicsExtractor graphics, int panelLeft, int panelWidth, int rows) {
        int wellTop = this.topPos + TerminalGeometry.craftingWellTop(rows);
        int wellLeft = panelLeft + TerminalGeometry.CARD_PAD;
        VSPanel.inset(
                graphics,
                wellLeft,
                wellTop,
                panelWidth - TerminalGeometry.CARD_PAD * 2,
                3 * TerminalMenu.CELL + TerminalGeometry.WELL_PAD * 2);

        // The arrow is what makes the gap between the nine and the result mean "and this comes out" rather
        // than "and here is another grid".
        int arrowX = this.leftPos + TerminalMenu.GRID_LEFT + NetworkCraftingGrid.ARROW_OFFSET_X;
        int arrowY = this.topPos + this.menu.craftingTop() + 26;
        graphics.fill(arrowX, arrowY, arrowX + NetworkCraftingGrid.ARROW_WIDTH - 6, arrowY + 3, VSPanel.SHADOW);
        for (int i = 0; i < 5; i++) {
            graphics.fill(
                    arrowX + NetworkCraftingGrid.ARROW_WIDTH - 6 + i,
                    arrowY - 4 + i,
                    arrowX + NetworkCraftingGrid.ARROW_WIDTH - 5 + i,
                    arrowY + 7 - i,
                    VSPanel.SHADOW);
        }
    }

    /**
     * The player's own card: a header row and two wells of slots, with keep-list icons beside it.
     *
     * <p>Nine slots wide whatever the grid is doing, which is the whole point of it being a second card.
     */
    private void drawInventoryCard(GuiGraphicsExtractor graphics) {
        int left = this.leftPos + TerminalGeometry.PANEL_LEFT;
        int top = this.topPos + this.menu.inventoryCardTop();
        int width = TerminalGeometry.inventoryCardWidth();
        VSPanel.panel(graphics, left, top, width, TerminalGeometry.INVENTORY_CARD_HEIGHT);

        int wellLeft = left + TerminalGeometry.CARD_PAD;
        int wellWidth = width - TerminalGeometry.CARD_PAD * 2;
        int firstRow = this.topPos + this.menu.inventoryTop();
        VSPanel.inset(
                graphics,
                wellLeft,
                firstRow - TerminalGeometry.WELL_PAD,
                wellWidth,
                3 * TerminalMenu.CELL + TerminalGeometry.WELL_PAD * 2);
        // The hotbar's well shares a border with the one above it: vanilla puts the hotbar 58 pixels below the
        // first row and that number is not ours, so a gap wide enough to read would put the well two pixels off
        // its own slots.
        VSPanel.inset(
                graphics,
                wellLeft,
                firstRow + 56,
                wellWidth,
                TerminalMenu.CELL + TerminalGeometry.WELL_PAD * 2);
    }

    /** Helmet, pickaxe, torch: armour, hotbar, offhand kept during quick deposit. */
    private void drawKeepTiles(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        KeepList keep = this.menu.keepList();
        boolean[] selected = {keep.keepArmour(), keep.keepHotbar(), keep.keepOffhand()};
        ItemStack[] icons = {
            new ItemStack(Items.GOLDEN_HELMET),
            new ItemStack(Items.DIAMOND_PICKAXE),
            new ItemStack(Items.TORCH)
        };
        int x = this.leftPos + TerminalGeometry.keepRailLeft(this.menu.gridColumns());
        for (int index = 0; index < icons.length; index++) {
            int y = this.keepTileTop(index);
            VSPanel.sideTab(graphics, x, y, TerminalGeometry.TILE, selected[index],
                    this.keepTileAt(mouseX, mouseY) == index);
            graphics.item(icons[index], x + 1, y + 1);
            if (!selected[index]) {
                graphics.fill(x + 1, y + 1, x + TerminalGeometry.TILE - 1,
                        y + TerminalGeometry.TILE - 1, 0x55000000);
            }
        }
    }

    private int keepTileTop(int index) {
        return this.topPos + this.menu.inventoryCardTop() + TerminalGeometry.CARD_PAD
                + index * (TerminalGeometry.TILE + TerminalGeometry.GAP);
    }

    private int keepTileAt(double mouseX, double mouseY) {
        int x = this.leftPos + TerminalGeometry.keepRailLeft(this.menu.gridColumns());
        if (mouseX < x || mouseX >= x + TerminalGeometry.TILE) {
            return -1;
        }
        for (int index = 0; index < 3; index++) {
            int y = this.keepTileTop(index);
            if (mouseY >= y && mouseY < y + TerminalGeometry.TILE) {
                return index;
            }
        }
        return -1;
    }

    private boolean clickKeepTile(double mouseX, double mouseY) {
        int index = this.keepTileAt(mouseX, mouseY);
        if (index < 0) {
            return false;
        }
        KeepList keep = this.menu.keepList();
        this.sendKeepList(switch (index) {
            case 0 -> keep.withArmour(!keep.keepArmour());
            case 1 -> keep.withHotbar(!keep.keepHotbar());
            default -> keep.withOffhand(!keep.keepOffhand());
        });
        return true;
    }

    /**
     * The worn gear, in a narrow card under the icon rail (§7).
     *
     * <p>No header, unlike every other card on this screen. Vanilla's empty-slot sprites already name all five
     * — a helmet outline, a chestplate, leggings, boots, a shield — and a word above them would be a word for
     * something the picture says better. It is also the only way the card fits: a header line is eleven pixels
     * and the card has exactly the inventory card's height to work in before the whole composition grows and
     * the item grid loses a row.
     */
    private void drawEquipmentCard(GuiGraphicsExtractor graphics) {
        int left = this.leftPos + TerminalGeometry.EQUIP_LEFT;
        int top = this.topPos + this.menu.inventoryCardTop();
        VSPanel.panel(graphics, left, top, TerminalGeometry.EQUIP_WIDTH, TerminalGeometry.EQUIP_HEIGHT);
        VSPanel.inset(
                graphics,
                left + TerminalGeometry.EQUIP_PAD,
                top + TerminalGeometry.EQUIP_PAD,
                TerminalGeometry.EQUIP_WIDTH - TerminalGeometry.EQUIP_PAD * 2,
                TerminalGeometry.EQUIP_HEIGHT - TerminalGeometry.EQUIP_PAD * 2);
    }

    /**
     * The scrollbar, in a card of its own beside the grid (§7).
     *
     * <p>Outside the grid's well rather than inside it, which is the reference layout's idea and a real
     * improvement on its own terms: the well then contains exactly the list, and the bar is a thing you reach
     * for beside it rather than a strip competing with the last column of items.
     */
    private void drawScrollCard(GuiGraphicsExtractor graphics) {
        int rows = this.menu.gridRows();
        int left = this.leftPos + TerminalGeometry.rightLeft(this.menu.gridColumns());
        int top = this.topPos + TerminalGeometry.GRID_WELL_TOP;
        int height = rows * TerminalMenu.CELL + TerminalGeometry.WELL_PAD * 2;
        VSPanel.panel(graphics, left, top, TerminalGeometry.TILE, height);

        int trackWidth = VSPanel.SCROLLBAR_WIDTH + 2;
        int trackX = left + (TerminalGeometry.TILE - trackWidth) / 2;
        VSPanel.inset(graphics, trackX, top + TerminalGeometry.WELL_PAD, trackWidth, rows * TerminalMenu.CELL);

        // Through VSPanel.scrollbar, so the grid's bar is the same object as every list's in the mod. It also
        // disappears when there is nothing to scroll, which the hand-rolled version did not: it drew a
        // full-height knob instead, which looks like a scrollbar you could drag and is the same lie a list with
        // no bar at all tells the other way round.
        int listRows = Math.ceilDiv(this.visible.size(), this.menu.gridColumns());
        VSPanel.scrollbar(
                graphics,
                trackX + 1,
                top + TerminalGeometry.WELL_PAD,
                rows * TerminalMenu.CELL,
                listRows,
                rows,
                this.scrollRow);
    }

    /**
     * Crafting first, then adopted Tool Link stations, under the scrollbar's card (§4.10).
     *
     * <p>Workstations were behind a button that opened a list, which is one click too many for the thing they
     * exist to be: a furnace you can reach from where you are standing. Three get a tile when Crafting occupies
     * the first spot; otherwise four do. The list button still exposes the rest and empty or unloaded links.
     *
     * <p>Drawn rather than built as buttons because a tile's face is the station's own item icon, and because
     * the list they come from arrives after {@code init} has run.
     */
    private void drawStationTiles(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int left = this.stationTabsLeft();
        int top = this.stationTilesTop();
        if (this.menu.hasCraftingGrid()) {
            boolean hovered = this.overSideTab(mouseX, mouseY, top);
            VSPanel.sideTab(graphics, left, top, TerminalGeometry.TILE, true, hovered);
            graphics.item(new ItemStack(net.minecraft.world.item.Items.CRAFTING_TABLE), left + 1, top + 1);
        }
        List<StationEntry> rows = this.menu.stations();
        if (!this.menu.hasStations() || rows == null || rows.isEmpty()) {
            return;
        }
        int drawn = 0;
        for (StationEntry row : rows) {
            if (drawn >= this.maxStationShortcuts()) {
                return;
            }
            if (!row.linked() || !row.loaded()) {
                // A tile is a shortcut, and a shortcut to nothing is worse than no shortcut. The list says why.
                continue;
            }
            int y = top + (drawn + this.craftingTabOffset()) * (TerminalGeometry.TILE + TerminalGeometry.GAP);
            VSPanel.sideTab(graphics, left, y, TerminalGeometry.TILE, false, this.overSideTab(mouseX, mouseY, y));
            graphics.item(row.icon().toStack(1), left + 1, y + 1);
            if (!StationOverlay.withinReach(row)) {
                graphics.fill(left + 1, y + 1, left + TerminalGeometry.TILE - 1, y + TerminalGeometry.TILE - 1,
                        0x66000000);
            }
            drawn++;
        }
    }

    private int craftingTabOffset() {
        return this.menu.hasCraftingGrid() ? 1 : 0;
    }

    private int maxStationShortcuts() {
        return MAX_SIDE_TABS - this.craftingTabOffset();
    }

    private boolean overSideTab(double mouseX, double mouseY, int y) {
        int x = this.stationTabsLeft();
        return mouseX >= x && mouseX < x + TerminalGeometry.TILE
                && mouseY >= y && mouseY < y + TerminalGeometry.TILE;
    }

    private int stationTabsLeft() {
        return this.leftPos + TerminalGeometry.stationTabsLeft(
                this.menu.gridColumns(), this.menu.hasCraftingGrid());
    }

    /** Where the workstation tiles start: under the scrollbar's card, in the same column. */
    private int stationTilesTop() {
        return this.topPos
                + TerminalGeometry.GRID_WELL_TOP
                + this.menu.gridRows() * TerminalMenu.CELL
                + TerminalGeometry.WELL_PAD * 2
                + TerminalGeometry.GAP;
    }

    /** The rail's column, in screen coordinates. */
    private int railX() {
        return this.leftPos + TerminalGeometry.RAIL_LEFT;
    }

    /** The nth rail tile's top edge. Aligned with the grid, so the rail reads as part of the same object. */
    private int railY(int index) {
        return this.topPos
                + TerminalGeometry.GRID_TOP
                + index * (TerminalGeometry.TILE + TerminalGeometry.GAP);
    }

    /** The sort tile's face: the sort's initial and the direction arrow, which is all eighteen pixels hold. */
    private Component sortTile() {
        return Component.translatable(this.sort.translationKey() + ".short")
                .append(Component.literal(this.descending ? "\u25bc" : "\u25b2"));
    }

    /**
     * The resize handle, and the outline of the size a drag is about to ask for (§7).
     *
     * <p>The outline is what makes a resize that only applies on release feel immediate: you are choosing a
     * size and watching it, and the reopen that actually applies it happens once, at the end, instead of forty
     * times on the way there.
     */
    private void drawGrip(GuiGraphicsExtractor graphics) {
        int x = this.leftPos + this.gripX();
        int y = this.topPos + this.gripY();
        for (int i = 0; i < 3; i++) {
            int offset = i * 3;
            graphics.fill(x + offset, y + GRIP - offset - 2, x + GRIP - offset, y + GRIP - offset - 1, VSPanel.SHADOW);
        }

        TerminalLayout dragged = this.dragLayout;
        if (dragged == null) {
            return;
        }
        // The grid, not the whole composition. Outlining the window — inventory card included — was technically
        // the size the terminal would become, and it read as "your inventory is about to resize", which is not a
        // thing that can happen. The grid is what the drag is choosing.
        graphics.outline(
                this.leftPos + TerminalMenu.GRID_LEFT,
                this.topPos + TerminalMenu.GRID_TOP,
                dragged.columns() * TerminalMenu.CELL,
                dragged.rows() * TerminalMenu.CELL,
                0xFFFFFFFF);
    }

    /**
     * A corner mark on every inventory slot holding a pinned item (§7).
     *
     * <p>Quick deposit is one key away, so what it will not take has to be visible without hovering anything:
     * the mark is the answer to "will Space eat this".
     *
     * <p><b>Drawn from the tooltip pass, not the background one.</b> It used to be drawn in
     * {@code extractBackground} — before the slot sprites and long before the items — so every mark was painted
     * over twice and the first test round reported it as "amber corner doesn't appear but doesn't deposit": the
     * behaviour was right and the only thing missing was the pixel that says so. This pass runs above
     * everything, which is the only place a mark on top of an item can go.
     *
     * <p><b>Both halves of the keep list, not one.</b> This asked only {@link KeepList#keeps(ItemStack)} — pins
     * and the {@code never_deposit} tag — while the server's quick deposit skips a slot if <em>either</em> that
     * or {@link KeepList#keepsSlot} says so. With "keep hotbar" on, every hotbar slot was therefore protected
     * and none of them was marked, which is the same shape of bug as the one above: the behaviour was right and
     * the pixel that explains it was missing. The two reasons deliberately draw the same mark, because the
     * question a player is asking is "will Space eat this" and not "which rule spared it".
     *
     * <p>Only the player's own slots can be kept, so a crafting-grid slot is skipped by the container check
     * rather than by a slot-number range — the grid's container is not the inventory, and asking the object
     * cannot drift the way a hardcoded range would.
     */
    private void drawPins(GuiGraphicsExtractor graphics) {
        KeepList keep = this.menu.keepList();
        for (Slot slot : this.menu.slots) {
            if (!slot.hasItem()) {
                continue;
            }
            boolean kept = keep.keeps(slot.getItem())
                    || (slot.container instanceof Inventory inventory
                            && keep.keepsSlot(inventory, slot.getSlotIndex()));
            if (kept) {
                int x = this.leftPos + slot.x;
                int y = this.topPos + slot.y;
                graphics.fill(x + 13, y - 1, x + 17, y + 3, 0xFFE0A030);
            }
        }
    }

    /**
     * Item icons, counts and the empty-state message.
     *
     * <p>Drawn here rather than in the background pass because {@code extractLabels} runs inside the screen's
     * translated pose, so everything is in GUI-relative coordinates and stays correct if the panel moves.
     */
    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        // Clipped, because the title shares its row with the search box: the card is as wide as the grid, and
        // at nine columns "Crafting Terminal" and a hundred-pixel box do not both fit at their full lengths.
        graphics.text(
                this.font,
                VSPanel.clip(
                        this.font,
                        this.craftMode
                                ? Component.translatable("gui.vstorage.title.craft_mode")
                                : this.title,
                        TerminalGeometry.searchLeft(this.menu.gridColumns(), SEARCH_WIDTH)
                                - this.titleLabelX
                                - 4),
                this.titleLabelX,
                this.titleLabelY,
                VSPanel.LABEL,
                false);
        graphics.text(
                this.font,
                this.playerInventoryTitle,
                this.inventoryLabelX,
                this.inventoryLabelY,
                VSPanel.LABEL,
                false);
        this.drawStatusStrip(graphics);
        if (this.menu.hasCraftingGrid()) {
            this.drawCraftingHeader(graphics);
        }

        if (!this.menu.hasSynced()) {
            if (!this.loggedStuck) {
                // Drawn once per screen, so a report of "stuck on reading the network" carries the state that
                // makes it diagnosable rather than needing a second round of questions.
                this.loggedStuck = true;
                // The menu the payload handler will look for is the player's *open* menu, not this screen's
                // field, and a snapshot that names a container the client has moved on from is dropped without
                // a word (VSPayloads#menu). So the two are printed side by side: if they disagree, that is the
                // bug, and if they agree the packet never reached the client at all.
                net.minecraft.client.player.LocalPlayer local = net.minecraft.client.Minecraft.getInstance().player;
                net.minecraft.world.inventory.AbstractContainerMenu open =
                        local == null ? null : local.containerMenu;
                vstorage.VanillaStorage.LOGGER.info(
                        "Terminal screen has no sync yet: menu {}, revision {}, crafting {}, open menu {} id {},"
                                + " same instance {}",
                        this.menu.containerId,
                        this.menu.clientRevision(),
                        this.menu.hasCraftingGrid(),
                        open == null ? "none" : open.getClass().getSimpleName(),
                        open == null ? -1 : open.containerId,
                        open == this.menu);
            }
            // The first packet is one tick away. Drawing "nothing stored yet" until it lands would be a
            // statement about the network rather than about the connection, and it is not true yet.
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.empty.loading"),
                    this.gridCentreX(),
                    this.gridCentreY(),
                    VSPanel.LABEL);
            return;
        }
        if (this.menu.clientStatus() != NetworkStatus.ACTIVE) {
            this.drawEmptyState(graphics);
            return;
        }
        if (this.visible.isEmpty()) {
            graphics.centeredText(
                    this.font,
                    Component.translatable(
                            this.appliedQuery.isBlank()
                                    ? "gui.vstorage.empty.network"
                                    : "gui.vstorage.empty.search"),
                    this.gridCentreX(),
                    this.gridCentreY(),
                    VSPanel.LABEL);
            return;
        }

        for (int row = 0; row < this.menu.gridRows(); row++) {
            for (int column = 0; column < this.menu.gridColumns(); column++) {
                int index = (this.scrollRow + row) * this.menu.gridColumns() + column;
                if (index >= this.visible.size()) {
                    return;
                }

                TerminalCell cell = this.visible.get(index);
                NetworkItemEntry entry = cell.entry();
                int x = TerminalMenu.GRID_LEFT + column * TerminalMenu.CELL;
                int y = TerminalMenu.GRID_TOP + row * TerminalMenu.CELL;

                ItemStack stack = entry.resource().toStack(1);
                graphics.item(stack, x, y);
                graphics.itemDecorations(this.font, stack, x, y, VSPanel.shortCount(cell.total()));

                if (cell.isGroup()) {
                    // §4.13 — a hundred looted axes are one row with a corner marker, not a hundred rows. Open
                    // it and the members appear under it, still in the grid, still one click from a withdrawal.
                    graphics.fill(x, y, x + 3, y + 3, cell.expanded() ? 0xFFFFD24A : 0xFF8B8B8B);
                }

                // §3.3 — an item that only exists in unloaded chunks is listed, but marked, because clicking it
                // would do nothing and a row that looks available and is not is worse than no row.
                if (entry.availableNow() <= 0) {
                    graphics.fill(x, y, x + 16, y + 16, 0x66000000);
                }
            }
        }
    }

    /**
     * The line under the grid: how much of the network you are looking at, and what is qualifying it (§7).
     *
     * <p>The screen had nowhere to say "you are seeing 40 of 312 item types because of what you typed", and
     * that is the one number a search box makes a player want. The chips on the right are the conditions that
     * change what the grid means — a filter is on, part of the network is unreachable, a bench is present —
     * because each of them is a reason the grid is not simply "everything you own".
     */
    private void drawStatusStrip(GuiGraphicsExtractor graphics) {
        if (!this.menu.hasSynced()) {
            return;
        }
        int y = TerminalGeometry.statusY(this.menu.gridRows());
        int total = this.menu.entries().size();
        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.status.types", this.visible.size(), total),
                TerminalMenu.GRID_LEFT,
                y,
                VSPanel.TEXT_DIM,
                false);

        List<Component> chips = new ArrayList<>(3);
        if (!this.appliedQuery.isBlank()) {
            chips.add(Component.translatable("gui.vstorage.status.filtered"));
        }
        long offline = this.menu.entries().stream().mapToLong(NetworkItemEntry::offline).sum();
        if (offline > 0) {
            chips.add(Component.translatable("gui.vstorage.status.offline", VSPanel.shortCount(offline)));
        }
        if (this.menu.canCraft()) {
            chips.add(Component.translatable("gui.vstorage.status.bench"));
        }
        if (chips.isEmpty()) {
            return;
        }

        // Right-aligned and drawn backwards, so the strip's left-hand sentence keeps its position while the
        // chips come and go. A chip appearing must not push the count sideways.
        int right = TerminalMenu.GRID_LEFT + this.menu.gridColumns() * TerminalMenu.CELL;
        for (int i = chips.size() - 1; i >= 0; i--) {
            Component chip = chips.get(i);
            int width = this.font.width(chip);
            right -= width;
            graphics.text(
                    this.font,
                    chip,
                    right,
                    y,
                    i == 1 && offline > 0 ? VSPanel.WARN : VSPanel.TEXT_DIM,
                    false);
            right -= 6;
        }
    }

    /** §4.5 — the Crafting section's own header, over its well. */
    private void drawCraftingHeader(GuiGraphicsExtractor graphics) {
        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.craft.section"),
                TerminalMenu.GRID_LEFT,
                TerminalGeometry.craftingHeaderY(this.menu.gridRows()),
                this.menu.gridColumns() * TerminalMenu.CELL);
    }

    /** §7 — an empty screen says what to do about it rather than just being empty. */
    private void drawEmptyState(GuiGraphicsExtractor graphics) {
        String key = this.menu.clientStatus() == NetworkStatus.HUB_CONFLICT
                ? "gui.vstorage.empty.conflict"
                : "gui.vstorage.empty.no_hub";
        graphics.centeredText(
                this.font,
                Component.translatable(key),
                this.gridCentreX(),
                this.gridCentreY(),
                VSPanel.LABEL);
    }

    /** The middle of the grid's well, which is where every empty state is centred. */
    private int gridCentreX() {
        return TerminalMenu.GRID_LEFT + this.menu.gridColumns() * TerminalMenu.CELL / 2;
    }

    private int gridCentreY() {
        return TerminalMenu.GRID_TOP + this.menu.gridRows() * TerminalMenu.CELL / 2 - 4;
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractTooltip(graphics, mouseX, mouseY);
        // Above the items, and before any of the early returns below: a pin mark is not a tooltip and must not
        // disappear because a dialog happens to be open.
        this.drawPins(graphics);

        ReserveWarningPayload warning = this.menu.pendingReserveWarning();
        if (warning != null) {
            this.drawReserveWarning(graphics, warning);
            return;
        }

        // §4.10 — the Workstations view, drawn here for the same reason and above the planner in the same way
        // the planner is above the grid: whatever is open owns the frame.
        if (this.stations != null && this.stations.isOpen()) {
            this.stations.draw(graphics, mouseX, mouseY, this.leftPos, this.topPos);
            return;
        }

        // §4.6 — the planner sits above the grid and owns the frame while it is open. Drawn from here for the
        // same reason the reserve dialog is: this pass runs outside the panel's translation and above the slots.
        if (this.planner != null && this.planner.isOpen()) {
            this.planner.draw(graphics, this.leftPos, this.topPos, this.menu.imageWidth());
            PlannerOverlay.Hovered hovered =
                    this.planner.hovered(mouseX, mouseY, this.leftPos, this.topPos, this.menu.imageWidth());
            if (hovered != null) {
                graphics.setTooltipForNextFrame(
                        this.font,
                        List.of(hovered.resource().getHoverName()),
                        Optional.empty(),
                        mouseX,
                        mouseY);
            }
            return;
        }

        int keepTile = this.keepTileAt(mouseX, mouseY);
        if (keepTile >= 0) {
            KeepList keep = this.menu.keepList();
            boolean selected = switch (keepTile) {
                case 0 -> keep.keepArmour();
                case 1 -> keep.keepHotbar();
                default -> keep.keepOffhand();
            };
            String key = switch (keepTile) {
                case 0 -> "gui.vstorage.keep.armour";
                case 1 -> "gui.vstorage.keep.hotbar";
                default -> "gui.vstorage.keep.offhand";
            };
            graphics.setTooltipForNextFrame(
                    this.font,
                    List.of(Component.translatable(key),
                            Component.translatable(selected ? "gui.vstorage.keep.on" : "gui.vstorage.keep.off")
                                    .withStyle(net.minecraft.ChatFormatting.GRAY)),
                    Optional.empty(), mouseX, mouseY);
            return;
        }

        if (this.menu.hasCraftingGrid() && this.overSideTab(mouseX, mouseY, this.stationTilesTop())) {
            graphics.setTooltipForNextFrame(
                    this.font,
                    List.of(Component.translatable("gui.vstorage.craft.tab.tooltip")),
                    Optional.empty(),
                    mouseX,
                    mouseY);
            return;
        }
        StationEntry station = this.stationTileAt(mouseX, mouseY);
        if (station != null) {
            net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.of(station.stationPos());
            List<Component> lines = new ArrayList<>();
            lines.add(station.icon().toStack(1).getHoverName());
            lines.add(Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ())
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            if (!StationOverlay.withinReach(station)) {
                lines.add(Component.translatable("gui.vstorage.stations.tab.too_far")
                        .withStyle(net.minecraft.ChatFormatting.RED));
            }
            graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
            return;
        }

        int index = this.cellAt(mouseX, mouseY);
        if (index < 0) {
            return;
        }

        TerminalCell cell = this.visible.get(index);
        NetworkItemEntry entry = cell.entry();

        // The item's own tooltip first — enchantments, durability, lore, everything a chest slot would show.
        // The grid is not made of slots (see TerminalMenu), so none of that arrives for free, and the first test
        // round asked for it by name: withdrawing "that pickaxe, not a pickaxe" is only possible if you can see
        // which pickaxe it is. Our own counts go underneath.
        ItemStack hovered = entry.resource().toStack(1);
        List<Component> lines = new ArrayList<>(
                this.minecraft == null ? List.of(hovered.getHoverName()) : getTooltipFromItem(this.minecraft, hovered));
        lines.add(Component.translatable("gui.vstorage.tooltip.stored", VSPanel.fullCount(cell.total()))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        if (cell.isGroup()) {
            // The count above is the group's, so the tooltip has to say that it is a group — otherwise "12
            // stored" on a picture of one pickaxe reads as a lie.
            lines.add(Component.translatable("gui.vstorage.tooltip.group", cell.members().size())
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        if (entry.reserved() > 0) {
            lines.add(Component.translatable("gui.vstorage.tooltip.reserved", VSPanel.fullCount(entry.reserved()))
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        if (entry.offline() > 0) {
            lines.add(Component.translatable("gui.vstorage.tooltip.offline", VSPanel.fullCount(entry.offline()))
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        // §7's withdraw gestures, on the thing they act on. There are five of them, one is modifier-only, and
        // none of them is written anywhere a player looks — which is how round 4 arrived at "there is no way to
        // take 1 item" about a grid that has one. A group header gets no hint line because clicking it opens
        // the pile rather than withdrawing anything.
        if (!cell.isGroup()) {
            lines.add(Component.translatable("gui.vstorage.tooltip.gestures")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
    }

    /**
     * The reserve confirmation of §5.3, drawn over the grid.
     *
     * <p>Deliberately blocking: while it is up, clicks go to it and not to the grid. A confirmation you can
     * click past by accident is not a confirmation.
     */
    private void drawReserveWarning(GuiGraphicsExtractor graphics, ReserveWarningPayload warning) {
        graphics.nextStratum();
        int width = 180;
        int height = 62;
        int x = this.leftPos + (this.imageWidth - width) / 2;
        int y = this.topPos + 50;

        VSPanel.panel(graphics, x, y, width, height);
        graphics.centeredText(
                this.font,
                Component.translatable("gui.vstorage.reserve.title"),
                x + width / 2,
                y + 8,
                VSPanel.LABEL);
        graphics.textWithWordWrap(
                this.font,
                Component.translatable(
                        "gui.vstorage.reserve.body",
                        warning.resource().getHoverName(),
                        VSPanel.fullCount(warning.reserve()),
                        VSPanel.fullCount(warning.wouldLeave())),
                x + 6,
                y + 20,
                width - 12,
                VSPanel.LABEL);
        graphics.centeredText(
                this.font,
                Component.translatable("gui.vstorage.reserve.keys"),
                x + width / 2,
                y + height - 12,
                VSPanel.LABEL);
    }

    // ------------------------------------------------------------------- input

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.stations != null && this.stations.isOpen()
                && this.stations.contains(mouseX, mouseY, this.leftPos, this.topPos)) {
            return this.stations.scroll(scrollY);
        }
        if (this.planner != null && this.planner.isOpen()) {
            return this.planner.scroll(scrollY);
        }
        if (scrollY != 0.0 && this.cellAtOrGrid(mouseX, mouseY)) {
            this.scrollRow = Math.clamp(this.scrollRow - (int) Math.signum(scrollY), 0, this.maxScrollRow());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /**
     * Opens the workstation whose tile was clicked, or says the click was not on one.
     *
     * <p>The server re-checks that the station really is on this network before it opens anything, so this is a
     * request rather than a decision — the same arrangement the Workstations list has used since §4.10 shipped.
     */
    private @Nullable StationEntry stationTileAt(double mouseX, double mouseY) {
        List<StationEntry> rows = this.menu.stations();
        if (!this.menu.hasStations() || rows == null || rows.isEmpty()) {
            return null;
        }
        int left = this.stationTabsLeft();
        if (mouseX < left || mouseX >= left + TerminalGeometry.TILE) {
            return null;
        }
        int top = this.stationTilesTop();
        int drawn = 0;
        for (StationEntry row : rows) {
            if (drawn >= this.maxStationShortcuts()) {
                return null;
            }
            if (!row.linked() || !row.loaded()) {
                continue;
            }
            int y = top + (drawn + this.craftingTabOffset()) * (TerminalGeometry.TILE + TerminalGeometry.GAP);
            if (mouseY >= y && mouseY < y + TerminalGeometry.TILE) {
                return row;
            }
            drawn++;
        }
        return null;
    }

    private boolean clickStationTile(double mouseX, double mouseY) {
        StationEntry row = this.stationTileAt(mouseX, mouseY);
        if (row == null) {
            return false;
        }
        if (StationOverlay.withinReach(row)) {
            ClientPacketDistributor.sendToServer(new vstorage.network.payload.StationActionPayload(
                    this.menu.containerId,
                    vstorage.network.payload.StationActionPayload.Action.OPEN,
                    row.stationPos()));
        }
        return true;
    }

    /** The selected Crafting tab returns from a planner or station list to the 3×3 section. */
    private boolean clickCraftingTab(double mouseX, double mouseY) {
        if (!this.menu.hasCraftingGrid() || !this.overSideTab(mouseX, mouseY, this.stationTilesTop())) {
            return false;
        }
        this.craftMode = false;
        if (this.planner != null) {
            this.planner.close();
        }
        if (this.stations != null) {
            this.stations.close();
        }
        return true;
    }

    /** Whether the position is anywhere over the grid's well, including its empty cells. */
    private boolean cellAtOrGrid(double mouseX, double mouseY) {
        int x = (int) mouseX - this.leftPos - TerminalMenu.GRID_LEFT;
        int y = (int) mouseY - this.topPos - TerminalMenu.GRID_TOP;
        return x >= 0
                && y >= 0
                && x < this.menu.gridColumns() * TerminalMenu.CELL
                && y < this.menu.gridRows() * TerminalMenu.CELL;
    }

    /**
     * Where the resize grip sits: the mod card's own bottom-right corner.
     *
     * <p>It used to be under the scrollbar, and the scrollbar is now a card of its own. Inside the grid's well
     * would have been the other obvious answer and is worse: the grip would be drawn on top of the last item in
     * the list, and the corner it marks would be a corner you cannot click without clicking an item.
     */
    private int gripX() {
        return TerminalGeometry.PANEL_LEFT + this.menu.panelWidth() - GRIP - 2;
    }

    private int gripY() {
        return this.menu.panelCardHeight() - GRIP - 2;
    }

    private boolean overGrip(double mouseX, double mouseY) {
        int x = (int) mouseX - this.leftPos - this.gripX();
        int y = (int) mouseY - this.topPos - this.gripY();
        return x >= 0 && y >= 0 && x < GRIP + 2 && y < GRIP + 2;
    }

    /** The size the current drag is asking for: one column per cell width, one row per cell height. */
    private TerminalLayout layoutForDrag(double mouseX, double mouseY) {
        int width = (int) mouseX - this.leftPos - TerminalMenu.GRID_LEFT;
        int height = (int) mouseY - this.topPos - TerminalMenu.GRID_TOP;
        return new TerminalLayout(
                Math.round((float) height / TerminalMenu.CELL),
                Math.round((float) width / TerminalMenu.CELL));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (this.overGrip(event.x(), event.y())) {
            this.dragLayout = this.menu.layout();
            return true;
        }
        // Clicking anywhere that is not the search box drops its focus. The box auto-focuses on open, which is
        // right for the common case of opening a terminal to look for something, but a box you cannot leave
        // swallows every key the rest of the screen wants — including the space bar.
        if (this.search != null && this.search.isFocused() && !this.search.isMouseOver(event.x(), event.y())) {
            this.search.setFocused(false);
            this.setFocused(null);
        }
        if (this.menu.pendingReserveWarning() != null) {
            // The dialog owns every click while it is up; clicking elsewhere cancels rather than confirms.
            this.menu.setPendingReserveWarning(null);
            return true;
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && this.clickKeepTile(event.x(), event.y())) {
            return true;
        }
        if (this.clickCraftingTab(event.x(), event.y())) {
            return true;
        }
        if (this.clickStationTile(event.x(), event.y())) {
            return true;
        }
        if (this.stations != null && this.stations.isOpen()) {
            if (this.stations.click(event.x(), event.y(), this.leftPos, this.topPos)) {
                return true;
            }
        }
        if (this.planner != null && this.planner.isOpen()) {
            return this.planner.click(event.x(), event.y(), this.leftPos, this.topPos, this.menu.imageWidth());
        }

        int index = this.cellAt(event.x(), event.y());
        if (index >= 0) {
            if (this.craftMode && this.planner != null && this.menu.canCraft()) {
                this.planner.open(this.visible.get(index).entry().resource());
                return true;
            }
            this.clickCell(this.visible.get(index), event.button(), event.hasShiftDown());
            return true;
        }
        // §7 — right-clicking one of your own slots pins that item: "this always stays with me". The gesture
        // is on the inventory rather than on the grid because a pin is a statement about your pack.
        Slot slot = this.getHoveredSlot();
        // Only over your own inventory: a Crafting Terminal's nine input slots are hovered slots too (§4.5), and
        // pinning "this always stays with me" from a workbench slot means nothing while swallowing the click
        // that was trying to place an ingredient.
        if (slot != null
                && slot.container instanceof net.minecraft.world.entity.player.Inventory
                && slot.hasItem()
                && event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                && this.minecraft != null
                && this.minecraft.hasShiftDown()) {
            this.sendKeepList(this.menu.keepList().togglePin(slot.getItem().getItem()));
            return true;
        }

        if (this.cellAtOrGrid(event.x(), event.y()) && !this.menu.getCarried().isEmpty()) {
            // Dropping a stack onto empty grid space deposits it — the natural gesture, and the only way to
            // deposit into a network that currently holds nothing.
            this.send(TerminalActionPayload.Action.DEPOSIT_CARRIED, ItemResource.EMPTY, 0, false);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.dragLayout != null) {
            this.dragLayout = this.layoutForDrag(event.x(), event.y());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    /**
     * Ends a resize, and asks the server for the size that was dragged out.
     *
     * <p>Sent on release rather than while dragging: every applied size is a new menu, and reopening the
     * screen forty times during one drag would be unusable. The outline drawn while dragging is what makes the
     * delay invisible — you see the size you are choosing, and it lands when you let go.
     */
    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        TerminalLayout requested = this.dragLayout;
        this.dragLayout = null;
        if (requested == null) {
            return super.mouseReleased(event);
        }
        this.requestLayout(requested);
        return true;
    }

    private void clickCell(TerminalCell cell, int button, boolean toInventory) {
        if (!this.menu.getCarried().isEmpty()) {
            this.send(TerminalActionPayload.Action.DEPOSIT_CARRIED, ItemResource.EMPTY, 0, false);
            return;
        }

        if (cell.isGroup()) {
            // A group header is not a thing you can take: clicking it opens the pile. Withdrawing "an iron
            // pickaxe" without saying which would pick one for you, and with tools that is exactly the
            // decision a player wants to make themselves.
            Item item = cell.resource().getItem();
            if (!this.expandedGroups.remove(item)) {
                this.expandedGroups.add(item);
            }
            this.viewRevision = Long.MIN_VALUE;
            return;
        }

        NetworkItemEntry entry = cell.entry();
        int max = entry.resource().getMaxStackSize();
        // Control takes exactly one, whichever button is held. Round 4: "there is no way to take 1 item" — and
        // there was not: §7's gesture list went stack / half / max stack / to inventory, so the smallest thing
        // the grid could hand you was half a stack. Control rather than a fourth button because the two spare
        // buttons are already spoken for and because "control means one of them" is the reading a player can
        // guess; the tooltip on every cell now spells all five out, which is the other half of the fix — a
        // gesture nobody can find is the same as a gesture that does not exist.
        boolean single = this.minecraft != null && this.minecraft.hasControlDown();
        int amount = single ? 1 : switch (button) {
            case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> Math.max(1, max / 2);
            case GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> max;
            default -> max;
        };
        this.send(
                toInventory
                        ? TerminalActionPayload.Action.WITHDRAW_TO_INVENTORY
                        : TerminalActionPayload.Action.WITHDRAW_TO_CURSOR,
                entry.resource(),
                amount,
                false);
    }

    /**
     * §4.6 — characters go to the planner's amount field first, when it has one focused.
     *
     * <p>Before the search box, and that ordering is the whole point: the planner is drawn over the grid and
     * owns the clicks, so it has to own the typing too, or a player typing an amount into it would be silently
     * filtering the item list behind it instead.
     */
    @Override
    public boolean charTyped(CharacterEvent event) {
        if (this.planner != null
                && this.planner.isOpen()
                && this.planner.charTyped((char) event.codepoint())) {
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // The planner's amount field, when it has the keyboard: it takes escape (to give the field up), enter,
        // backspace and every other key, so that space does not quick-deposit an inventory into the network
        // while somebody is typing a number.
        if (this.planner != null && this.planner.isOpen() && this.planner.keyPressed(event.key())) {
            return true;
        }

        // Escape shuts an open overlay before it shuts the terminal: the overlay is what the player is looking
        // at, and losing the whole screen to a key meant for it is the wrong answer.
        if (this.stations != null && this.stations.isOpen() && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            this.stations.close();
            return true;
        }
        if (this.planner != null && this.planner.isOpen() && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            this.planner.close();
            return true;
        }

        ReserveWarningPayload warning = this.menu.pendingReserveWarning();
        if (warning != null) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                this.menu.setPendingReserveWarning(null);
                this.send(
                        TerminalActionPayload.Action.WITHDRAW_TO_CURSOR,
                        warning.resource(),
                        warning.amount(),
                        true);
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                this.menu.setPendingReserveWarning(null);
                return true;
            }
        }

        // §7 — quick deposit, on its own rebindable mapping rather than on a hardcoded Space. Still gated on
        // the search box not having focus, and that gate now matters for more than spaces: whatever the player
        // has bound this to, typing it into the search box has to type it.
        if (VSKeyMappings.QUICK_DEPOSIT.matches(event) && (this.search == null || !this.search.isFocused())) {
            this.send(TerminalActionPayload.Action.DEPOSIT_ALL, ItemResource.EMPTY, 0, false);
            return true;
        }

        // Escape leaves the search box before it closes the screen, so the first press is always undo-ish
        // rather than destructive — and a player who wanted out presses it twice, which is what they would
        // have done anyway.
        if (this.search != null && this.search.isFocused() && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            this.search.setFocused(false);
            this.setFocused(null);
            return true;
        }

        // The search box swallows keys that would otherwise close the screen or swap hotbar slots, but escape
        // still has to close: typing into a box you cannot leave is a trap.
        if (this.search != null && this.search.isFocused() && event.key() != GLFW.GLFW_KEY_ESCAPE) {
            if (this.search.keyPressed(event)) {
                return true;
            }
            if (event.key() != GLFW.GLFW_KEY_TAB) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private void send(TerminalActionPayload.Action action, ItemResource resource, int amount, boolean confirmed) {
        ClientPacketDistributor.sendToServer(
                new TerminalActionPayload(this.menu.containerId, action, resource, amount, confirmed));
    }
}
