package vstorage.compat.sophisticated;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase;
import net.p3pp3rf1y.sophisticatedcore.client.gui.IForegroundRenderable;
import net.p3pp3rf1y.sophisticatedcore.client.gui.UpgradeSettingsTab;
import net.p3pp3rf1y.sophisticatedcore.client.gui.controls.ButtonBase;
import net.p3pp3rf1y.sophisticatedcore.client.gui.controls.WidgetBase;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.Dimension;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.GuiHelper;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.Position;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeContainer;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import vstorage.client.BackpackStripView;
import vstorage.client.screen.TerminalCell;
import vstorage.client.screen.TerminalView;
import vstorage.client.screen.SearchBridge;
import vstorage.client.screen.PlannerOverlay;
import vstorage.client.screen.AutocraftTarget;
import vstorage.client.screen.ItemDropTarget;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.Identifier;
import vstorage.network.sync.PlanEntry;
import vstorage.client.screen.VSPanel;
import vstorage.config.VSConfig;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.StripActionPayload;
import vstorage.registry.VSBlocks;
import vstorage.settings.BackpackTerminalLayout;
import vstorage.settings.BackpackRecipeChoices;
import vstorage.settings.BackpackStationTabs;
import vstorage.settings.TerminalGeometry;
import vstorage.settings.TerminalLayout;
import vstorage.settings.KeepList;
import vstorage.network.payload.KeepListPayload;
import vstorage.network.payload.StationActionPayload;
import vstorage.network.sync.StationEntry;

/**
 * The full crafting terminal beside a backpack (OVERVIEW §9.1).
 *
 * <p>§9.1's whole answer to Minecraft's one-menu-at-a-time rule: rather than opening a terminal <em>instead</em>
 * of the backpack, the terminal becomes a region of the screen that is already open. Sophisticated Core turns out
 * to support exactly this for third-party upgrades — {@code UpgradeGuiManager.registerTab} — so no shim, no
 * mixin, and no per-version patch (see the spike write-up in {@code docs/API-NOTES-26.2.md} §21).
 *
 * <p><b>The item column is not made of slots</b>, the same decision the terminal's grid made and for the same
 * reason (§10): a column backed by real {@code Slot}s would put the whole network into vanilla's per-tick slot
 * sync. It is drawn from a list the server sends and a click sends an intent.
 *
 * <p><b>Nothing here is trusted and nothing here is authoritative.</b> Search and sort run against the synced
 * list, which is client work by design; every action is re-decided on the server from the player's real open
 * backpack. The strip cannot withdraw an item the network does not hold or reach a network the pack is not
 * linked to, whatever it sends.
 *
 * <p>The full terminal window lives left of the upgrade rail, while its toggle stays in Core's native
 * right-hand row. Crafting and equipment are real slots; Core owns recipe execution,
 * remainders and normal slot gestures. The root input listener handles widgets without swallowing slot clicks.
 */
public class BackpackTerminalTab extends UpgradeSettingsTab<CraftingUpgradeContainer>
        implements IForegroundRenderable, AutocraftTarget {

    private static final int CELL = 18;
    private static final int BUTTON = TerminalGeometry.TILE;
    private static final int GAP = TerminalGeometry.GAP;
    private static final int SEARCH_WIDTH = 100;
    private static final int GRIP = 8;
    // Four controls occupy a 2×2 block between the inputs and output. The short arrow and output leave
    // the minimum nine-column well's last tile free for a vertical previous/select/next recipe picker.
    private static final int CRAFT_CONTROLS_X = 3 * CELL + GAP;
    private static final int CRAFT_ARROW_X = CRAFT_CONTROLS_X + 2 * BUTTON + 2 * GAP;
    private static final int CRAFT_ARROW_WIDTH = 12;
    private static final int CRAFT_RESULT_X = CRAFT_ARROW_X + CRAFT_ARROW_WIDTH + GAP;

    /**
     * How often the strip asks whether the network changed, in client ticks.
     *
     * <p>One second. The poll is cheap by construction — the server compares one long against the revision the
     * client sends and answers with nothing when it matches (§10) — so this is a latency choice rather than a
     * cost one, and a second is the point at which a count that changed while you were looking at it stops
     * feeling live.
     */
    private static final int POLL_TICKS = 20;

    /** How long a reserve warning stays armed, so the second click confirms rather than starting over (§5.3). */
    private static final int CONFIRM_TICKS = 100;

    private final SearchBox search;
    private final vstorage.settings.SearchSyncSession searchSync;
    private final ButtonBase searchSyncButton;
    private final ItemColumn column;
    private final ScrollBar scrollbar;
    private final List<ButtonBase> rail = new ArrayList<>(5);
    private boolean craftingAvailable;
    private final List<ButtonBase> craftingControls = new ArrayList<>(7);
    private boolean recipeChoicesOpen;
    private int recipeChoiceRow;
    private final ButtonBase craftToggle;
    private final ButtonBase shiftTarget;
    private @Nullable PlannerOverlay planner;
    private boolean craftMode;
    private long plannerRevision = Long.MIN_VALUE;
    private final ResizeGrip grip;
    private final ButtonBase claimXp;
    private final List<ButtonBase> keepControls = new ArrayList<>(3);
    private final List<ButtonBase> stationControls = new ArrayList<>(BackpackStationTabs.TILES);
    private @Nullable BackpackWorkstationMenu stationMenu;
    private @Nullable BackpackWorkstationPage stationPage;
    private boolean stationActive;
    private int stationOffset;
    private boolean stationsOnline;
    private final Position nativePosition;

    private int columns = TerminalLayout.MIN_COLUMNS;
    private int contentWidth = columns * CELL;
    private int rows = BackpackTerminalLayout.DEFAULT_ROWS;
    private int scrollRow;
    private int ticks;
    private final vstorage.settings.QuickDepositLatch depositKey = vstorage.client.VSKeyMappings.newDepositLatch();

    private String query = "";
    private final vstorage.settings.HeldGrid<vstorage.network.sync.NetworkItemEntry, ItemResource> heldOrder =
            TerminalView.heldOrder();
    private TerminalView.Sort sort = TerminalView.Sort.valueOf(VSConfig.CLIENT.sortMode.get());
    private boolean reverse = VSConfig.CLIENT.sortDescending.get();
    private int craftingTop;
    private boolean showHelp;
    private int helpScroll;
    private List<TerminalCell> visible = List.of();
    private final Set<Item> expanded = new HashSet<>();

    /** The row a reserve warning was raised for, and when. The second click on it carries the confirmation. */
    private ItemResource armed = ItemResource.EMPTY;

    private int armedAt = Integer.MIN_VALUE;

    /** The revision the visible list was built from, so a redraw only happens when the list actually moved. */
    private long builtFrom = Long.MIN_VALUE;

    protected BackpackTerminalTab(
            CraftingUpgradeContainer container, Position position, StorageScreenBase<?> screen) {
        super(
                container,
                position,
                screen,
                Component.empty(),
                Component.translatable("gui.vstorage.strip.tooltip"));
        this.nativePosition = position;

        this.search = this.addHideableChild(
                new SearchBox(new Position(this.x, this.y)));
        this.searchSync = new vstorage.settings.SearchSyncSession(this.search.editBox::setValue, SearchBridge::push);
        this.search.editBox.setResponder(text -> {
            this.query = text;
            this.showHelp = false;
            this.scrollRow = 0;
            this.rebuild();
            this.searchSync.terminalChanged(text);
        });
        this.searchSyncButton = this.addHideableChild(new TextButton(this,
                () -> Component.literal(VSConfig.CLIENT.searchMode().symbol()),
                List.of(Component.translatable("gui.vstorage.search_sync.cycle")), shift -> {
                    VSConfig.CLIENT.cycleSearchMode();
                    this.syncSearchFromBridge();
                }, () -> VSConfig.CLIENT.searchMode() != vstorage.settings.SearchSyncMode.SEPARATE));

        this.column = this.addHideableChild(new ItemColumn(this));
        this.scrollbar = this.addHideableChild(new ScrollBar(this));

        this.rail.add(this.addHideableChild(new TextButton(this, () -> Component.literal("?"),
                List.of(Component.translatable("gui.vstorage.help")), shift -> {
                    this.showHelp = !this.showHelp;
                    this.helpScroll = 0;
                }, () -> this.showHelp)));
        this.rail.add(this.addHideableChild(new TextButton(this, () -> Component.literal(
                switch (this.sort) { case NAME -> "N"; case COUNT -> "C"; case MOD -> "M"; }
                        + (this.reverse ? "▲" : "▼")),
                List.of(Component.translatable("gui.vstorage.strip.sort")), shift -> {
                    if (shift) {
                        this.reverse = !this.reverse;
                    } else {
                        this.sort = this.sort.next();
                    }
                    VSConfig.CLIENT.saveSort(this.sort.name(), this.reverse);
                    this.rebuild();
                }, () -> false)));
        this.rail.add(this.addHideableChild(new WidthButton(this)));
        this.craftToggle = this.addHideableChild(new TextButton(this,
                () -> Component.translatable("gui.vstorage.craft.toggle.short"),
                List.of(Component.translatable("gui.vstorage.craft.toggle")), shift -> {
                    this.craftMode = !this.craftMode;
                    this.search.setFocused(false);
                    this.setFocused(null);
                    if (!this.craftMode && this.planner != null) this.planner.close();
                }, () -> this.craftMode));
        this.rail.add(this.craftToggle);
        this.rail.add(this.addHideableChild(new TextButton(this, () -> Component.literal("↓"),
                List.of(Component.translatable("gui.vstorage.strip.deposit"),
                        Component.translatable("gui.vstorage.strip.deposit.shift").withStyle(ChatFormatting.GRAY)),
                shift -> this.send(shift ? StripActionPayload.Action.DEPOSIT_PLAYER
                        : StripActionPayload.Action.DEPOSIT_BACKPACK, ItemResource.EMPTY, 0, false), () -> false)));

        this.rail.add(this.addHideableChild(new IconButton(
                this,
                new ItemStack(VSBlocks.STORAGE_TERMINAL.get()),
                List.of(Component.translatable("gui.vstorage.strip.swap")),
                shift -> {
                    // §9.1 — the swap carries the search text across, because the terminal that is about to open
                    // is the same view of the same network and retyping it would be the one thing that makes a
                    // swap feel like starting again.
                    BackpackStripView.carryQuery(this.query);
                    this.send(StripActionPayload.Action.OPEN_TERMINAL, ItemResource.EMPTY, 0, false);
                })));

        this.shiftTarget = this.addHideableChild(new TextButton(this,
                () -> Component.literal(VSConfig.CLIENT.backpackShiftClickToNetwork.get() ? "S" : "B"),
                List.of(Component.translatable("gui.vstorage.strip.shift_target")), shift -> {
                    // One destination for inventory shift-click and Space dump; selecting it never moves items.
                    // Keep Core's ordinary transfer when Backpack is selected and intercept only System moves.
                    VSConfig.CLIENT.backpackShiftClickToNetwork.set(!VSConfig.CLIENT.backpackShiftClickToNetwork.get());
                    VSConfig.CLIENT_SPEC.save();
                }, () -> VSConfig.CLIENT.backpackShiftClickToNetwork.get()));
        this.rail.add(this.shiftTarget);

        this.craftingControls.add(this.addHideableChild(new TextButton(this, () -> Component.literal("↓"),
                List.of(Component.translatable("gui.vstorage.strip.refill")),
                shift -> this.send(StripActionPayload.Action.REFILL_GRID, ItemResource.EMPTY, 0, false), () -> false)));
        this.craftingControls.add(this.addHideableChild(new TextButton(this, () -> Component.literal("×"),
                List.of(Component.translatable("gui.vstorage.strip.clear")),
                shift -> this.send(StripActionPayload.Action.CLEAR_GRID, ItemResource.EMPTY, 0, false), () -> false)));
        this.craftingControls.add(this.addHideableChild(new TextButton(this, () -> Component.literal("▼"),
                List.of(Component.translatable("gui.vstorage.strip.recipe")),
                shift -> this.getContainer().selectNextCraftingResult(), () -> false)));
        this.craftingControls.add(this.addHideableChild(new IconButton(this, new ItemStack(Items.REDSTONE_TORCH),
                List.of(Component.translatable("gui.vstorage.strip.auto_refill")),
                shift -> this.getContainer().setRefillCraftingGrid(!this.getContainer().shouldRefillCraftingGrid()))));
        this.craftingControls.add(this.addHideableChild(new TextButton(this,
                () -> Component.literal(this.getContainer().shouldShiftClickIntoStorage() ? "B" : "P"),
                List.of(Component.translatable("gui.vstorage.strip.output_target")),
                shift -> this.getContainer().setShiftClickIntoStorage(!this.getContainer().shouldShiftClickIntoStorage()),
                () -> this.getContainer().shouldShiftClickIntoStorage())));
        this.craftingControls.add(this.addHideableChild(new TextButton(this, () -> Component.literal("▲"),
                List.of(Component.translatable("gui.vstorage.strip.recipe.previous")),
                shift -> this.getContainer().selectPreviousCraftingResult(), () -> false)));
        this.craftingControls.add(this.addHideableChild(new IconButton(this, () -> {
            ItemStack output = this.getContainer().getSlots().get(9).getItem();
            return output.isEmpty() ? new ItemStack(Items.CRAFTING_TABLE) : output;
        }, List.of(Component.translatable("gui.vstorage.strip.recipe.select")), shift -> {
            this.recipeChoicesOpen = !this.recipeChoicesOpen && !this.getContainer().getMatchedCraftingResults().isEmpty();
            this.recipeChoiceRow = 0;
        }, () -> this.recipeChoicesOpen)));
        this.claimXp = this.addHideableChild(new TextButton(this, () -> Component.literal("XP"),
                List.of(Component.translatable("gui.vstorage.stations.claim.tooltip")),
                shift -> ClientPacketDistributor.sendToServer(new vstorage.network.payload.StationClaimPayload()), () -> false));
        this.claimXp.setVisible(false);
        for (int i = 0; i < 3; i++) {
            final int toggle = i;
            this.keepControls.add(this.addHideableChild(new IconButton(this,
                    () -> new ItemStack(switch (toggle) {
                        case 0 -> Items.DIAMOND_PICKAXE; case 1 -> Items.TORCH; default -> Items.GOLDEN_HELMET;
                    }),
                    List.of(Component.translatable(switch (toggle) {
                        case 0 -> "gui.vstorage.keep.hotbar"; case 1 -> "gui.vstorage.keep.offhand";
                        default -> "gui.vstorage.keep.armour";
                    })), shift -> this.toggleKeep(toggle), () -> this.kept(toggle))));
        }
        for (int i = 0; i < BackpackStationTabs.TILES; i++) {
            this.stationControls.add(this.addHideableChild(new StationButton(this, i)));
        }
        this.grip = this.addHideableChild(new ResizeGrip(this));

        this.layout();
    }

    @Override
    protected BackpackTerminalContainer getContainer() {
        return (BackpackTerminalContainer) super.getContainer();
    }

    // ------------------------------------------------------------------ layout

    /**
     * Chooses a width and lays every child out.
     *
     * <p>Run from the constructor and again whenever the override changes, because the panel's dimension is what
     * Sophisticated animates the tab open to — it has to be right before the first frame, not after it.
     */
    private void layout() {
        BackpackTerminalLayout size = this.resolvedLayout();
        this.columns = size.columns();
        this.rows = size.rows();
        this.contentWidth = this.columns * CELL;
        this.openTabDimension = new Dimension(size.width(), size.height());
        if (this.isOpen) {
            this.setWidth(this.openTabDimension.width());
            this.setHeight(this.openTabDimension.height());
        }
        this.anchor();
        int gridTop = this.y + TerminalGeometry.GRID_TOP;
        this.search.setPosition(new Position(this.bodyRight() - TerminalGeometry.CARD_PAD - SEARCH_WIDTH + 1,
                this.y + TerminalGeometry.SEARCH_WELL_Y + 1));
        this.searchSyncButton.setPosition(new Position(this.bodyRight() + GAP, this.y + 1));
        this.column.place(this.gridLeft(), gridTop, this.contentWidth, this.rows * CELL);
        this.scrollbar.place(this.bodyRight() + GAP, this.y + TerminalGeometry.GRID_WELL_TOP,
                this.rows * CELL + TerminalGeometry.WELL_PAD * 2);
        this.craftingTop = this.y + TerminalGeometry.craftingTop(this.rows);
        int controlsTop = this.craftingTop + (3 * CELL - 2 * BUTTON - GAP) / 2;
        int[] innerControls = {0, 1, 3, 4};
        for (int i = 0; i < innerControls.length; i++) {
            this.craftingControls.get(innerControls[i]).setPosition(new Position(
                    this.gridLeft() + CRAFT_CONTROLS_X + i / 2 * (BUTTON + GAP),
                    controlsTop + i % 2 * (BUTTON + GAP)));
        }
        int recipeX = this.gridLeft() + this.contentWidth - BUTTON;
        this.craftingControls.get(5).setPosition(new Position(recipeX, this.craftingTop));
        this.craftingControls.get(6).setPosition(new Position(recipeX, this.craftingTop + CELL));
        this.craftingControls.get(2).setPosition(new Position(recipeX, this.craftingTop + 2 * CELL));
        this.layoutActionRail();
        this.claimXp.setPosition(new Position(this.bodyRight() + GAP + BUTTON + GAP,
                this.craftingTop - BUTTON - GAP));
        for (int i = 0; i < this.stationControls.size(); i++) {
            this.stationControls.get(i).setPosition(new Position(this.bodyRight() + GAP + BackpackStationTabs.x(i),
                    this.craftingTop + BackpackStationTabs.y(i)));
        }
        for (int i = 0; i < 3; i++) {
            this.keepControls.get(i).setPosition(new Position(this.screen.getLeftPos() + this.screen.getImageWidth()
                    - 3 * (BUTTON + GAP) + GAP + i * (BUTTON + GAP),
                    Math.min(this.screen.height - BUTTON - GAP,
                            this.screen.getTopPos() + this.screen.getImageHeight() + GAP)));
        }
        if (this.stationPage != null) this.stationPage.setBounds(this.gridLeft(),
                this.y + TerminalGeometry.craftingWellTop(this.rows), this.contentWidth,
                TerminalGeometry.CRAFT_BLOCK_HEIGHT - TerminalGeometry.LINE - 2);
        this.grip.setPosition(new Position(this.bodyLeft() + 1,
                this.y + TerminalGeometry.panelCardHeight(this.rows, true) - GRIP - 1));
        if (this.isOpen) {
            this.moveSlotsToTab();
        }
    }

    /** The scrollbar stays beside native slots; the second station column uses empty space below them. */
    private BackpackTerminalLayout fittedLayout(int columns, int rows) {
        return this.screen.getUpgradeSlotsRectangle().map(rect -> BackpackTerminalLayout.fitBesideUpgradeRail(
                rect.getX(), rect.getY(), rect.getY() + rect.getHeight(), this.screen.height,
                this.screen.getTopPos(), this.screen.getImageHeight(), columns, rows))
                .orElseGet(() -> BackpackTerminalLayout.fit(this.screen.getLeftPos() - BackpackTerminalLayout.MARGIN,
                        this.screen.height, this.screen.getTopPos(), this.screen.getImageHeight(), columns, rows));
    }

    private void anchor() {
        BackpackTerminalLayout size = this.resolvedLayout();
        super.setPosition(this.isOpen
                ? new Position(size.x(), size.y()) : this.nativePosition);
        // The window moves left, but its toggle remains in Core's native right-hand upgrade row.
        this.children.getFirst().setPosition(new Position(this.nativePosition.x() + 1, this.nativePosition.y() + 4));
    }

    /** Core retains hidden widgets in its children, so compact positions from availability explicitly. */
    private void layoutActionRail() {
        this.craftingAvailable = BackpackStripView.canCraft();
        int row = 0;
        for (ButtonBase button : this.rail) {
            boolean visible = button != this.craftToggle || this.craftingAvailable;
            button.setVisible(visible);
            if (visible) button.setPosition(new Position(this.x + TerminalGeometry.RAIL_LEFT,
                    this.y + TerminalGeometry.GRID_TOP + row++ * (BUTTON + GAP)));
        }
    }

    private BackpackTerminalLayout resolvedLayout() {
        return this.fittedLayout(this.getContainer().columns(), this.getContainer().rows());
    }

    private int bodyLeft() {
        return this.x + BackpackTerminalLayout.LEFT_RAIL;
    }

    private int bodyRight() {
        return this.bodyLeft() + TerminalGeometry.panelWidth(this.columns);
    }

    private int gridLeft() {
        return this.bodyLeft() + TerminalGeometry.CARD_PAD + TerminalGeometry.WELL_PAD;
    }

    private boolean fitsLeft() {
        return this.resolvedLayout().fits();
    }

    @Override
    protected void setOpen(boolean open) {
        // A restored open-tab id also has to fit after a window resize; the icon's fallback alone is not enough.
        super.setOpen(open && this.fitsLeft());
    }

    /** Keep Core's right-hand tab stack compact; the actual hit rectangle still uses our left-hand bounds. */
    @Override
    public int getTopY() {
        return this.nativePosition.y();
    }

    @Override
    public int getBottomY() {
        return this.nativePosition.y() + DEFAULT_HEIGHT;
    }

    @Override
    public void setHandlers(Runnable onOpen, Runnable onClose, BooleanSupplier shouldRender,
            BooleanSupplier shouldShowTooltip) {
        // An open left window cannot be covered by a right tab; closed toggles still follow native coverage.
        super.setHandlers(onOpen, onClose, () -> this.isOpen || shouldRender.getAsBoolean(),
                () -> this.isOpen || shouldShowTooltip.getAsBoolean());
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return this.shouldRender.getAsBoolean() && (super.isMouseOver(mouseX, mouseY)
                || this.isOpen && this.searchSyncButton.isMouseOver(mouseX, mouseY)
                || this.isOpen && this.keepControls.stream().anyMatch(button -> button.isMouseOver(mouseX, mouseY))
                || mouseX >= this.nativePosition.x() && mouseX < this.nativePosition.x() + DEFAULT_WIDTH
                && mouseY >= this.nativePosition.y() && mouseY < this.nativePosition.y() + DEFAULT_HEIGHT);
    }

    @Override
    protected void onTabIconClicked(int button) {
        if (button == 0 && !this.isOpen && !this.fitsLeft()) {
            // Keep the complete crafting area usable rather than clipping it into the backpack's slots.
            BackpackStripView.carryQuery(this.query);
            this.send(StripActionPayload.Action.OPEN_TERMINAL, ItemResource.EMPTY, 0, false);
            return;
        }
        super.onTabIconClicked(button);
    }

    @Override
    protected void moveSlotsToTab() {
        for (int i = 0; i < 9; i++) {
            var slot = this.getContainer().getSlots().get(i);
            slot.x = this.gridLeft() + i % 3 * CELL - this.screen.getLeftPos();
            slot.y = this.craftingTop + i / 3 * CELL - this.screen.getTopPos();
            if (this.stationActive) slot.x = -2000;
        }
        var output = this.getContainer().getSlots().get(9);
        output.x = this.gridLeft() + CRAFT_RESULT_X - this.screen.getLeftPos();
        output.y = this.craftingTop + CELL - this.screen.getTopPos();
        if (this.stationActive) output.x = -2000;
        for (int i = 0; i < TerminalGeometry.EQUIP_SLOTS; i++) {
            var slot = this.getContainer().getSlots().get(10 + i);
            slot.x = this.x + TerminalGeometry.equipInset() - this.screen.getLeftPos();
            slot.y = this.equipmentTop() + TerminalGeometry.equipInset()
                    + i * CELL - this.screen.getTopPos();
        }
        if (this.stationActive) this.screen.getCraftingUIAddition().onCraftingSlotsHidden();
        else this.screen.getCraftingUIAddition().onCraftingSlotsDisplayed(this.getContainer().getSlots().subList(0, 10));
    }

    // ------------------------------------------------------------------ syncing

    private int equipmentTop() {
        return this.y + this.openTabDimension.height() - TerminalGeometry.EQUIP_HEIGHT;
    }

    private boolean kept(int toggle) {
        KeepList keep = BackpackStripView.keepList();
        return switch (toggle) { case 0 -> keep.keepHotbar(); case 1 -> keep.keepOffhand(); default -> keep.keepArmour(); };
    }

    private void toggleKeep(int toggle) {
        KeepList keep = BackpackStripView.keepList();
        KeepList next = switch (toggle) { case 0 -> keep.withHotbar(!keep.keepHotbar());
            case 1 -> keep.withOffhand(!keep.keepOffhand()); default -> keep.withArmour(!keep.keepArmour()); };
        BackpackStripView.applyKeepList(next);
        ClientPacketDistributor.sendToServer(new KeepListPayload(this.screen.getMenu().containerId, next));
    }

    private void requestStations() {
        if (this.stationMenu != null) ClientPacketDistributor.sendToServer(new StationActionPayload(
                this.screen.getMenu().containerId, StationActionPayload.Action.LIST, 0L));
    }

    private List<StationEntry> stationRows() {
        return this.stationMenu == null || this.stationMenu.stations() == null ? List.of()
                : this.stationMenu.stations().stream().filter(row -> row.linked() && row.loaded()).toList();
    }

    private @Nullable StationEntry stationAt(int tile) {
        List<StationEntry> rows = this.stationRows();
        this.stationOffset = BackpackStationTabs.pageStart(rows.size(), this.stationOffset);
        int index = BackpackStationTabs.stationIndex(tile, rows.size(), this.stationOffset);
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
    }

    /** Bounded native-size tiles; paging keeps a large Tool Link list out of the backpack's upgrade rail. */
    private static final class StationButton extends ButtonBase {
        private final BackpackTerminalTab tab;
        private final int page;

        private StationButton(BackpackTerminalTab tab, int page) {
            super(new Position(0, 0), new Dimension(BUTTON, BUTTON), button -> {});
            this.tab = tab;
            this.page = page;
            this.setOnClick(button -> {
                if (this.more()) {
                    this.tab.stationOffset = BackpackStationTabs.nextPage(this.tab.stationRows().size(), this.tab.stationOffset);
                    return;
                }
                StationEntry station = this.tab.stationAt(this.page);
                if (this.page == 0 || station != null) ClientPacketDistributor.sendToServer(new StationActionPayload(
                        this.tab.screen.getMenu().containerId, this.page == 0
                                ? StationActionPayload.Action.CRAFTING : StationActionPayload.Action.OPEN,
                        station == null ? 0L : station.stationPos()));
            });
        }

        private boolean more() { return BackpackStationTabs.moreTile(this.page, this.tab.stationRows().size()); }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
            StationEntry station = this.tab.stationAt(this.page);
            boolean selected = this.page == 0 ? !this.tab.stationActive : !this.more() && station != null
                    && this.tab.stationMenu != null && station.stationPos() == this.tab.stationMenu.inlineStationPos();
            VSPanel.sideTab(graphics, this.x, this.y, BUTTON, selected, this.isHovered);
        }

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
            StationEntry station = this.tab.stationAt(this.page);
            if (this.more()) graphics.centeredText(this.font, Component.literal("…"), this.x + BUTTON / 2, this.y + 5, VSPanel.LABEL);
            else if (this.page == 0) graphics.item(new ItemStack(Items.CRAFTING_TABLE), this.x + 1, this.y + 1);
            else if (station != null) graphics.item(station.icon().toStack(1), this.x + 1, this.y + 1);
        }

        @Override
        public void extractTooltip(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
            if (!this.isHovered || !this.tab.isOpen) return;
            StationEntry station = this.tab.stationAt(this.page);
            Component text = this.more() ? Component.translatable("gui.vstorage.stations.more")
                    : this.page == 0 ? Component.translatable("gui.vstorage.craft.tab.tooltip")
                    : station == null ? Component.translatable("gui.vstorage.stations.choose")
                    : station.icon().toStack(1).getHoverName();
            graphics.setTooltipForNextFrame(this.font, List.of(text), Optional.empty(), mouseX, mouseY);
        }
    }

    /**
     * Polls, and rebuilds the visible list when the answer changed.
     *
     * <p>Only while the tab is open. A closed tab is a closed screen as far as the network is concerned, which is
     * §10's "no work at all happens for a network with no open terminal" applied to a thing that is technically
     * always on the screen.
     */
    @Override
    public void tick() {
        super.tick();
        this.ticks++;
        if (!this.isOpen) {
            return;
        }
        boolean online = BackpackStripView.synced() && BackpackStripView.connected()
                && BackpackStripView.status() == NetworkStatus.ACTIVE;
        if (online && !this.stationsOnline) {
            // The open-time request can be refused while the network boots or the player is out of reach.
            // Retry once on recovery, rather than walking every Tool Link on each polling tick (§10).
            BackpackWorkstationMenu resolvedMenu = this.getContainer().workstations(this.screen.getMenu());
            if (resolvedMenu != this.stationMenu || resolvedMenu != null && this.stationPage == null) {
                this.stationMenu = resolvedMenu;
                this.stationPage = resolvedMenu == null ? null : new BackpackWorkstationPage(resolvedMenu);
                this.planner = resolvedMenu == null ? null : new PlannerOverlay(resolvedMenu, this.font);
                this.plannerRevision = Long.MIN_VALUE;
                this.layout();
            }
            this.requestStations();
        } else if (!online && this.stationsOnline && this.stationMenu != null) {
            this.stationMenu.applyStations(List.of());
        }
        this.stationsOnline = online;
        if (this.craftingAvailable != BackpackStripView.canCraft()) this.layoutActionRail();
        if (!BackpackStripView.canCraft()) {
            this.craftMode = false;
            if (this.planner != null) this.planner.close();
        }
        if (this.stationMenu != null && BackpackStripView.revision() != this.plannerRevision) {
            this.stationMenu.applySync(new vstorage.network.payload.TerminalSyncPayload(
                    this.screen.getMenu().containerId, true, BackpackStripView.status(), BackpackStripView.entries(),
                    BackpackStripView.canCraft(), true));
            this.plannerRevision = BackpackStripView.revision();
        }
        if (this.planner != null && this.stationMenu != null) {
            var selection = this.stationMenu.takeCraftSelection();
            if (selection != null && BackpackStripView.canCraft()) {
                this.craftMode = true;
                this.recipeChoicesOpen = false;
                this.showHelp = false;
                this.planner.open(selection.resource(), selection.recipe());
            }
            this.planner.tick();
        }
        if (this.stationPage != null) this.stationPage.tick();
        boolean active = this.stationMenu != null && this.stationMenu.inlineStation() != null;
        if (active != this.stationActive) {
            this.stationActive = active;
            this.recipeChoicesOpen = false;
            this.craftingControls.forEach(button -> button.setVisible(!active));
            this.layout();
        }
        this.claimXp.setVisible(active && vstorage.client.StationBankView.active());
        this.syncSearchFromBridge();
        if (this.ticks % POLL_TICKS == 0 || !BackpackStripView.synced()) {
            ClientPacketDistributor.sendToServer(StripActionPayload.refresh(
                    BackpackStripView.revision(), BackpackStripView.status(), BackpackStripView.canCraft()));
        }
        if (BackpackStripView.revision() != this.builtFrom || this.stationMenu != null
                && this.builtCraftRevision != this.stationMenu.recentCrafts().revision()
                || this.heldOrder.holding() != Minecraft.getInstance().hasShiftDown()) {
            this.refreshRows();
        }
    }

    private long builtCraftRevision = Long.MIN_VALUE;

    private void syncSearchFromBridge() {
        var mode = VSConfig.CLIENT.searchMode();
        String external = SearchBridge.pull();
        if (mode != this.searchSync.mode()) this.searchSync.select(mode, this.query, external);
        else this.searchSync.poll(external);
    }

    private void rebuild() {
        this.heldOrder.reset();
        this.refreshRows();
    }

    private void refreshRows() {
        this.builtFrom = BackpackStripView.revision();
        this.builtCraftRevision = this.stationMenu == null ? Long.MIN_VALUE : this.stationMenu.recentCrafts().revision();
        this.visible = TerminalView.build(
                BackpackStripView.entries(),
                this.query,
                this.sort,
                this.reverse,
                this.expanded,
                this.stationMenu == null ? new vstorage.crafting.RecentCrafts<>() : this.stationMenu.recentCrafts(),
                this.heldOrder, Minecraft.getInstance().hasShiftDown());
        int maxRow = Math.max(0, (this.visible.size() + this.columns - 1) / this.columns - this.rows);
        this.scrollRow = Math.clamp(this.scrollRow, 0, maxRow);
    }

    private void send(StripActionPayload.Action action, ItemResource resource, int amount, boolean confirmed) {
        ClientPacketDistributor.sendToServer(
                new StripActionPayload(action, resource, amount, confirmed, BackpackStripView.revision()));
    }

    // ------------------------------------------------------------------ input

    /**
     * Opening the tab asks immediately rather than waiting for the poll.
     *
     * <p>A second of blank column on every open would make the strip feel broken in the case it is most used:
     * open the pack, glance at the network, close it again.
     */
    @Override
    protected void onTabOpen() {
        super.onTabOpen();
        this.heldOrder.reset();
        this.stationsOnline = false;
        this.layout();
        this.searchSync.select(VSConfig.CLIENT.searchMode(), this.query, SearchBridge.pull());
        String fromTerminal = BackpackStripView.takeCarriedQuery();
        if (fromTerminal != null) this.search.editBox.setValue(fromTerminal);
        ClientPacketDistributor.sendToServer(StripActionPayload.refresh(Long.MIN_VALUE));
        this.send(StripActionPayload.Action.KEEP_SETTINGS, ItemResource.EMPTY, 0, false);
        this.stationMenu = this.getContainer().workstations(this.screen.getMenu());
        this.stationPage = this.stationMenu == null ? null : new BackpackWorkstationPage(this.stationMenu);
        this.planner = this.stationMenu == null ? null : new PlannerOverlay(this.stationMenu, this.font);
        this.plannerRevision = Long.MIN_VALUE;
        if (this.stationMenu != null) this.stationMenu.applyStations(List.of());
        this.layout();
    }

    /**
     * Closing the tab forgets the list.
     *
     * <p>The client's view is a static (there is only ever one storage screen open), so a stale list would be
     * drawn for the frame or two before the next answer arrived — beside a <em>different</em> pack, on a
     * different network, which is the one way this could show a number that was never true. "Reading the
     * network…" for a moment is the honest state.
     */
    @Override
    protected void onTabClose() {
        super.onTabClose();
        if (this.stationMenu != null) this.stationMenu.applyInlineStation(
                new vstorage.network.payload.StationInlineSyncPayload(this.screen.getMenu().containerId,
                        Long.MIN_VALUE, "", "", List.of(), List.of()));
        this.stationPage = null;
        this.stationActive = false;
        this.recipeChoicesOpen = false;
        this.stationsOnline = false;
        this.craftingControls.forEach(button -> button.setVisible(true));
        if (this.planner != null) this.planner.close();
        this.planner = null;
        this.craftMode = false;
        this.claimXp.setVisible(false);
        // A hidden search box must stop receiving keyboard input through the root listener's focus chain.
        this.setFocused(null);
        this.setDragging(false);
        this.search.setFocused(false);
        this.showHelp = false;
        this.anchor();
        this.screen.getCraftingUIAddition().onCraftingSlotsHidden();
        BackpackStripView.clear();
        this.builtFrom = Long.MIN_VALUE;
        this.visible = List.of();
    }

    boolean isSearchFocused() {
        return this.isOpen && this.search.isFocused();
    }

    @Override
    public Optional<net.minecraft.client.gui.components.events.GuiEventListener> getChildAt(double mouseX, double mouseY) {
        // Core inserts a title Label before the search widget, even for an empty title. Its supplied width
        // spans the header and its hit rectangle overlaps most of our search box. CompositeWidgetBase tests
        // only the first hovered child, so clicking that invisible label never reaches EditBox or gives it
        // focus. Labels are decoration here; exclude them from hit testing for both click and caret drag.
        for (var child : this.children()) {
            if (!(child instanceof net.p3pp3rf1y.sophisticatedcore.client.gui.controls.Label)
                    && child.isMouseOver(mouseX, mouseY)) return Optional.of(child);
        }
        return Optional.empty();
    }

    /** Root dispatch also calls this when a focused search receives a click outside the left window. */
    void unfocusSearchOutside(double mouseX, double mouseY) {
        if (this.isSearchFocused() && !this.search.isMouseOver(mouseX, mouseY)) {
            this.search.setFocused(false);
            this.setFocused(null);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean repeatCraft = this.lastShiftCraft && doubleClick;
        this.lastShiftCraft = false;
        this.unfocusSearchOutside(event.x(), event.y());
        var outputSlot = this.getContainer().getSlots().get(9);
        this.lastShiftCraft = this.isOpen && !this.stationActive && event.button() == 0 && event.hasShiftDown()
                && this.screen.getMenu().getCarried().isEmpty()
                && event.x() >= this.screen.getLeftPos() + outputSlot.x
                && event.x() < this.screen.getLeftPos() + outputSlot.x + 16
                && event.y() >= this.screen.getTopPos() + outputSlot.y
                && event.y() < this.screen.getTopPos() + outputSlot.y + 16;
        if (this.lastShiftCraft && repeatCraft) {
            this.getContainer().craftMaximum();
            return true;
        }
        if (this.isOpen && this.planner != null && this.planner.isOpen())
            return this.planner.click(event.x(), event.y(), this.bodyLeft(), this.y, this.contentWidth);
        BackpackRecipeChoices choices = this.recipeChoices();
        if (choices != null && choices.contains(event.x(), event.y())) {
            int result = choices.at(event.x(), event.y());
            if (event.button() == 0 && result >= 0) {
                this.getContainer().selectCraftingResult(result);
                this.recipeChoicesOpen = false;
            }
            this.setFocused(null);
            return true;
        }
        if (choices != null && !this.craftingControls.get(6).isMouseOver(event.x(), event.y()))
            this.recipeChoicesOpen = false;
        if (this.isOpen && this.stationActive && this.stationPage != null
                && this.stationPage.click(event, doubleClick)) {
            this.setFocused(null);
            this.setDragging(true);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean lastShiftCraft;

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.isOpen && this.stationPage != null && this.stationPage.release(event)) {
            this.setDragging(false);
            return true;
        }
        return super.mouseReleased(event);
    }

    /** Screen-level dispatch reaches the terminal even when the native backpack owns keyboard focus. */
    boolean quickDeposit(KeyEvent event) {
        if (!vstorage.client.VSKeyMappings.QUICK_DEPOSIT.matches(event)) return false;
        boolean fresh = this.depositKey.press();
        if (!this.terminalOpen()) return false;
        if (this.isSearchFocused() || this.stationActive || this.planner != null && this.planner.isOpen()) return false;
        if (fresh) this.send(VSConfig.CLIENT.backpackShiftClickToNetwork.get()
                ? StripActionPayload.Action.DEPOSIT_PLAYER : StripActionPayload.Action.DEPOSIT_PLAYER_TO_BACKPACK,
                ItemResource.EMPTY, 0, false);
        return true;
    }

    void releaseDeposit(KeyEvent event) {
        if (vstorage.client.VSKeyMappings.QUICK_DEPOSIT.matches(event)) this.depositKey.release();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.recipeChoicesOpen && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            this.recipeChoicesOpen = false;
            return true;
        }
        if (this.isOpen && this.planner != null && this.planner.isOpen() && this.planner.keyPressed(event.key())) return true;
        if (this.isOpen && this.planner != null && this.planner.isOpen() && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            this.planner.close();
            return true;
        }
        if (this.isOpen && !this.isSearchFocused() && this.stationPage != null && this.stationPage.key(event)) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (this.isOpen && this.planner != null && this.planner.isOpen()
                && this.planner.charTyped((char) event.codepoint())) return true;
        if (this.isOpen && !this.isSearchFocused() && this.stationPage != null && this.stationPage.character(event)) return true;
        return super.charTyped(event);
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused && this.search != null) {
            this.search.setFocused(false);
            this.setFocused(null);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (this.isOpen && this.planner != null && this.planner.isOpen()) return this.planner.scroll(deltaY);
        BackpackRecipeChoices choices = this.recipeChoices();
        if (choices != null && choices.contains(mouseX, mouseY)) {
            this.recipeChoiceRow -= (int) Math.signum(deltaY);
            this.recipeChoices();
            return true;
        }
        if (this.isOpen && this.stationPage != null && this.stationPage.scroll(mouseX, mouseY, deltaY)) return true;
        if (this.isOpen && this.stationControls.stream().anyMatch(button -> button.isMouseOver(mouseX, mouseY))) {
            this.stationOffset = BackpackStationTabs.scrollPage(this.stationRows().size(), this.stationOffset, deltaY);
            return true;
        }
        if (this.isOpen && (this.column.isMouseOver(mouseX, mouseY) || this.scrollbar.isMouseOver(mouseX, mouseY))) {
            if (this.showHelp) {
                this.helpScroll = Math.clamp(this.helpScroll - (int) Math.signum(deltaY) * 3, 0,
                        Math.max(0, this.helpLines().size() - this.helpVisibleLines()));
                return true;
            }
            int maxRow = Math.max(0, (this.visible.size() + this.columns - 1) / this.columns - this.rows);
            this.scrollRow = Math.clamp(this.scrollRow - (int) Math.signum(deltaY), 0, maxRow);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.isOpen && this.planner != null && this.planner.isOpen()) return true;
        if (this.isOpen && this.stationPage != null && this.stationPage.drag(event, dragX, dragY)) return true;
        if (this.isDragging() && this.getFocused() == this.grip) {
            return this.grip.mouseDragged(event, dragX, dragY);
        }
        if (this.isDragging() && this.getFocused() == this.scrollbar) {
            return this.scrollbar.mouseDragged(event, dragX, dragY);
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    /**
     * A click on one cell.
     *
     * <p>Left takes a stack onto the native cursor, right takes half, and Shift sends it to inventory instead.
     * A click while carrying something deposits it, including over empty grid cells.
     *
     * <p>A group opens on click rather than withdrawing, exactly as in the terminal (§4.13): the front of a pile
     * of twelve pickaxes is not a thing you can take.
     */
    private void clickCell(int index, MouseButtonEvent event) {
        if (this.showHelp) {
            this.showHelp = false;
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean carrying = minecraft.player != null
                && !minecraft.player.containerMenu.getCarried().isEmpty();
        if (carrying) {
            this.send(StripActionPayload.Action.DEPOSIT_CARRIED, ItemResource.EMPTY, 0, false);
            return;
        }
        if (index < 0 || index >= this.visible.size()) {
            return;
        }
        TerminalCell cell = this.visible.get(index);

        if (cell.total() <= 0) return;

        if (cell.isGroup()) {
            Item item = cell.resource().getItem();
            if (!this.expanded.remove(item)) {
                this.expanded.add(item);
            }
            this.rebuild();
            return;
        }

        ItemResource resource = cell.resource();
        if (this.craftMode && this.planner != null && BackpackStripView.canCraft()) {
            this.recipeChoicesOpen = false;
            this.planner.open(resource);
            return;
        }
        int max = resource.getMaxStackSize();
        int amount = minecraft.hasControlDown() ? 1
                : event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? Math.max(1, max / 2) : max;

        // §5.3 — the second click within the window carries the confirmation the server asked for. Armed by the
        // server's refusal rather than by the click, so a row with no reserve never needs two clicks.
        boolean confirmed = resource.equals(this.armed) && this.ticks - this.armedAt < CONFIRM_TICKS;
        this.armed = resource;
        this.armedAt = this.ticks;
        this.send(minecraft.hasShiftDown() ? StripActionPayload.Action.WITHDRAW
                : StripActionPayload.Action.WITHDRAW_CARRIED, resource, amount, confirmed);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
        GuiHelper.renderTabBackground(graphics, this.nativePosition.x(), this.nativePosition.y(),
                DEFAULT_WIDTH, DEFAULT_HEIGHT);
        if (!this.isOpen) {
            return;
        }
        int bodyWidth = TerminalGeometry.panelWidth(this.columns);
        VSPanel.panel(graphics, this.bodyLeft(), this.y, bodyWidth, TerminalGeometry.panelCardHeight(this.rows, true));
        VSPanel.panel(graphics, this.x, this.equipmentTop(), TerminalGeometry.EQUIP_WIDTH, TerminalGeometry.EQUIP_HEIGHT);
        VSPanel.inset(graphics, this.x + TerminalGeometry.EQUIP_PAD, this.equipmentTop() + TerminalGeometry.EQUIP_PAD,
                CELL + TerminalGeometry.WELL_PAD * 2, TerminalGeometry.EQUIP_SLOTS * CELL + TerminalGeometry.WELL_PAD * 2);
        for (int i = 0; i < TerminalGeometry.EQUIP_SLOTS; i++) VSPanel.slot(graphics,
                this.x + TerminalGeometry.equipInset(),
                this.equipmentTop() + TerminalGeometry.equipInset() + i * CELL);
        graphics.text(this.font, VSPanel.clip(this.font, Component.translatable("gui.vstorage.strip.title"),
                bodyWidth - SEARCH_WIDTH - TerminalGeometry.CARD_PAD * 2 - GAP),
                this.bodyLeft() + TerminalGeometry.CARD_PAD, this.y + TerminalGeometry.TITLE_Y, VSPanel.LABEL, false);
        VSPanel.inset(graphics, this.bodyRight() - TerminalGeometry.CARD_PAD - SEARCH_WIDTH,
                this.y + TerminalGeometry.SEARCH_WELL_Y, SEARCH_WIDTH + 2, TerminalGeometry.SEARCH_HEIGHT + 2);
        this.drawStatus(graphics);
        VSPanel.header(graphics, this.font, this.stationActive && this.stationMenu != null
                        ? Component.literal(this.stationMenu.inlineStationTitle()) : Component.translatable("gui.vstorage.strip.crafting"),
                this.gridLeft(), this.y + TerminalGeometry.craftingHeaderY(this.rows), this.contentWidth);
        if (this.stationActive) return;
        VSPanel.inset(graphics, this.bodyLeft() + TerminalGeometry.CARD_PAD,
                this.y + TerminalGeometry.craftingWellTop(this.rows),
                bodyWidth - TerminalGeometry.CARD_PAD * 2, 3 * CELL + TerminalGeometry.WELL_PAD * 2);
        for (int i = 0; i < 9; i++) {
            VSPanel.slot(graphics, this.gridLeft() + i % 3 * CELL, this.craftingTop + i / 3 * CELL);
        }
        VSPanel.slot(graphics, this.gridLeft() + CRAFT_RESULT_X, this.craftingTop + CELL);
        int arrowX = this.gridLeft() + CRAFT_ARROW_X;
        int arrowY = this.craftingTop + 26;
        graphics.fill(arrowX, arrowY, arrowX + CRAFT_ARROW_WIDTH - 6, arrowY + 3, VSPanel.SHADOW);
        for (int i = 0; i < 5; i++) {
            graphics.fill(arrowX + CRAFT_ARROW_WIDTH - 6 + i, arrowY - 4 + i,
                    arrowX + CRAFT_ARROW_WIDTH - 5 + i, arrowY + 7 - i, VSPanel.SHADOW);
        }
    }

    private void drawStatus(GuiGraphicsExtractor graphics) {
        int y = this.y + TerminalGeometry.statusY(this.rows);
        Component status = Component.translatable(!BackpackStripView.synced() ? "gui.vstorage.strip.status.loading"
                : BackpackStripView.connected() ? "gui.vstorage.strip.status.connected" : "gui.vstorage.strip.status.offline");
        int statusWidth = this.font.width(status);
        Component count = Component.translatable("gui.vstorage.status.types", this.visible.size(), BackpackStripView.entries().size());
        graphics.text(this.font, VSPanel.clip(this.font, count, this.contentWidth - statusWidth - 6),
                this.gridLeft(), y, VSPanel.TEXT_DIM, false);
        graphics.text(this.font, status, this.gridLeft() + this.contentWidth - statusWidth, y,
                BackpackStripView.connected() ? VSPanel.LABEL : VSPanel.DANGER, false);
    }

    @Override
    protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractWidget(graphics, mouseX, mouseY, partialTick);
        if (this.isOpen && this.stationActive && this.stationPage != null) {
            this.stationPage.draw(graphics, mouseX, mouseY, partialTick);
            this.stationPage.tooltip(graphics, mouseX, mouseY);
        }
        if (this.isOpen && !this.stationActive && this.getContainer().shouldRefillCraftingGrid()) {
            var button = this.craftingControls.get(3);
            graphics.fill(button.getX() + BUTTON - 5, button.getY() + BUTTON - 5,
                    button.getX() + BUTTON - 2, button.getY() + BUTTON - 2, VSPanel.GOOD);
        }
        if (this.isOpen && this.planner != null && this.planner.isOpen())
            this.planner.draw(graphics, this.bodyLeft(), this.y, this.contentWidth);
    }

    /**
     * The center recipe tile opens actual matching outputs, as Core's native crafting upgrade does.
     * Four visible rows keep the chooser within even the shortest terminal; wheel scrolling reaches the rest.
     * The same bounds drive rendering, clicks and slot coverage, so choosing a recipe cannot withdraw an item
     * from the network or pick up an ingredient underneath the popup (OVERVIEW §9.1).
     */
    private @Nullable BackpackRecipeChoices recipeChoices() {
        if (!this.isOpen || this.stationActive || !this.recipeChoicesOpen) return null;
        int count = this.getContainer().getMatchedCraftingResults().size();
        BackpackRecipeChoices choices = BackpackRecipeChoices.fit(
                this.gridLeft() + this.contentWidth + TerminalGeometry.WELL_PAD,
                this.craftingTop, count, this.recipeChoiceRow);
        if (choices == null) {
            this.recipeChoicesOpen = false;
            return null;
        }
        this.recipeChoiceRow = choices.first() / choices.columns();
        return choices;
    }

    @Override
    public boolean slotIsNotCoveredAt(Slot slot, double mouseX, double mouseY) {
        BackpackRecipeChoices choices = this.recipeChoices();
        return choices == null || !choices.contains(mouseX, mouseY);
    }

    @Override
    public void extractForeground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        BackpackRecipeChoices choices = this.recipeChoices();
        if (choices == null) return;
        graphics.nextStratum();
        VSPanel.panel(graphics, choices.x(), choices.y(), choices.width(), choices.height());
        List<ItemStack> results = this.getContainer().getMatchedCraftingResults();
        int end = Math.min(results.size(), choices.first() + choices.rows() * choices.columns());
        int hovered = choices.at(mouseX, mouseY);
        for (int index = choices.first(); index < end; index++) {
            int cell = index - choices.first();
            int x = choices.x() + TerminalGeometry.WELL_PAD + cell % choices.columns() * CELL;
            int y = choices.y() + TerminalGeometry.WELL_PAD + cell / choices.columns() * CELL;
            VSPanel.slot(graphics, x, y);
            graphics.item(results.get(index), x + 1, y + 1);
            if (index == hovered) graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, VSPanel.HOVER);
        }
    }

    public record HoveredCell(ItemResource resource, int x, int y) {}

    public boolean terminalOpen() { return this.isOpen; }

    @Override
    public boolean autocraftActive() {
        return this.isOpen && this.craftMode && this.planner != null
                && this.stationMenu != null && BackpackStripView.canCraft();
    }

    @Override
    public void requestAutocraft(ItemResource resource, Identifier recipe) {
        if (this.autocraftActive() && !resource.isEmpty()) this.stationMenu.requestCraftPlan(resource, recipe);
    }

    @Override
    public List<ItemDropTarget.Zone> itemDropZones() {
        if (!this.autocraftActive()) return List.of();
        return List.of(new ItemDropTarget.Zone(new Rect2i(
                this.gridLeft(), this.column.getY(), this.columns * CELL, this.rows * CELL),
                resource -> this.requestAutocraft(resource, PlanEntry.NO_RECIPE)));
    }

    /** Virtual cells and planner rows are explicit JEI identities; real crafting slots remain Core's. */
    public @Nullable HoveredCell hoveredCell(double mouseX, double mouseY) {
        if (!this.isOpen) return null;
        BackpackRecipeChoices choices = this.recipeChoices();
        if (choices != null && choices.contains(mouseX, mouseY)) {
            int result = choices.at(mouseX, mouseY);
            return result < 0 ? null : new HoveredCell(ItemResource.of(this.getContainer().getMatchedCraftingResults().get(result)),
                    choices.x() + TerminalGeometry.WELL_PAD + (result - choices.first()) % choices.columns() * CELL,
                    choices.y() + TerminalGeometry.WELL_PAD + (result - choices.first()) / choices.columns() * CELL);
        }
        if (this.planner != null && this.planner.isOpen()) {
            var cell = this.planner.hovered(mouseX, mouseY, this.bodyLeft(), this.y, this.contentWidth);
            return cell == null ? null : new HoveredCell(cell.resource(), cell.x(), cell.y());
        }
        if (this.showHelp) return null;
        int index = this.cellAt(mouseX, mouseY);
        if (index < 0 || this.visible.get(index).isGroup() || this.visible.get(index).total() <= 0) return null;
        return new HoveredCell(this.visible.get(index).resource(),
                this.gridLeft() + index % this.columns * CELL,
                this.column.getY() + (index / this.columns - this.scrollRow) * CELL);
    }

    /** The cell under the mouse, or -1. */
    private int cellAt(double mouseX, double mouseY) {
        if (!this.column.isMouseOver(mouseX, mouseY)) {
            return -1;
        }
        int localX = (int) mouseX - this.column.getX() - (this.contentWidth - this.columns * CELL) / 2;
        if (localX < 0 || localX >= this.columns * CELL) {
            return -1;
        }
        int localY = (int) mouseY - this.column.getY();
        int index = (this.scrollRow + localY / CELL) * this.columns + localX / CELL;
        return index < this.visible.size() ? index : -1;
    }

    private void drawColumn(GuiGraphicsExtractor graphics, int left, int top) {
        int pad = TerminalGeometry.WELL_PAD;
        VSPanel.inset(graphics, left - pad, top - pad, this.contentWidth + pad * 2, this.rows * CELL + pad * 2);
        if (this.showHelp) {
            this.drawHelp(graphics, left, top);
            return;
        }
        for (int row = 0; row < this.rows; row++) {
            for (int col = 0; col < this.columns; col++) {
                VSPanel.slot(graphics, left + col * CELL, top + row * CELL);
            }
        }

        if (!BackpackStripView.connected()) {
            // §9.1 — out of reach greys out *with the reason*, because "walk closer" and "build a Resonator" are
            // different errands and an empty column says neither.
            this.drawMessage(graphics, left, top, Component.translatable(reasonOrEmpty()));
            return;
        }
        if (!BackpackStripView.synced()) {
            this.drawMessage(graphics, left, top, Component.translatable("gui.vstorage.empty.loading"));
            return;
        }
        if (BackpackStripView.status() != NetworkStatus.ACTIVE) {
            this.drawMessage(
                    graphics,
                    left,
                    top,
                    Component.translatable(
                            BackpackStripView.status() == NetworkStatus.HUB_CONFLICT
                                    ? "gui.vstorage.empty.conflict"
                                    : "gui.vstorage.empty.no_hub"));
            return;
        }
        if (this.visible.isEmpty()) {
            this.drawMessage(
                    graphics,
                    left,
                    top,
                    Component.translatable(
                            this.query.isBlank() ? "gui.vstorage.empty.network" : "gui.vstorage.empty.search"));
            return;
        }

        for (int row = 0; row < this.rows; row++) {
            for (int col = 0; col < this.columns; col++) {
                int index = (this.scrollRow + row) * this.columns + col;
                if (index >= this.visible.size()) {
                    return;
                }
                TerminalCell cell = this.visible.get(index);
                int x = left + (this.contentWidth - this.columns * CELL) / 2 + col * CELL;
                int y = top + row * CELL;
                if (cell.total() <= 0) continue;
                ItemStack stack = cell.entry().resource().toStack(1);
                graphics.item(stack, x, y);
                VSPanel.countedItemDecorations(graphics, this.font, stack, x, y, cell.total());
                if (cell.isGroup()) {
                    graphics.fill(x + 1, y + 1, x + 4, y + 4, cell.expanded() ? 0xFFFFD24A : 0xFF8B8B8B);
                }
                if (cell.entry().availableNow() <= 0) {
                    // §3.3 — listed but not takeable, and marked, because a row that looks available and is not
                    // is worse than no row.
                    graphics.fill(x + 1, y + 1, x + 17, y + 17, 0x66000000);
                }
            }
        }
    }

    /** A sentence in the middle of the column, wrapped to its width. */
    private void drawMessage(GuiGraphicsExtractor graphics, int left, int top, Component message) {
        int width = this.contentWidth;
        List<net.minecraft.util.FormattedCharSequence> lines = this.font.split(message, width - 4);
        int y = top + Math.max(2, (this.rows * CELL - lines.size() * 9) / 2);
        // Keep messages readable while retaining the full terminal's visible grid structure.
        int boxHeight = Math.min(this.rows * CELL, lines.size() * 9 + 4);
        graphics.fill(left + 1, y - 2, left + width - 1, y - 2 + boxHeight, VSPanel.BACKGROUND);
        graphics.enableScissor(left, top, left + width, top + this.rows * CELL);
        for (int line = 0; line < lines.size(); line++) {
            graphics.text(this.font, lines.get(line), left + (width - this.font.width(lines.get(line))) / 2,
                    y + line * 9, VSPanel.LABEL, false);
        }
        graphics.disableScissor();
    }

    private List<net.minecraft.util.FormattedCharSequence> helpLines() {
        List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
        for (String key : List.of("gui.vstorage.strip.help", "gui.vstorage.tooltip.gestures",
                "gui.vstorage.strip.help.deposit", "gui.vstorage.strip.help.search", "gui.vstorage.strip.refill",
                "gui.vstorage.strip.clear", "gui.vstorage.strip.resize", "gui.vstorage.strip.help.close")) {
            lines.addAll(this.font.split(Component.translatable(key), this.contentWidth - 10));
            lines.add(net.minecraft.util.FormattedCharSequence.EMPTY);
        }
        return lines;
    }

    private int helpVisibleLines() {
        return Math.max(1, (this.rows * CELL - 10) / 10);
    }

    private void drawHelp(GuiGraphicsExtractor graphics, int left, int top) {
        var lines = this.helpLines();
        this.helpScroll = Math.clamp(this.helpScroll, 0, Math.max(0, lines.size() - this.helpVisibleLines()));
        graphics.enableScissor(left, top, left + this.contentWidth, top + this.rows * CELL);
        for (int i = 0; i < this.helpVisibleLines() && i + this.helpScroll < lines.size(); i++) {
            graphics.text(this.font, lines.get(i + this.helpScroll), left + 5, top + 5 + i * 10, VSPanel.TEXT, false);
        }
        graphics.disableScissor();
    }

    private static String reasonOrEmpty() {
        String key = BackpackStripView.reasonKey();
        return key.isEmpty() ? "message.vstorage.wireless.unlinked" : key;
    }

    @Override
    public void extractTooltip(Screen tooltipScreen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractTooltip(tooltipScreen, graphics, mouseX, mouseY);
        if (!this.isOpen) {
            return;
        }
        if (this.planner != null && this.planner.isOpen()) {
            var cell = this.planner.hovered(mouseX, mouseY, this.bodyLeft(), this.y, this.contentWidth);
            if (cell != null) graphics.setTooltipForNextFrame(this.font,
                    List.of(cell.resource().getHoverName()), Optional.empty(), mouseX, mouseY);
            return;
        }
        BackpackRecipeChoices choices = this.recipeChoices();
        if (choices != null && choices.contains(mouseX, mouseY)) {
            int result = choices.at(mouseX, mouseY);
            if (result >= 0) graphics.setTooltipForNextFrame(this.font,
                    this.getContainer().getMatchedCraftingResults().get(result), mouseX, mouseY);
            return;
        }
        if (mouseX >= this.nativePosition.x() && mouseX < this.nativePosition.x() + DEFAULT_WIDTH
                && mouseY >= this.nativePosition.y() && mouseY < this.nativePosition.y() + DEFAULT_HEIGHT) {
            graphics.setTooltipForNextFrame(this.font, List.of(Component.translatable("gui.vstorage.strip.hide")),
                    Optional.empty(), mouseX, mouseY);
        }
        if (mouseX >= this.gridLeft() && mouseX < this.gridLeft() + this.contentWidth
                && mouseY >= this.y + TerminalGeometry.statusY(this.rows)
                && mouseY < this.y + TerminalGeometry.statusY(this.rows) + TerminalGeometry.LINE) {
            String statusKey = !BackpackStripView.synced() ? "gui.vstorage.empty.loading"
                    : !BackpackStripView.connected() ? reasonOrEmpty()
                    : BackpackStripView.status() == NetworkStatus.ACTIVE ? "gui.vstorage.strip.connected"
                    : BackpackStripView.status() == NetworkStatus.HUB_CONFLICT
                            ? "gui.vstorage.empty.conflict" : "gui.vstorage.empty.no_hub";
            Component status = Component.translatable(statusKey);
            graphics.setTooltipForNextFrame(this.font, List.of(status), Optional.empty(), mouseX, mouseY);
        }
        int index = this.cellAt(mouseX, mouseY);
        if (index < 0 || this.showHelp) {
            return;
        }
        TerminalCell cell = this.visible.get(index);
        if (cell.total() <= 0) return;
        ItemStack stack = cell.entry().resource().toStack(1);
        List<Component> lines = new ArrayList<>();
        lines.add(stack.getHoverName());
        lines.add(Component.translatable("gui.vstorage.tooltip.stored", VSPanel.fullCount(cell.total()))
                .withStyle(ChatFormatting.GRAY));
        if (cell.isGroup()) {
            lines.add(Component.translatable("gui.vstorage.tooltip.group", cell.members().size())
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        if (cell.entry().reserved() > 0) {
            lines.add(Component.translatable(
                            "gui.vstorage.tooltip.reserved", VSPanel.fullCount(cell.entry().reserved()))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        lines.add(Component.translatable("gui.vstorage.tooltip.gestures").withStyle(ChatFormatting.DARK_GRAY));
        graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
    }

    // ------------------------------------------------------------------ children

    /**
     * A vanilla edit box in Core's widget tree, including its mouse and text-input behavior.
     *
     * <p>Core's TextBox forwards rendering and typing but has no mouse-click handler. Using it directly left
     * the relocated search field unfocusable even after root dispatch was fixed. Keeping the real EditBox
     * also preserves caret placement, double-click selection, drag selection and IME input.
     */
    private static final class SearchBox extends WidgetBase {
        private final EditBox editBox;

        private SearchBox(Position position) {
            super(position, new Dimension(SEARCH_WIDTH, TerminalGeometry.SEARCH_HEIGHT));
            this.editBox = new EditBox(this.font, position.x() + 1, position.y() + 1,
                    SEARCH_WIDTH - 2, TerminalGeometry.SEARCH_HEIGHT, Component.translatable("gui.vstorage.search.hint"));
            this.editBox.setBordered(false);
            this.editBox.setTextColor(VSPanel.TEXT);
            this.editBox.setMaxLength(64);
            this.editBox.setHint(Component.translatable("gui.vstorage.search.hint"));
        }

        @Override
        public void setPosition(Position position) {
            super.setPosition(position);
            this.editBox.setX(position.x() + 1);
            this.editBox.setY(position.y() + 1);
        }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {}

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            this.editBox.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public void setFocused(boolean focused) {
            super.setFocused(focused);
            this.editBox.setFocused(focused);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() != 0 || !this.isMouseOver(event.x(), event.y())) {
                return false;
            }
            this.setFocused(true);
            this.editBox.onClick(event, doubleClick);
            return true;
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
            return this.editBox.mouseDragged(event, dragX, dragY);
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (!this.isFocused()) {
                return false;
            }
            this.editBox.keyPressed(event);
            // Inventory keybinds must not close the backpack while the player is typing a search.
            return event.key() != GLFW.GLFW_KEY_ESCAPE;
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            return this.editBox.charTyped(event);
        }

        @Override
        public boolean preeditUpdated(@Nullable PreeditEvent event) {
            return this.editBox.preeditUpdated(event);
        }
    }

    /**
     * The item column itself.
     *
     * <p>A widget rather than something the tab draws directly, because Sophisticated sizes an open tab from its
     * children's bounds and routes clicks and hover through them. Drawing outside that would mean a tab whose
     * panel was the wrong size and whose clicks landed on the storage slots behind it.
     */
    private static final class ItemColumn extends WidgetBase {
        private final BackpackTerminalTab tab;

        private ItemColumn(BackpackTerminalTab tab) {
            super(new Position(0, 0), new Dimension(CELL, CELL));
            this.tab = tab;
        }

        private void place(int x, int y, int width, int height) {
            this.setPosition(new Position(x, y));
            this.updateDimensions(width, height);
        }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
            this.tab.drawColumn(graphics, this.x, this.y);
        }

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            if (this.isHovered && !this.tab.showHelp) {
                int index = this.tab.cellAt(mouseX, mouseY);
                if (index >= 0) {
                    int row = index / this.tab.columns - this.tab.scrollRow;
                    int col = index % this.tab.columns;
                    graphics.fill(
                            this.x + (this.tab.contentWidth - this.tab.columns * CELL) / 2 + col * CELL + 1,
                            this.y + row * CELL + 1,
                            this.x + (this.tab.contentWidth - this.tab.columns * CELL) / 2 + col * CELL + 17,
                            this.y + row * CELL + 17,
                            VSPanel.HOVER);
                }
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (!this.isMouseOver(event.x(), event.y()) || event.button() < 0 || event.button() > 2) {
                return false;
            }
            this.tab.clickCell(this.tab.cellAt(event.x(), event.y()), event);
            return true;
        }
    }

    /** The detached rail scrolls whichever content is visible, including the help page. */
    private static final class ScrollBar extends WidgetBase {
        private final BackpackTerminalTab tab;

        private ScrollBar(BackpackTerminalTab tab) {
            super(new Position(0, 0), new Dimension(VSPanel.SCROLLBAR_WIDTH, CELL));
            this.tab = tab;
        }

        private void place(int x, int y, int height) {
            this.setPosition(new Position(x, y));
            this.updateDimensions(BUTTON, height);
        }

        private int totalRows() {
            return this.tab.showHelp ? this.tab.helpLines().size()
                    : (this.tab.visible.size() + this.tab.columns - 1) / this.tab.columns;
        }

        private int visibleRows() {
            return this.tab.showHelp ? this.tab.helpVisibleLines() : this.tab.rows;
        }

        private int scrollRow() {
            return this.tab.showHelp ? this.tab.helpScroll : this.tab.scrollRow;
        }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
            VSPanel.panel(graphics, this.x, this.y, BUTTON, this.getHeight());
            int insetX = this.x + (BUTTON - VSPanel.SCROLLBAR_WIDTH - 2) / 2;
            int insetY = this.y + TerminalGeometry.WELL_PAD;
            int trackHeight = this.getHeight() - TerminalGeometry.WELL_PAD * 2;
            VSPanel.inset(graphics, insetX, insetY, VSPanel.SCROLLBAR_WIDTH + 2, trackHeight);
            VSPanel.scrollbar(graphics, insetX + 1, insetY, trackHeight, this.totalRows(),
                    this.visibleRows(), this.scrollRow());
        }

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

        private void scrollTo(double mouseY) {
            int total = this.totalRows();
            int max = Math.max(0, total - this.visibleRows());
            int height = this.getHeight() - TerminalGeometry.WELL_PAD * 2;
            int thumb = Math.max(8, height * this.visibleRows() / Math.max(1, total));
            int travel = Math.max(1, height - thumb);
            int row = Math.clamp((int) Math.round(
                    (mouseY - this.y - TerminalGeometry.WELL_PAD - thumb / 2.0) * max / travel), 0, max);
            if (this.tab.showHelp) {
                this.tab.helpScroll = row;
            } else {
                this.tab.scrollRow = row;
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() != 0 || !this.isMouseOver(event.x(), event.y()) || this.totalRows() <= this.visibleRows()) {
                return false;
            }
            this.scrollTo(event.y());
            return true;
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
            if (event.button() != 0) {
                return false;
            }
            this.scrollTo(event.y());
            return true;
        }
    }

    /** Lettered rail tiles match the full terminal's controls and keep the help overlay inside the open menu. */
    private static final class TextButton extends ButtonBase {
        private final BackpackTerminalTab tab;
        private final Supplier<Component> label;
        private final List<Component> tooltip;
        private final BooleanSupplier selected;

        private TextButton(BackpackTerminalTab tab, Supplier<Component> label, List<Component> tooltip,
                java.util.function.Consumer<Boolean> onPress, BooleanSupplier selected) {
            super(new Position(0, 0), new Dimension(BUTTON, BUTTON), button -> {});
            this.tab = tab;
            this.label = label;
            this.tooltip = tooltip;
            this.selected = selected;
            this.setOnClick(button -> onPress.accept(Minecraft.getInstance().hasShiftDown()));
        }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
            VSPanel.sideTab(graphics, this.x, this.y, BUTTON, this.selected.getAsBoolean(), this.isHovered);
        }

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            graphics.centeredText(this.font, this.label.get(), this.x + BUTTON / 2, this.y + 5, VSPanel.LABEL);
        }

        @Override
        public void extractTooltip(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
            if (this.isHovered && this.tab.isOpen) {
                List<Component> lines = new ArrayList<>(this.tooltip);
                if (this == this.tab.claimXp) lines.add(vstorage.client.StationBankView.currentLabel());
                if (this == this.tab.searchSyncButton) lines.add(0,
                        Component.translatable(VSConfig.CLIENT.searchMode().translationKey()));
                if (this == this.tab.shiftTarget) lines.add(Component.translatable(
                        VSConfig.CLIENT.backpackShiftClickToNetwork.get()
                                ? "gui.vstorage.strip.shift_target.system" : "gui.vstorage.strip.shift_target.backpack")
                        .withStyle(ChatFormatting.GRAY));
                if (this.tab.rail.size() > 1 && this.tab.rail.get(1) == this) {
                    lines.add(Component.translatable(this.tab.sort.translationKey()).withStyle(ChatFormatting.GRAY));
                }
                graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
            }
        }
    }

    /**
     * A tile whose face is an item.
     *
     * <p>Items rather than a texture sheet, because the mod ships no GUI atlas of its own (§8: every panel in it
     * is drawn from fills and vanilla's slot sprite) and a hopper reads as "put things away" in any resource
     * pack, at any language, with nothing to translate.
     */
    private static final class IconButton extends ButtonBase {
        private final BackpackTerminalTab tab;
        private final Supplier<ItemStack> icon;
        private final List<Component> tooltip;
        private final BooleanSupplier selected;

        private IconButton(
                BackpackTerminalTab tab,
                ItemStack icon,
                List<Component> tooltip,
                java.util.function.Consumer<Boolean> onPress) {
            this(tab, () -> icon, tooltip, onPress, () -> false);
        }

        private IconButton(
                BackpackTerminalTab tab,
                Supplier<ItemStack> icon,
                List<Component> tooltip,
                java.util.function.Consumer<Boolean> onPress,
                BooleanSupplier selected) {
            super(new Position(0, 0), new Dimension(BUTTON, BUTTON), button -> {});
            this.tab = tab;
            this.icon = icon;
            this.tooltip = tooltip;
            this.selected = selected;
            this.setOnClick(button -> onPress.accept(Minecraft.getInstance().hasShiftDown()));
        }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
            // Draw the face and icon together below so pressed keep toggles use exactly the standalone tile.
        }

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            VSPanel.sideTab(graphics, this.x, this.y, BUTTON, this.icon.get(), this.selected.getAsBoolean(), this.isHovered);
        }

        @Override
        public void extractTooltip(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
            if (this.isHovered && this.tab.isOpen) {
                List<Component> lines = new ArrayList<>(this.tooltip);
                if (this == this.tab.craftingControls.get(3)) {
                    lines.add(Component.translatable(this.tab.getContainer().shouldRefillCraftingGrid()
                            ? "gui.vstorage.strip.enabled" : "gui.vstorage.strip.disabled")
                            .withStyle(ChatFormatting.GRAY));
                }
                graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
            }
        }
    }

    /**
     * Cycles columns, or rows with Shift, within the screen's available space (OVERVIEW §9.1).
     * The label shows the fitted width, including when an older narrow-strip preference is normalized.
     */
    private static final class WidthButton extends ButtonBase {
        private final BackpackTerminalTab tab;

        private WidthButton(BackpackTerminalTab tab) {
            super(new Position(0, 0), new Dimension(BUTTON, BUTTON), button -> {});
            this.tab = tab;
            this.setOnClick(button -> {
                var limit = tab.fittedLayout(TerminalLayout.MAX_COLUMNS, TerminalLayout.MAX_ROWS);
                if (Minecraft.getInstance().hasShiftDown()) {
                    int next = tab.rows + 1;
                    tab.getContainer().setGridSize(tab.getContainer().columns(), next > limit.rows() ? 0 : next);
                } else {
                    int next = tab.columns + 1;
                    tab.getContainer().setColumns(next > limit.columns() ? 0 : next);
                }
                tab.layout();
                tab.rebuild();
            });
        }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
            VSPanel.panel(graphics, this.x, this.y, BUTTON, BUTTON);
        }

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            graphics.centeredText(
                    this.font,
                    Component.literal(Integer.toString(this.tab.columns)),
                    this.x + BUTTON / 2,
                    this.y + 4,
                    VSPanel.LABEL);
            if (this.isHovered) {
                graphics.fill(this.x + 1, this.y + 1, this.x + BUTTON - 1, this.y + BUTTON - 1, VSPanel.HOVER);
            }
        }

        @Override
        public void extractTooltip(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
            if (this.isHovered && this.tab.isOpen) {
                graphics.setTooltipForNextFrame(
                        this.font,
                        List.of(Component.translatable("gui.vstorage.strip.width"),
                                Component.literal(this.tab.columns + " × " + this.tab.rows)),
                        Optional.empty(),
                        mouseX,
                        mouseY);
            }
        }
    }

    /**
     * The left-bottom corner grows away from the backpack, so resizing cannot cover its upgrade rail.
     * Both axes remain item-sized and are clamped by the same layout that places the real crafting slots.
     */
    private static final class ResizeGrip extends WidgetBase {
        private final BackpackTerminalTab tab;
        private double startX;
        private double startY;
        private int startColumns;
        private int startRows;

        private ResizeGrip(BackpackTerminalTab tab) {
            super(new Position(0, 0), new Dimension(GRIP, GRIP));
            this.tab = tab;
        }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
            for (int i = 0; i < 3; i++) {
                graphics.horizontalLine(this.x + 1, this.x + 1 + i * 2, this.y + 2 + i * 2,
                        this.isHovered ? VSPanel.LABEL : VSPanel.SHADOW);
            }
        }

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            // The grip has no foreground; its marks are part of the card's bottom corner.
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() != 0 || !this.isMouseOver(event.x(), event.y())) {
                return false;
            }
            this.startX = event.x();
            this.startY = event.y();
            this.startColumns = this.tab.columns;
            this.startRows = this.tab.rows;
            return true;
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
            var limit = this.tab.fittedLayout(TerminalLayout.MAX_COLUMNS, TerminalLayout.MAX_ROWS);
            int columns = Math.clamp(this.startColumns + (int) Math.round((this.startX - event.x()) / CELL),
                    TerminalLayout.MIN_COLUMNS, limit.columns());
            int rows = Math.clamp(this.startRows + (int) Math.round((event.y() - this.startY) * 2 / CELL),
                    TerminalLayout.MIN_ROWS, limit.rows());
            if (columns != this.tab.columns || rows != this.tab.rows) {
                this.tab.getContainer().setGridSize(columns, rows);
                this.tab.layout();
                this.tab.rebuild();
            }
            return true;
        }

        @Override
        public void extractTooltip(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
            if (this.isHovered && this.tab.isOpen) {
                graphics.setTooltipForNextFrame(this.font,
                        List.of(Component.translatable("gui.vstorage.strip.resize")), Optional.empty(), mouseX, mouseY);
            }
        }
    }
}
