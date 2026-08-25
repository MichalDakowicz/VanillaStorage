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
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import vstorage.client.VSKeyMappings;
import vstorage.config.VSConfig;
import vstorage.menu.TerminalMenu;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.ReserveWarningPayload;
import vstorage.network.payload.KeepListPayload;
import vstorage.network.payload.TerminalActionPayload;
import vstorage.network.payload.TerminalLayoutPayload;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import vstorage.network.sync.NetworkItemEntry;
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
    private static final int SCROLLBAR_WIDTH = TerminalMenu.SCROLLBAR_WIDTH;

    /** The resize grip's square, in the panel's bottom-right corner of the grid area. */
    private static final int GRIP = 8;
    private static final int SEARCH_HEIGHT = 12;

    private EditBox search;
    private Button sortButton;
    private @Nullable Button hotbarToggle;
    private @Nullable Button offhandToggle;
    private @Nullable Button armourToggle;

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
        this.inventoryLabelY = menu.inventoryTop() - 11;
    }

    /** Where the Clear button sits: clear of the result slot, inside the narrowest panel the terminal has. */
    private static final int CLEAR_BUTTON_X = 96;

    /** §4.6 — the crafting planner, drawn over the grid when it is open. */
    private @Nullable PlannerOverlay planner;

    /** §4.10 — the Workstations view, drawn over the grid when it is open. */
    private @Nullable StationOverlay stations;

    /** §4.10 — the button that opens it, present only while the network carries a Tool Link. */
    private @Nullable Button stationButton;

    /** Whether clicking a grid item asks the planner about it instead of withdrawing it. */
    private boolean craftMode;

    private @Nullable Button craftButton;

    @Override
    protected void init() {
        super.init();
        this.planner = new PlannerOverlay(this.menu, this.font);
        // §11 — "every screen has a '?' that opens the relevant page". Top-right, clear of the title, and it
        // comes back here when closed.
        this.addRenderableWidget(VSPanel.helpButton(
                this, this.leftPos + this.imageWidth - 18, this.topPos + 5, "quick_start"));
        this.stations = new StationOverlay(this.menu, this.font);

        this.search = new EditBox(
                this.font,
                this.leftPos + TerminalMenu.GRID_LEFT + 1,
                this.topPos + 16,
                108,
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

        // §7's keep-list toggles: hotbar, offhand, armour. Three letters rather than three words, on the
        // inventory's own label row, because that is the inventory they are talking about.
        int toggleY = this.topPos + this.menu.inventoryTop() - 13;
        int toggleX = this.leftPos + this.menu.imageWidth() - 8 - 3 * 17;
        this.hotbarToggle = this.keepToggle("gui.vstorage.keep.hotbar", toggleX, toggleY, keep -> keep.withHotbar(!keep.keepHotbar()));
        this.offhandToggle = this.keepToggle("gui.vstorage.keep.offhand", toggleX + 17, toggleY, keep -> keep.withOffhand(!keep.keepOffhand()));
        this.armourToggle = this.keepToggle("gui.vstorage.keep.armour", toggleX + 34, toggleY, keep -> keep.withArmour(!keep.keepArmour()));

        this.sortButton = Button.builder(this.sortLabel(), button -> this.cycleSort())
                .bounds(this.leftPos + this.menu.imageWidth() - 68, this.topPos + 14, 60, 16)
                // One button, two axes, and the second one is invisible without this: the arrow on the label
                // says which way the sort runs but nothing says how to change it. Round 4 asked for a-z and z-a
                // and the mod already had them — behind a modifier nobody was told about.
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.sort.tooltip")))
                .build();
        this.addRenderableWidget(this.sortButton);

        // §4.6 — the Craft toggle. On the keep-toggle row rather than beside Sort, because that row has the
        // space at every grid width the terminal can be resized to and the top row does not.
        this.craftButton = Button.builder(
                        Component.translatable("gui.vstorage.craft.toggle.short"),
                        button -> this.toggleCraftMode())
                .bounds(toggleX - 18, toggleY, 16, 16)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.craft.toggle")))
                .build();
        this.craftButton.visible = this.menu.canCraft();
        this.addRenderableWidget(this.craftButton);

        // §4.10 — the Workstations button, beside the Craft toggle and hidden the same way: a network with no
        // Tool Link has nothing to list, and a button that opens an empty panel is a worse promise than no
        // button. It sits left of Craft rather than right so that the two buttons do not swap places as one of
        // them appears.
        this.stationButton = Button.builder(
                        Component.translatable("gui.vstorage.stations.toggle.short"),
                        button -> this.openStations())
                .bounds(toggleX - 36, toggleY, 16, 16)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.stations.toggle")))
                .build();
        this.stationButton.visible = this.menu.hasStations();
        this.addRenderableWidget(this.stationButton);

        // §4.5 — Clear, to the right of the result slot. It exists because the grid now persists across a
        // close: emptying it used to be a side effect of shutting the screen, and a behaviour a player relied
        // on cannot simply vanish — it has to become a button.
        if (this.menu.hasCraftingGrid()) {
            this.addRenderableWidget(Button.builder(
                            Component.literal("x"),
                            button -> this.send(
                                    TerminalActionPayload.Action.CLEAR_GRID, ItemResource.EMPTY, 0, false))
                    .bounds(
                            this.leftPos + CLEAR_BUTTON_X,
                            this.topPos + this.menu.craftingTop() + 19,
                            14,
                            14)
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

    /** One keep-list toggle: a letter that is bright when the thing it names is being kept. */
    private Button keepToggle(String key, int x, int y, java.util.function.UnaryOperator<KeepList> edit) {
        Button button = Button.builder(
                        Component.translatable(key + ".short"),
                        pressed -> this.sendKeepList(edit.apply(this.menu.keepList())))
                .bounds(x, y, 16, 16)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(key)))
                .build();
        this.addRenderableWidget(button);
        return button;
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
        this.sortButton.setMessage(this.sortLabel());
        this.viewRevision = Long.MIN_VALUE;
    }

    // ------------------------------------------------------------------- state

    @Override
    protected void containerTick() {
        super.containerTick();
        this.requestSyncIfStranded();
        this.syncSearchFromBridge();
        this.refreshView();
        this.refreshKeepToggles();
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

    /** Keeps the three toggles reading what the server stored, not what was clicked. */
    private void refreshKeepToggles() {
        KeepList keep = this.menu.keepList();
        if (this.hotbarToggle != null) {
            this.hotbarToggle.setMessage(toggleLabel("gui.vstorage.keep.hotbar.short", keep.keepHotbar()));
            this.offhandToggle.setMessage(toggleLabel("gui.vstorage.keep.offhand.short", keep.keepOffhand()));
            this.armourToggle.setMessage(toggleLabel("gui.vstorage.keep.armour.short", keep.keepArmour()));
        }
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

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        super.extractBackground(graphics, mouseX, mouseY, partial);

        VSPanel.panel(graphics, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
        VSPanel.inset(graphics, this.leftPos + TerminalMenu.GRID_LEFT - 1, this.topPos + 14, 110, SEARCH_HEIGHT + 2);

        for (int row = 0; row < this.menu.gridRows(); row++) {
            for (int column = 0; column < this.menu.gridColumns(); column++) {
                VSPanel.slot(
                        graphics,
                        this.leftPos + TerminalMenu.GRID_LEFT + column * TerminalMenu.CELL,
                        this.topPos + TerminalMenu.GRID_TOP + row * TerminalMenu.CELL);
            }
        }

        this.drawScrollbar(graphics);
        this.drawGrip(graphics);
        for (int i = 0; i < this.menu.slots.size(); i++) {
            VSPanel.slot(
                    graphics,
                    this.leftPos + this.menu.slots.get(i).x,
                    this.topPos + this.menu.slots.get(i).y);
        }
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
        // The grid, not the panel. Outlining the whole window — inventory included — was technically the size
        // the terminal would become, and it read as "your inventory is about to resize", which is not a thing
        // that can happen. The grid is what the drag is choosing.
        int width = dragged.columns() * TerminalMenu.CELL + SCROLLBAR_WIDTH + 6;
        int height = dragged.rows() * TerminalMenu.CELL;
        graphics.outline(
                this.leftPos + TerminalMenu.GRID_LEFT,
                this.topPos + TerminalMenu.GRID_TOP,
                width,
                height,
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

    private void drawScrollbar(GuiGraphicsExtractor graphics) {
        int x = this.leftPos + this.menu.imageWidth() - SCROLLBAR_WIDTH - 6;
        int y = this.topPos + TerminalMenu.GRID_TOP;
        int height = this.menu.gridRows() * TerminalMenu.CELL;

        // Through VSPanel.scrollbar, so the grid's bar is the same object as every list's in the mod. It also
        // *disappears* when there is nothing to scroll, which the hand-rolled version did not: it drew a
        // full-height knob instead, which looks like a scrollbar you could drag and is the same lie a list with
        // no bar at all tells the other way round.
        //
        // The gutter is eight wide and the shared bar is six, so it is centred in the well rather than stretched
        // to fill it — a resize changes the gutter's position, never its width.
        int rows = Math.ceilDiv(this.visible.size(), this.menu.gridColumns());
        VSPanel.scrollbar(
                graphics,
                x + (SCROLLBAR_WIDTH - VSPanel.SCROLLBAR_WIDTH) / 2,
                y,
                height,
                rows,
                this.menu.gridRows(),
                this.scrollRow);
    }

    /**
     * Item icons, counts and the empty-state message.
     *
     * <p>Drawn here rather than in the background pass because {@code extractLabels} runs inside the screen's
     * translated pose, so everything is in GUI-relative coordinates and stays correct if the panel moves.
     */
    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.text(this.font, this.title, this.titleLabelX, this.titleLabelY, VSPanel.LABEL, false);
        graphics.text(
                this.font,
                this.playerInventoryTitle,
                this.inventoryLabelX,
                this.inventoryLabelY,
                VSPanel.LABEL,
                false);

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
                    this.imageWidth / 2,
                    TerminalMenu.GRID_TOP + 38,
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
                    this.imageWidth / 2,
                    TerminalMenu.GRID_TOP + 38,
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

    /** §7 — an empty screen says what to do about it rather than just being empty. */
    private void drawEmptyState(GuiGraphicsExtractor graphics) {
        String key = this.menu.clientStatus() == NetworkStatus.HUB_CONFLICT
                ? "gui.vstorage.empty.conflict"
                : "gui.vstorage.empty.no_hub";
        graphics.centeredText(
                this.font,
                Component.translatable(key),
                this.imageWidth / 2,
                TerminalMenu.GRID_TOP + 38,
                VSPanel.LABEL);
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
            this.stations.draw(graphics, mouseX, mouseY, this.leftPos, this.topPos, this.menu.imageWidth());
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
        if (this.stations != null && this.stations.isOpen()) {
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

    /** Whether the position is anywhere over the grid, including its empty cells. */
    private boolean cellAtOrGrid(double mouseX, double mouseY) {
        int x = (int) mouseX - this.leftPos - TerminalMenu.GRID_LEFT;
        int y = (int) mouseY - this.topPos - TerminalMenu.GRID_TOP;
        return x >= 0
                && y >= 0
                && x < this.menu.gridColumns() * TerminalMenu.CELL + SCROLLBAR_WIDTH + 6
                && y < this.menu.gridRows() * TerminalMenu.CELL;
    }

    /** Where the resize grip sits: under the scrollbar, at the grid's bottom-right corner. */
    private int gripX() {
        return this.menu.imageWidth() - SCROLLBAR_WIDTH - 6;
    }

    private int gripY() {
        return TerminalMenu.GRID_TOP + this.menu.gridRows() * TerminalMenu.CELL + 1;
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
        if (this.stations != null && this.stations.isOpen()) {
            return this.stations.click(event.x(), event.y(), this.leftPos, this.topPos, this.menu.imageWidth());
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
