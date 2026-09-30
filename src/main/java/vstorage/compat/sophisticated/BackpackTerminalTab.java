package vstorage.compat.sophisticated;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase;
import net.p3pp3rf1y.sophisticatedcore.client.gui.UpgradeSettingsTab;
import net.p3pp3rf1y.sophisticatedcore.client.gui.controls.ButtonBase;
import net.p3pp3rf1y.sophisticatedcore.client.gui.controls.TextBox;
import net.p3pp3rf1y.sophisticatedcore.client.gui.controls.WidgetBase;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.Dimension;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.GuiHelper;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.Position;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeContainer;
import org.lwjgl.glfw.GLFW;
import vstorage.client.BackpackStripView;
import vstorage.client.screen.TerminalCell;
import vstorage.client.screen.TerminalView;
import vstorage.client.screen.VSPanel;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.StripActionPayload;
import vstorage.registry.VSBlocks;

/**
 * The terminal strip beside a backpack (OVERVIEW §9.1).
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
 * <p>The compact crafting window lives left of the upgrade rail, while its toggle stays in Core's native
 * right-hand row. Only the nine crafting inputs and result are real slots; Core owns recipe execution,
 * remainders and normal slot gestures. The root input listener handles widgets without swallowing slot clicks.
 */
public class BackpackTerminalTab extends UpgradeSettingsTab<CraftingUpgradeContainer> {

    private static final int CELL = 18;
    private static final int CONTENT_X = 6;
    /** Sophisticated's own tabs start their controls here, under the title. Matching it keeps tabs consistent. */
    private static final int CONTENT_Y = 24;

    private static final int SEARCH_HEIGHT = 14;
    private static final int BUTTON = 16;
    private static final int GAP = 3;
    private static final int SCROLL_GUTTER = VSPanel.SCROLLBAR_WIDTH + 3;

    /** Enough room for a real 3x3 grid, output and crafting controls, regardless of network column preference. */
    private static final int MIN_CONTENT_WIDTH = 6 * CELL;
    private static final int CRAFTING_HEIGHT = 68;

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
    private final ItemColumn column;
    private final ScrollBar scrollbar;
    private final List<ButtonBase> footer = new ArrayList<>(4);
    private final List<ButtonBase> craftingControls = new ArrayList<>(4);
    private final Position nativePosition;
    private final int leftRowOffset;

    private int columns = 1;
    private int contentWidth = MIN_CONTENT_WIDTH;
    private int rows = 6;
    private int scrollRow;
    private int ticks;

    private String query = "";
    private TerminalView.Sort sort = TerminalView.Sort.COUNT;
    private boolean reverse;
    private int craftingTop;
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
        int preceding = 0;
        for (var installed : screen.getMenu().getUpgradeContainers().values()) {
            if (installed == container) {
                break;
            }
            if (installed instanceof BackpackTerminalContainer) {
                preceding++;
            }
        }
        this.leftRowOffset = preceding * (DEFAULT_HEIGHT + 1);

        this.search = this.addHideableChild(
                new SearchBox(new Position(this.x + CONTENT_X, this.y + CONTENT_Y)));
        this.search.setMaxLength(64);
        this.search.setUnfocusedEmptyHint(Component.translatable("gui.vstorage.search.hint").getString());
        this.search.setResponder(text -> {
            this.query = text;
            this.scrollRow = 0;
            this.rebuild();
        });

        this.column = this.addHideableChild(new ItemColumn(this));
        this.scrollbar = this.addHideableChild(new ScrollBar(this));

        this.footer.add(this.addHideableChild(new IconButton(
                this,
                new ItemStack(Items.HOPPER),
                List.of(
                        Component.translatable("gui.vstorage.strip.deposit"),
                        Component.translatable("gui.vstorage.strip.deposit.shift")
                                .withStyle(ChatFormatting.DARK_GRAY)),
                shift -> this.send(
                        shift
                                ? StripActionPayload.Action.DEPOSIT_PLAYER
                                : StripActionPayload.Action.DEPOSIT_BACKPACK,
                        ItemResource.EMPTY,
                        0,
                        false))));

        this.footer.add(this.addHideableChild(new IconButton(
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

        this.footer.add(this.addHideableChild(new WidthButton(this)));
        this.footer.add(this.addHideableChild(new IconButton(this, new ItemStack(Items.COMPARATOR),
                List.of(Component.translatable("gui.vstorage.strip.sort")), shift -> {
                    if (shift) {
                        this.reverse = !this.reverse;
                    } else {
                        this.sort = this.sort.next();
                    }
                    this.rebuild();
                })));
        this.craftingControls.add(this.addHideableChild(new IconButton(this, new ItemStack(Items.HOPPER),
                List.of(Component.translatable("gui.vstorage.strip.refill")),
                shift -> this.send(StripActionPayload.Action.REFILL_GRID, ItemResource.EMPTY, 0, false))));
        this.craftingControls.add(this.addHideableChild(new IconButton(this, new ItemStack(Items.BARRIER),
                List.of(Component.translatable("gui.vstorage.strip.clear")),
                shift -> this.send(StripActionPayload.Action.CLEAR_GRID, ItemResource.EMPTY, 0, false))));
        this.craftingControls.add(this.addHideableChild(new IconButton(this, new ItemStack(Items.CRAFTING_TABLE),
                List.of(Component.translatable("gui.vstorage.strip.recipe")),
                shift -> this.getContainer().selectNextCraftingResult())));
        this.craftingControls.add(this.addHideableChild(new IconButton(this, new ItemStack(Items.REDSTONE_TORCH),
                List.of(Component.translatable("gui.vstorage.strip.auto_refill")),
                shift -> this.getContainer().setRefillCraftingGrid(!this.getContainer().shouldRefillCraftingGrid()))));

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
        this.columns = this.resolveColumns();
        int available = Math.max(CELL, this.panelRight() - 2 - CONTENT_X * 2 - SCROLL_GUTTER);
        this.contentWidth = Math.min(Math.max(this.columns * CELL, MIN_CONTENT_WIDTH), available);
        int footerColumns = Math.clamp((this.contentWidth + GAP) / (BUTTON + GAP), 1, this.footer.size());
        int footerRows = (this.footer.size() + footerColumns - 1) / footerColumns;
        int footerHeight = footerRows * (BUTTON + GAP) - GAP;
        int top = this.panelTop();
        int availableHeight = Math.min(this.screen.getImageHeight() - 8 - this.leftRowOffset,
                this.screen.height - top - 2);
        this.rows = Math.clamp((availableHeight - CONTENT_Y - SEARCH_HEIGHT - GAP * 3
                - CRAFTING_HEIGHT - footerHeight - 6) / CELL,
                1, 12);
        this.openTabDimension = new Dimension(this.contentWidth + CONTENT_X * 2 + SCROLL_GUTTER,
                CONTENT_Y + SEARCH_HEIGHT + GAP + this.rows * CELL + GAP + CRAFTING_HEIGHT
                        + GAP + footerHeight + 6);
        if (this.isOpen) {
            this.setWidth(this.openTabDimension.width());
            this.setHeight(this.openTabDimension.height());
        }
        this.anchor();
        int gridTop = this.y + CONTENT_Y + SEARCH_HEIGHT + GAP;

        this.search.setPosition(new Position(this.x + CONTENT_X, this.y + CONTENT_Y));
        this.search.resize(this.contentWidth + SCROLL_GUTTER);
        this.column.place(this.x + CONTENT_X, gridTop, this.contentWidth, this.rows * CELL);
        this.scrollbar.place(this.x + CONTENT_X + this.contentWidth + GAP, gridTop, this.rows * CELL);

        this.craftingTop = gridTop + this.rows * CELL + GAP + 12;
        for (int i = 0; i < this.craftingControls.size(); i++) {
            this.craftingControls.get(i).setPosition(new Position(this.x + CONTENT_X + 69 + i % 2 * 19,
                    this.craftingTop + (i < 2 ? 38 : 0)));
        }
        int buttonY = gridTop + this.rows * CELL + GAP + CRAFTING_HEIGHT + GAP;
        int buttonX = this.x + CONTENT_X;
        int index = 0;
        for (WidgetBase child : this.footer) {
            child.setPosition(new Position(buttonX + index % footerColumns * (BUTTON + GAP),
                    buttonY + index / footerColumns * (BUTTON + GAP)));
            index++;
        }
        if (this.isOpen) {
            this.moveSlotsToTab();
        }
    }

    /** Reserve the whole upgrade rail, including switches, instead of covering the slots used to install us. */
    private int panelRight() {
        return Math.min(this.screen.getLeftPos() - 26,
                this.screen.getUpgradeSlotsRectangle().map(rect -> rect.getX() - 6).orElse(Integer.MAX_VALUE));
    }

    private void anchor() {
        super.setPosition(this.isOpen
                ? new Position(this.panelRight() - this.getWidth(), this.panelTop()) : this.nativePosition);
        // The window moves left, but its toggle remains in Core's native right-hand upgrade row.
        this.children.getFirst().setPosition(new Position(this.nativePosition.x() + 1, this.nativePosition.y() + 4));
    }

    private int panelTop() {
        return Math.max(2, this.screen.getTopPos() + 4 + this.leftRowOffset);
    }

    private boolean fitsLeft() {
        return this.panelRight() >= 2 + MIN_CONTENT_WIDTH + CONTENT_X * 2 + SCROLL_GUTTER
                && this.screen.height - this.panelTop() >= 156;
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

    /** Automatic means compact, even on a wide monitor. Explicit widths still fit the left margin. */
    private int resolveColumns() {
        int override = this.getContainer().columns();
        int available = this.panelRight() - 2 - CONTENT_X * 2 - SCROLL_GUTTER;
        int fitting = Math.clamp(available / CELL, 1, BackpackTerminalUpgradeWrapper.MAX_COLUMNS);
        return Math.min(override > 0 ? override : 6, fitting);
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return this.shouldRender.getAsBoolean() && (super.isMouseOver(mouseX, mouseY)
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
            slot.x = this.x + CONTENT_X + 1 + i % 3 * CELL - this.screen.getLeftPos();
            slot.y = this.craftingTop + 1 + i / 3 * CELL - this.screen.getTopPos();
        }
        var output = this.getContainer().getSlots().get(9);
        output.x = this.x + CONTENT_X + 89 - this.screen.getLeftPos();
        output.y = this.craftingTop + 19 - this.screen.getTopPos();
        this.screen.getCraftingUIAddition().onCraftingSlotsDisplayed(this.getContainer().getSlots());
    }

    // ------------------------------------------------------------------ syncing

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
        if (this.ticks % POLL_TICKS == 0 || !BackpackStripView.synced()) {
            ClientPacketDistributor.sendToServer(StripActionPayload.refresh(BackpackStripView.revision()));
        }
        if (BackpackStripView.revision() != this.builtFrom) {
            this.rebuild();
        }
    }

    private void rebuild() {
        this.builtFrom = BackpackStripView.revision();
        this.visible = TerminalView.build(
                BackpackStripView.entries(),
                this.query,
                this.sort,
                this.reverse,
                this.expanded);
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
        this.layout();
        ClientPacketDistributor.sendToServer(StripActionPayload.refresh(Long.MIN_VALUE));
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
        // A hidden search box must stop receiving keyboard input through the root listener's focus chain.
        this.setFocused(null);
        this.setDragging(false);
        this.search.setFocused(false);
        this.anchor();
        this.screen.getCraftingUIAddition().onCraftingSlotsHidden();
        BackpackStripView.clear();
        this.builtFrom = Long.MIN_VALUE;
        this.visible = List.of();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (this.isOpen && (this.column.isMouseOver(mouseX, mouseY) || this.scrollbar.isMouseOver(mouseX, mouseY))) {
            int maxRow = Math.max(0, (this.visible.size() + this.columns - 1) / this.columns - this.rows);
            this.scrollRow = Math.clamp(this.scrollRow - (int) Math.signum(deltaY), 0, maxRow);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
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

        if (cell.isGroup()) {
            Item item = cell.resource().getItem();
            if (!this.expanded.remove(item)) {
                this.expanded.add(item);
            }
            this.rebuild();
            return;
        }

        ItemResource resource = cell.resource();
        int max = resource.getMaxStackSize();
        int amount = event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? Math.max(1, max / 2) : max;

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
        VSPanel.panel(graphics, this.x, this.y, this.getWidth(), this.getHeight());
        graphics.text(this.font, VSPanel.clip(this.font, Component.translatable("gui.vstorage.strip.title"),
                this.getWidth() - 22), this.x + CONTENT_X, this.y + 8, VSPanel.LABEL, false);
        int status = !BackpackStripView.synced() ? VSPanel.WARN
                : BackpackStripView.connected() && BackpackStripView.status() == NetworkStatus.ACTIVE
                        ? VSPanel.GOOD : VSPanel.DANGER;
        graphics.fill(this.x + this.getWidth() - 10, this.y + 9, this.x + this.getWidth() - 6, this.y + 13, status);
        graphics.horizontalLine(this.x + CONTENT_X, this.x + this.getWidth() - CONTENT_X - 1,
                this.y + CONTENT_Y - 4, VSPanel.RULE);
        VSPanel.header(graphics, this.font, Component.translatable("gui.vstorage.strip.crafting"),
                this.x + CONTENT_X, this.craftingTop - 11, this.contentWidth);
        for (int i = 0; i < 9; i++) {
            VSPanel.slot(graphics, this.x + CONTENT_X + 1 + i % 3 * CELL,
                    this.craftingTop + 1 + i / 3 * CELL);
        }
        VSPanel.slot(graphics, this.x + CONTENT_X + 89, this.craftingTop + 19);
        graphics.text(this.font, Component.literal("→"), this.x + CONTENT_X + 67,
                this.craftingTop + 23, VSPanel.LABEL, false);
    }

    @Override
    protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractWidget(graphics, mouseX, mouseY, partialTick);
        if (this.isOpen && this.getContainer().shouldRefillCraftingGrid()) {
            graphics.fill(this.x + CONTENT_X + 101, this.craftingTop + 12,
                    this.x + CONTENT_X + 104, this.craftingTop + 15, VSPanel.GOOD);
        }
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
        VSPanel.inset(graphics, left - 1, top - 1, this.contentWidth + 2, this.rows * CELL + 2);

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
                VSPanel.slot(graphics, left + (this.contentWidth - this.columns * CELL) / 2 + col * CELL + 1,
                        top + row * CELL + 1);
            }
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
                ItemStack stack = cell.entry().resource().toStack(1);
                graphics.item(stack, x + 1, y + 1);
                graphics.itemDecorations(this.font, stack, x + 1, y + 1, VSPanel.shortCount(cell.total()));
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
        graphics.enableScissor(left, top, left + width, top + this.rows * CELL);
        for (int line = 0; line < lines.size(); line++) {
            graphics.text(this.font, lines.get(line), left + (width - this.font.width(lines.get(line))) / 2,
                    y + line * 9, VSPanel.LABEL, false);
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
        if (mouseX >= this.nativePosition.x() && mouseX < this.nativePosition.x() + DEFAULT_WIDTH
                && mouseY >= this.nativePosition.y() && mouseY < this.nativePosition.y() + DEFAULT_HEIGHT) {
            graphics.setTooltipForNextFrame(this.font, List.of(Component.translatable("gui.vstorage.strip.hide")),
                    Optional.empty(), mouseX, mouseY);
        }
        if (mouseX >= this.x + this.getWidth() - 12 && mouseX < this.x + this.getWidth() - 4
                && mouseY >= this.y + 6 && mouseY < this.y + 16) {
            String statusKey = !BackpackStripView.synced() ? "gui.vstorage.empty.loading"
                    : !BackpackStripView.connected() ? reasonOrEmpty()
                    : BackpackStripView.status() == NetworkStatus.ACTIVE ? "gui.vstorage.strip.connected"
                    : BackpackStripView.status() == NetworkStatus.HUB_CONFLICT
                            ? "gui.vstorage.empty.conflict" : "gui.vstorage.empty.no_hub";
            Component status = Component.translatable(statusKey);
            graphics.setTooltipForNextFrame(this.font, List.of(status), Optional.empty(), mouseX, mouseY);
        }
        int index = this.cellAt(mouseX, mouseY);
        if (index < 0) {
            return;
        }
        TerminalCell cell = this.visible.get(index);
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
        graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
    }

    // ------------------------------------------------------------------ children

    /**
     * A {@link TextBox} that can be resized after construction.
     *
     * <p>{@code TextBox} takes its dimension in the constructor and exposes no setter, and the strip's width is
     * a thing the player changes while it is open. {@code updateDimensions} is protected on the widget base, so
     * a two-line subclass is the whole fix.
     */
    private static final class SearchBox extends TextBox {
        private SearchBox(Position position) {
            super(position, new Dimension(MIN_CONTENT_WIDTH, SEARCH_HEIGHT));
        }

        private void resize(int width) {
            this.updateDimensions(width, SEARCH_HEIGHT);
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
            if (this.isHovered) {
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
            if (!this.isMouseOver(event.x(), event.y()) || event.button() != 0 && event.button() != 1) {
                return false;
            }
            this.tab.clickCell(this.tab.cellAt(event.x(), event.y()), event);
            return true;
        }
    }

    /** Scroll position is visible and draggable; a narrow strip must not hide that its list continues. */
    private static final class ScrollBar extends WidgetBase {
        private final BackpackTerminalTab tab;

        private ScrollBar(BackpackTerminalTab tab) {
            super(new Position(0, 0), new Dimension(VSPanel.SCROLLBAR_WIDTH, CELL));
            this.tab = tab;
        }

        private void place(int x, int y, int height) {
            this.setPosition(new Position(x, y));
            this.updateDimensions(VSPanel.SCROLLBAR_WIDTH, height);
        }

        private int totalRows() {
            return (this.tab.visible.size() + this.tab.columns - 1) / this.tab.columns;
        }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
            VSPanel.scrollbar(graphics, this.x, this.y, this.getHeight(), this.totalRows(),
                    this.tab.rows, this.tab.scrollRow);
        }

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

        private void scrollTo(double mouseY) {
            int total = this.totalRows();
            int max = Math.max(0, total - this.tab.rows);
            int thumb = Math.max(8, this.getHeight() * this.tab.rows / Math.max(1, total));
            int travel = Math.max(1, this.getHeight() - thumb);
            this.tab.scrollRow = Math.clamp((int) Math.round((mouseY - this.y - thumb / 2.0) * max / travel), 0, max);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() != 0 || !this.isMouseOver(event.x(), event.y()) || this.totalRows() <= this.tab.rows) {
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

    /**
     * A 16×16 button whose face is an item.
     *
     * <p>Items rather than a texture sheet, because the mod ships no GUI atlas of its own (§8: every panel in it
     * is drawn from fills and vanilla's slot sprite) and a hopper reads as "put things away" in any resource
     * pack, at any language, with nothing to translate.
     */
    private static final class IconButton extends ButtonBase {
        private final BackpackTerminalTab tab;
        private final ItemStack icon;
        private final List<Component> tooltip;

        private IconButton(
                BackpackTerminalTab tab,
                ItemStack icon,
                List<Component> tooltip,
                java.util.function.Consumer<Boolean> onPress) {
            super(new Position(0, 0), new Dimension(BUTTON, BUTTON), button -> {});
            this.tab = tab;
            this.icon = icon;
            this.tooltip = tooltip;
            this.setOnClick(button -> onPress.accept(Minecraft.getInstance().hasShiftDown()));
        }

        @Override
        protected void extractBg(GuiGraphicsExtractor graphics, Minecraft minecraft, int mouseX, int mouseY) {
            VSPanel.panel(graphics, this.x, this.y, BUTTON, BUTTON);
        }

        @Override
        protected void extractWidget(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            graphics.item(this.icon, this.x, this.y);
            if (this.isHovered) {
                graphics.fill(this.x + 1, this.y + 1, this.x + BUTTON - 1, this.y + BUTTON - 1, VSPanel.HOVER);
            }
        }

        @Override
        public void extractTooltip(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
            if (this.isHovered && this.tab.isOpen) {
                List<Component> lines = new ArrayList<>(this.tooltip);
                if (this.icon.is(Items.COMPARATOR)) {
                    lines.add(Component.translatable(this.tab.sort.translationKey())
                            .append(this.tab.reverse ? " ↓" : " ↑").withStyle(ChatFormatting.GRAY));
                } else if (this.icon.is(Items.REDSTONE_TORCH)) {
                    lines.add(Component.translatable(this.tab.getContainer().shouldRefillCraftingGrid()
                            ? "gui.vstorage.strip.enabled" : "gui.vstorage.strip.disabled")
                            .withStyle(ChatFormatting.GRAY));
                }
                graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
            }
        }
    }

    /**
     * Cycles the strip between §9.1's two layouts and back to automatic.
     *
     * <p>Shows the number it will draw rather than an icon, because the number is the setting. Zero is
     * "automatic", drawn as a dash: a player who has never touched this should see that nobody chose it.
     */
    private static final class WidthButton extends ButtonBase {
        private final BackpackTerminalTab tab;

        private WidthButton(BackpackTerminalTab tab) {
            super(new Position(0, 0), new Dimension(BUTTON, BUTTON), button -> {});
            this.tab = tab;
            this.setOnClick(button -> {
                int next = tab.getContainer().columns() + 1;
                tab.getContainer()
                        .setColumns(next > BackpackTerminalUpgradeWrapper.MAX_COLUMNS ? 0 : next);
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
                        List.of(Component.translatable("gui.vstorage.strip.width")),
                        Optional.empty(),
                        mouseX,
                        mouseY);
            }
        }
    }
}
