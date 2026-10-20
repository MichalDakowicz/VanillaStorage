package vstorage.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import vstorage.automation.NodeRole;
import vstorage.menu.NodeMenu;
import vstorage.network.payload.NodeSettingsPayload;
import vstorage.settings.ItemFilter;
import vstorage.settings.NodeSettings;

/**
 * One automation node's screen (OVERVIEW §4.7).
 *
 * <p>Five controls and a list, which is the whole of §4.7 plus one: what to move, when to move it, whether to
 * spread the work, which side of the container to reach through, and — for a Stock Node — how much to keep. It
 * deliberately reuses the Hub screen's filter vocabulary rather than inventing a second one: click an item in
 * your own inventory to list it, or type {@code #tag} or {@code @mod}. A player who has configured a chest wall
 * already knows how to configure a node.
 *
 * <p><b>The empty-filter warning is the one piece of text that is not decoration.</b> An Import Node with no
 * filter takes everything and an Export Node with no filter does nothing, and those are opposite answers to the
 * same blank list, so the screen says which one is in front of you instead of leaving it to be discovered.
 *
 * <p><b>Rebuilt in round 4</b>, which asked for this screen by name — "the importer exporter stock and backpack
 * dock should have a better ux and ui especially". What was wrong with it was structural rather than cosmetic:
 *
 * <ul>
 *   <li>At a chest's width every control had to stack in one column, so five controls filled the panel and left
 *       the list twelve pixels a row with no room for an item icon. A filter entry was a bare line of text, and
 *       "Iron Ingot" and "#logs" looked like the same kind of thing.</li>
 *   <li>The mode and component-sensitivity toggles were <em>text</em> that happened to be clickable. Nothing on
 *       screen said so. They are buttons now.</li>
 *   <li>The list scrolled with the wheel and drew no scrollbar — the same fault the Salvage Bench had, found in
 *       the same round, and the reason {@link VSPanel#scrollbar} exists.</li>
 * </ul>
 *
 * <p>The controls sit in two columns under two headers, which is what makes the screen readable at a glance:
 * the left column is <i>when this runs</i> and the right is <i>where it reaches</i>. That split is also why the
 * Stock Node's amount can share a row with the face setting rather than needing a row of its own.
 */
public class NodeScreen extends AbstractContainerScreen<NodeMenu> implements ItemDropTarget {
    private static final int CONTENT_X = 8;
    private static final int CONTENT_WIDTH = NodeMenu.IMAGE_WIDTH - 16;

    /** The two control columns. Each is a hair under half the content, with a gap between them. */
    private static final int COLUMN_WIDTH = 98;

    private static final int RIGHT_X = CONTENT_X + CONTENT_WIDTH - COLUMN_WIDTH;

    private static final int HEADER_Y = 18;

    private static final int ROW_ONE_Y = 28;

    private static final int ROW_TWO_Y = 48;

    /** The filter section's header, and the mode button that shares its row. */
    private static final int FILTER_HEADER_Y = 72;

    private static final int ENTRY_Y = 92;

    /** The picker button's width, and what the entry box gives up for it. The Hub's is the same size. */
    private static final int PICKER_BUTTON_WIDTH = 14;


    /** How far below the box the dropdown's top edge sits: clear of the box's own baseline. */
    private static final int PICKER_DROP_GAP = 13;

    private static final int LIST_Y = 108;

    private static final int LIST_HEIGHT = 80;

    /** One row: a 16-pixel item cell and the name beside it. */
    private static final int ROW_HEIGHT = 16;

    private static final int VISIBLE_ROWS = LIST_HEIGHT / ROW_HEIGHT;

    /** The gutter a list leaves on its right for the scrollbar, whether or not one is showing. */
    private static final int GUTTER = VSPanel.SCROLLBAR_WIDTH + 3;

    /**
     * A Stock Node's per-row Keep stepper, in columns measured from the list's right edge (§4.7).
     *
     * <p>The amount used to be one number for the whole node, in the header. "Keep 64 torches and 16 diamonds
     * here" is one Stock Node in every player's head and was two in the mod; the header's number is now the
     * default every row starts at, and a row that wants something else says so on the row.
     */
    private static final int KEEP_MINUS_X = CONTENT_WIDTH - GUTTER - 46;

    private static final int KEEP_VALUE_X = CONTENT_WIDTH - GUTTER - 38;

    private static final int KEEP_PLUS_X = CONTENT_WIDTH - GUTTER - 12;

    private static final int KEEP_BUTTON_WIDTH = 10;

    /** How long a refused {@code #tag} entry keeps saying so. Long enough to read, short enough to forget. */
    private static final int REFUSAL_TICKS = 60;

    /**
     * Ticks left on the "a stock list needs real items" line.
     *
     * <p>A timed line rather than a dialog: the refusal is about one keystroke, and a modal for it would be
     * heavier than the mistake. Counted down in {@link #containerTick} rather than compared against a wall
     * clock, because the screen is already being ticked and a tick count is the unit everything else here uses.
     * Client-only state, because nothing was sent.
     */
    private int patternRefusedTicks;

    private @Nullable Button redstoneButton;
    private @Nullable Button roundRobinButton;
    private @Nullable Button faceButton;
    private @Nullable Button modeButton;
    private @Nullable Button componentsButton;
    private @Nullable Button stockDownButton;
    private @Nullable Button stockUpButton;
    private @Nullable EditBox entry;

    /**
     * §4.7, R4.6 — "what does this network hold", under the entry box.
     *
     * <p>The only structural change a node's screen needed. Everything else it asks for is already a button; the
     * one thing it could not answer was "what is the item id of the thing I want to filter for", which is a
     * question about the network rather than about the node.
     */
    private @Nullable NetworkItemPicker picker;

    private @Nullable Button pickerButton;

    private int scrollRow;

    /** The row the mouse is on, decided while drawing so the tooltip pass cannot disagree with the highlight. */
    private int hoveredRow = -1;

    public NodeScreen(NodeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, NodeMenu.IMAGE_WIDTH, NodeMenu.IMAGE_HEIGHT);
        this.inventoryLabelY = NodeMenu.INVENTORY_TOP - 11;
        this.inventoryLabelX = (NodeMenu.IMAGE_WIDTH - 162) / 2;
    }

    private boolean isStock() {
        return this.menu.role() == NodeRole.STOCK;
    }

    @Override
    protected void init() {
        super.init();
        boolean stock = this.isStock();

        // §11 — "every screen has a '?' that opens the relevant page". This screen had none until round 4's
        // audit of that promise; the automation chapter is the one that explains what these three roles do.
        this.addRenderableWidget(VSPanel.helpButton(
                this, this.leftPos + this.imageWidth - 18, this.topPos + 5, "automation"));

        this.redstoneButton = this.addRenderableWidget(Button.builder(
                        this.redstoneLabel(), button -> this.cycleRedstone())
                .bounds(this.leftPos + CONTENT_X, this.topPos + ROW_ONE_Y, COLUMN_WIDTH, 18)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.node.redstone.tooltip")))
                .build());

        this.roundRobinButton = this.addRenderableWidget(Button.builder(
                        this.roundRobinLabel(), button -> this.toggleRoundRobin())
                .bounds(this.leftPos + CONTENT_X, this.topPos + ROW_TWO_Y, COLUMN_WIDTH, 18)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.node.round_robin.tooltip")))
                .build());

        // §4.7, round 4's row 111. The tooltip carries the whole reason this control exists, because "top"
        // means nothing until you know a furnace's slots are its faces.
        this.faceButton = this.addRenderableWidget(Button.builder(
                        this.faceLabel(), button -> this.cycleFace())
                .bounds(this.leftPos + RIGHT_X, this.topPos + ROW_ONE_Y, COLUMN_WIDTH, 18)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.node.face.tooltip")))
                .build());

        // The second right-hand row is the one place the three roles differ, so it holds either the Stock
        // Node's amount or the component-sensitivity toggle. Both are built and one is hidden: a widget that
        // exists only sometimes is a widget whose bounds drift.
        this.stockDownButton = this.addRenderableWidget(Button.builder(
                        Component.literal("−"), button -> this.stepStock(-1))
                .bounds(this.leftPos + RIGHT_X, this.topPos + ROW_TWO_Y, 18, 18)
                .build());
        this.stockUpButton = this.addRenderableWidget(Button.builder(
                        Component.literal("+"), button -> this.stepStock(1))
                .bounds(this.leftPos + RIGHT_X + COLUMN_WIDTH - 18, this.topPos + ROW_TWO_Y, 18, 18)
                .build());
        this.stockDownButton.visible = stock;
        this.stockUpButton.visible = stock;

        this.componentsButton = this.addRenderableWidget(Button.builder(
                        this.componentsLabel(), button -> this.toggleComponents())
                .bounds(this.leftPos + RIGHT_X, this.topPos + ROW_TWO_Y, COLUMN_WIDTH, 18)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.node.components.tooltip")))
                .build());
        this.componentsButton.visible = !stock;

        // Whitelist or blacklist, on the filter header's row. A stock list has no such thing — it is a list of
        // things to keep, and "keep everything except iron" is not a sentence the Stock Node can act on — so on
        // a Stock Node the row carries only the header.
        this.modeButton = this.addRenderableWidget(Button.builder(this.modeLabel(), button -> this.toggleMode())
                .bounds(this.leftPos + RIGHT_X, this.topPos + FILTER_HEADER_Y - 3, COLUMN_WIDTH, 16)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.node.mode.tooltip")))
                .build());
        this.modeButton.visible = !stock;

        this.entry = new EditBox(
                this.font,
                this.leftPos + CONTENT_X + 6,
                this.topPos + ENTRY_Y,
                CONTENT_WIDTH - 12 - PICKER_BUTTON_WIDTH - 2,
                12,
                Component.translatable("gui.vstorage.hub.filter.add"));
        this.entry.setBordered(false);
        this.entry.setMaxLength(64);
        this.entry.setHint(Component.translatable(
                stock ? "gui.vstorage.node.stock_add" : "gui.vstorage.hub.filter.add"));
        this.entry.setResponder(text -> {
            if (this.picker != null) {
                this.picker.setQuery(text);
            }
        });
        this.addRenderableWidget(this.entry);

        // R4.6 — the item picker. Bounded by the inventory's label, which is the first thing under the list
        // well that a dropdown must not cover; on this panel that is four rows, and four honest rows beat six
        // whose last two cannot be clicked.
        this.picker = new NetworkItemPicker(
                this.menu,
                this.font,
                this::toggleItem,
                (NodeMenu.INVENTORY_TOP - 12) - (ENTRY_Y + PICKER_DROP_GAP));
        this.pickerButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.picker.open"),
                        button -> {
                            this.picker.setQuery(this.entry == null ? "" : this.entry.getValue());
                            this.picker.toggle();
                        })
                .bounds(
                        this.leftPos + CONTENT_X + CONTENT_WIDTH - 6 - PICKER_BUTTON_WIDTH,
                        this.topPos + ENTRY_Y - 1,
                        PICKER_BUTTON_WIDTH,
                        14)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.picker.tooltip")))
                .build());
    }

    /** Where the picker's dropdown hangs, in screen coordinates. See {@link NetworkItemPicker#draw}. */
    private int pickerTop() {
        return this.topPos + ENTRY_Y + PICKER_DROP_GAP;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        // The labels are the state: the server echoes every edit back, and a button still reading the old value
        // after a clamp would be the screen disagreeing with the block.
        if (this.redstoneButton != null) {
            this.redstoneButton.setMessage(this.redstoneLabel());
            this.roundRobinButton.setMessage(this.roundRobinLabel());
            this.faceButton.setMessage(this.faceLabel());
            this.modeButton.setMessage(this.modeLabel());
            this.componentsButton.setMessage(this.componentsLabel());
        }
        if (this.patternRefusedTicks > 0) {
            this.patternRefusedTicks--;
        }
    }

    // --------------------------------------------------------------- drawing

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        super.extractBackground(graphics, mouseX, mouseY, partial);
        VSPanel.panel(graphics, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
        VSPanel.inset(graphics, this.leftPos + CONTENT_X, this.topPos + LIST_Y, CONTENT_WIDTH, LIST_HEIGHT);
        for (Slot slot : this.menu.slots) {
            VSPanel.slot(graphics, this.leftPos + slot.x, this.topPos + slot.y);
        }
    }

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

        // §4.7 — how fast this node runs, in the title row. "Why is this slow" was a question only the
        // server's config file could answer: a node moves a batch every interval by design, and neither number
        // was anywhere a player could see. A chip, because it is a fact about the block rather than a setting
        // on it — nothing here changes it.
        Component rate = Component.translatable(
                "gui.vstorage.node.rate",
                this.menu.rateBatch(),
                String.format(java.util.Locale.ROOT, "%.1f", this.menu.rateInterval() / 20.0F));
        graphics.text(
                this.font,
                rate,
                CONTENT_X + CONTENT_WIDTH - 16 - this.font.width(rate),
                this.titleLabelY,
                VSPanel.TEXT_DIM,
                false);

        NodeSettings settings = this.menu.settings();
        ItemFilter filter = settings.filter();
        boolean stock = this.isStock();

        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.node.section.when"),
                CONTENT_X,
                HEADER_Y,
                COLUMN_WIDTH);
        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.node.section.where"),
                RIGHT_X,
                HEADER_Y,
                COLUMN_WIDTH);
        VSPanel.header(
                graphics,
                this.font,
                Component.translatable(
                        stock ? "gui.vstorage.node.section.stock" : "gui.vstorage.node.section.filter"),
                CONTENT_X,
                FILTER_HEADER_Y,
                stock ? CONTENT_WIDTH : COLUMN_WIDTH - 6);

        if (stock) {
            // Between the two stepper buttons, which is the only place a stepper's value belongs: reading it off
            // the end of the row means checking which of the two buttons you are about to press.
            Component amount = Component.translatable("gui.vstorage.node.stock_amount", settings.stockAmount());
            graphics.text(
                    this.font,
                    amount,
                    RIGHT_X + (COLUMN_WIDTH - this.font.width(amount)) / 2,
                    ROW_TWO_Y + 6,
                    VSPanel.LABEL,
                    false);
            if (this.patternRefusedTicks > 0) {
                // §4.7 — a stock list names items, so a #tag or @mod entry was refused rather than accepted
                // and quietly ignored. On the entry row, where the typing that earned it happened.
                graphics.text(
                        this.font,
                        Component.translatable("gui.vstorage.node.stock_needs_items"),
                        CONTENT_X + 6,
                        ENTRY_Y + 1,
                        VSPanel.WARN,
                        false);
            }
        }

        this.hoveredRow = -1;
        int localX = mouseX - this.leftPos;
        int localY = mouseY - this.topPos;

        graphics.enableScissor(
                CONTENT_X + 1, LIST_Y + 1, CONTENT_X + CONTENT_WIDTH - 1, LIST_Y + LIST_HEIGHT - 1);

        List<Entry> rows = entries(filter);
        if (rows.isEmpty()) {
            // The two blank-filter meanings are opposites, so the screen names the one that applies here.
            graphics.text(
                    this.font,
                    Component.translatable(switch (this.menu.role()) {
                        case IMPORT -> "gui.vstorage.node.empty_takes_all";
                        case STOCK -> "gui.vstorage.node.empty_stocks_nothing";
                        case EXPORT -> "gui.vstorage.node.empty_does_nothing";
                    }),
                    CONTENT_X + 6,
                    LIST_Y + 6,
                    this.menu.role() == NodeRole.IMPORT ? VSPanel.LABEL : VSPanel.WARN,
                    false);
            graphics.disableScissor();
            return;
        }

        this.scrollRow = VSPanel.clampScroll(this.scrollRow, rows.size(), VISIBLE_ROWS);
        int shown = Math.min(VISIBLE_ROWS, rows.size() - this.scrollRow);
        for (int i = 0; i < shown; i++) {
            int index = this.scrollRow + i;
            Entry row = rows.get(index);
            int y = LIST_Y + 1 + i * ROW_HEIGHT;
            boolean hovered = this.rowAt(localX, localY) == index;
            if (hovered) {
                this.hoveredRow = index;
            }
            VSPanel.row(
                    graphics,
                    CONTENT_X + 1,
                    y,
                    CONTENT_WIDTH - 2,
                    ROW_HEIGHT,
                    (index & 1) == 1,
                    hovered,
                    false);

            if (row.resource != null) {
                graphics.item(row.resource.toStack(1), CONTENT_X + 3, y);
            } else {
                // A tag or a mod has no icon to draw, so the sigil that identifies it stands in for one. Without
                // this a pattern row and an item row were the same shape, which is most of why the old list read
                // as undifferentiated text.
                graphics.text(
                        this.font, Component.literal(row.sigil), CONTENT_X + 8, y + 4, VSPanel.TEXT_DIM, false);
            }
            if (this.isStock()) {
                // Only on a Stock Node: the other two roles have nothing to keep, and a stepper that edited a
                // number they never read would be a control that does nothing.
                graphics.text(
                        this.font,
                        Component.literal("\u2212"),
                        CONTENT_X + KEEP_MINUS_X,
                        y + 4,
                        VSPanel.TEXT,
                        false);
                Component keep = Component.literal(
                        VSPanel.shortCount(this.menu.settings().stockFor(index)));
                graphics.text(
                        this.font,
                        keep,
                        CONTENT_X + KEEP_VALUE_X + (24 - this.font.width(keep)) / 2,
                        y + 4,
                        // Dim while the row is on the node's own default, bright once it has an amount of its
                        // own: the difference between "this row is following the header" and "this row was set".
                        index < this.menu.settings().stockOverrides().size()
                                        && this.menu.settings().stockOverrides().get(index)
                                                != vstorage.settings.NodeSettings.USE_DEFAULT_STOCK
                                ? VSPanel.TEXT
                                : VSPanel.TEXT_DIM,
                        false);
                graphics.text(
                        this.font,
                        Component.literal("+"),
                        CONTENT_X + KEEP_PLUS_X,
                        y + 4,
                        VSPanel.TEXT,
                        false);
            }

            graphics.text(
                    this.font,
                    VSPanel.clip(
                            this.font,
                            row.label,
                            (this.isStock() ? KEEP_MINUS_X - 4 : CONTENT_WIDTH - GUTTER) - 24),
                    CONTENT_X + 22,
                    y + 4,
                    VSPanel.LABEL,
                    false);
        }
        graphics.disableScissor();

        VSPanel.scrollbar(
                graphics,
                CONTENT_X + CONTENT_WIDTH - VSPanel.SCROLLBAR_WIDTH - 1,
                LIST_Y + 1,
                LIST_HEIGHT - 2,
                rows.size(),
                VISIBLE_ROWS,
                this.scrollRow);
    }

    /**
     * The tooltips, in screen space above everything.
     *
     * <p>Set from here rather than from the label pass because {@code setTooltipForNextFrame} positions its box
     * from raw mouse coordinates, and the label pass runs inside vanilla's panel translation — a tooltip
     * requested there lands one panel offset from the cursor. Which row is hovered was decided during drawing
     * and stashed, so this pass does no hit-testing of its own.
     */
    @Override
    public void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractTooltip(graphics, mouseX, mouseY);
        // This pass runs outside the panel's translation and above the slots, which is where a dropdown that
        // overhangs the list well has to be drawn from.
        if (this.picker != null && this.picker.isOpen()) {
            this.picker.draw(
                    graphics,
                    mouseX,
                    mouseY,
                    this.leftPos + CONTENT_X + 4,
                    this.pickerTop(),
                    CONTENT_WIDTH - 8);
        }
        if (this.hoveredSlot != null || this.hoveredRow < 0) {
            return;
        }
        List<Entry> rows = entries(this.menu.settings().filter());
        if (this.hoveredRow >= rows.size()) {
            return;
        }

        Entry row = rows.get(this.hoveredRow);
        List<Component> lines = new ArrayList<>(3);
        if (row.resource != null && this.minecraft != null) {
            lines.addAll(getTooltipFromItem(this.minecraft, row.resource.toStack(1)));
        } else {
            lines.add(row.label);
        }
        lines.add(Component.translatable(row.kindKey).withStyle(net.minecraft.ChatFormatting.GRAY));
        lines.add(Component.translatable("gui.vstorage.node.entry.remove")
                .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
    }

    /**
     * One row of the filter, flattened: items, then tags, then mods — the order they are matched in.
     *
     * <p>A record rather than a bare {@link Component} because the row now has to draw an icon for an item and a
     * sigil for a pattern, and answer a tooltip about which of the three it is. The old list carried only the
     * text, which is why every entry looked alike.
     */
    private record Entry(@Nullable ItemResource resource, String sigil, Component label, String kindKey) {}

    private static List<Entry> entries(ItemFilter filter) {
        List<Entry> rows =
                new ArrayList<>(filter.items().size() + filter.tags().size() + filter.mods().size());
        for (ItemResource item : filter.items()) {
            rows.add(new Entry(item, "", item.getHoverName(), "gui.vstorage.node.entry.item"));
        }
        for (Identifier tag : filter.tags()) {
            rows.add(new Entry(
                    null, "#", Component.literal(tag.toString()), "gui.vstorage.node.entry.tag"));
        }
        for (String mod : filter.mods()) {
            rows.add(new Entry(null, "@", Component.literal(mod), "gui.vstorage.node.entry.mod"));
        }
        return rows;
    }

    // ----------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // The dropdown owns every click inside it, so a click aimed at a row cannot fall through and delete an
        // entry of the list it is drawn over.
        if (this.picker != null
                && this.picker.click(
                        event.x(),
                        event.y(),
                        this.leftPos + CONTENT_X + 4,
                        this.pickerTop(),
                        CONTENT_WIDTH - 8)) {
            return true;
        }
        if (this.entry != null && this.entry.isFocused() && !this.entry.isMouseOver(event.x(), event.y())) {
            this.entry.setFocused(false);
        }

        int row = this.rowAt((int) event.x() - this.leftPos, (int) event.y() - this.topPos);
        if (row >= 0) {
            // The steppers first: a click on one of them is not a click on the row, and clicking a row removes
            // it. Getting that order wrong would make nudging an amount delete the entry.
            if (this.clickKeepStepper(row, (int) event.x() - this.leftPos)) {
                return true;
            }
            ItemFilter edited = removeEntry(this.menu.settings().filter(), row);
            if (edited != null) {
                this.send(this.menu.settings().withFilter(edited));
            }
            return true;
        }

        // Clicking one of your own items lists it, exactly as in the Hub's Filter tab.
        Slot slot = this.getHoveredSlot();
        if (slot != null && slot.hasItem()) {
            this.toggleItem(ItemResource.of(slot.getItem()));
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0.0 || !this.overList((int) mouseX - this.leftPos, (int) mouseY - this.topPos)) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        this.scrollRow = VSPanel.clampScroll(
                this.scrollRow - (int) Math.signum(scrollY),
                entries(this.menu.settings().filter()).size(),
                VISIBLE_ROWS);
        return true;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        // Before the box: while the dropdown is up, Escape puts it away rather than closing the screen.
        if (this.picker != null && this.picker.keyPressed(event.key())) {
            return true;
        }
        if (this.entry != null
                && this.entry.isFocused()
                && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
            this.addEntry(this.entry.getValue());
            return true;
        }
        // While the box has focus, typing goes to the box — otherwise "e" closes the screen mid-word.
        if (this.entry != null && this.entry.isFocused() && event.key() != GLFW.GLFW_KEY_ESCAPE) {
            this.entry.keyPressed(event);
            // Text arrives later through charTyped; keep unhandled letter keys out of container shortcuts.
            return true;
        }
        return super.keyPressed(event);
    }

    private boolean overList(int localX, int localY) {
        return localX >= CONTENT_X
                && localX < CONTENT_X + CONTENT_WIDTH
                && localY >= LIST_Y
                && localY < LIST_Y + LIST_HEIGHT;
    }

    /** The filter entry a panel-relative point falls on, or −1. */
    private int rowAt(int localX, int localY) {
        if (!this.overList(localX, localY)) {
            return -1;
        }
        int offset = (localY - LIST_Y - 1) / ROW_HEIGHT;
        if (offset < 0 || offset >= VISIBLE_ROWS) {
            return -1;
        }
        int index = this.scrollRow + offset;
        return index < entries(this.menu.settings().filter()).size() ? index : -1;
    }

    /**
     * §9.3 — the filter list takes an item dragged out of a recipe viewer.
     *
     * <p>The whole list well is one zone rather than a zone per row, because the list is a set: where in it you
     * drop something does not mean anything, and a row-sized target would make a drag into an eight-pixel
     * exercise. Adding goes through {@link #toggleItem}, so a drag of something already listed removes it — the
     * same gesture clicking your own inventory has, which is what stops a drag being a second set of rules.
     */
    @Override
    public List<Zone> itemDropZones() {
        return List.of(new Zone(
                new net.minecraft.client.renderer.Rect2i(
                        this.leftPos + CONTENT_X, this.topPos + LIST_Y, CONTENT_WIDTH, LIST_HEIGHT),
                this::toggleItem));
    }

    // ----------------------------------------------------------------- edits

    private void cycleRedstone() {
        this.send(this.menu.settings().withRedstone(this.menu.settings().redstone().next()));
    }

    private void toggleRoundRobin() {
        this.send(this.menu.settings().withRoundRobin(!this.menu.settings().roundRobin()));
    }

    /** §4.7, round 4's row 111 — which side of the container this node reaches through. */
    private void cycleFace() {
        this.send(this.menu.settings().withTargetFace(this.menu.settings().targetFace().next()));
    }

    private void toggleMode() {
        ItemFilter filter = this.menu.settings().filter();
        this.send(this.menu.settings().withFilter(filter.withMode(
                filter.mode() == ItemFilter.Mode.WHITELIST
                        ? ItemFilter.Mode.BLACKLIST
                        : ItemFilter.Mode.WHITELIST)));
    }

    private void toggleComponents() {
        ItemFilter filter = this.menu.settings().filter();
        this.send(this.menu.settings().withFilter(filter.withComponentSensitive(!filter.componentSensitive())));
    }

    /**
     * A click on one row's Keep stepper, or the news that it was not one (§4.7).
     *
     * <p>Steps from what the row currently holds — which is the node's default until the row has an amount of
     * its own — so the first press moves from 64 to 80 rather than from nothing to 16.
     */
    private boolean clickKeepStepper(int row, int localX) {
        if (!this.isStock()) {
            return false;
        }
        int step = this.minecraft != null && this.minecraft.hasShiftDown() ? 1 : 16;
        int direction;
        if (localX >= CONTENT_X + KEEP_MINUS_X && localX < CONTENT_X + KEEP_MINUS_X + KEEP_BUTTON_WIDTH) {
            direction = -1;
        } else if (localX >= CONTENT_X + KEEP_PLUS_X && localX < CONTENT_X + KEEP_PLUS_X + KEEP_BUTTON_WIDTH) {
            direction = 1;
        } else {
            return false;
        }
        this.send(this.menu
                .settings()
                .withStockFor(row, this.menu.settings().stockFor(row) + direction * step));
        return true;
    }

    /** Sixteen a click, or one with shift — the same step-and-fine-step pairing the priority ladder uses. */
    private void stepStock(int direction) {
        int step = this.minecraft != null && this.minecraft.hasShiftDown() ? 1 : 16;
        this.send(this.menu.settings().withStockAmount(this.menu.settings().stockAmount() + direction * step));
    }

    private void toggleItem(ItemResource resource) {
        ItemFilter filter = this.menu.settings().filter();
        List<ItemResource> items = new ArrayList<>(filter.items());
        // By item rather than by resource: a filter authored from the enchanted pickaxe in your hand should be
        // removable by clicking the plain one, and component sensitivity is its own toggle.
        if (!items.removeIf(entry -> entry.getItem() == resource.getItem())) {
            items.add(resource);
        }
        this.send(this.menu.settings().withFilter(filter.withItems(items)));
    }

    /**
     * Adds whatever the box holds: {@code #tag}, {@code @mod}, or an item id.
     *
     * <p><b>A Stock Node refuses the first two, out loud.</b> §4.7 says it reads only the filter's explicit item
     * entries — "keep 64 of this here" needs a specific item and {@code #logs} does not name one — and
     * {@link NodeRole#acceptsPatternEntries} is that rule. It used to be enforced only by
     * {@code runStock} reading {@code items()} and ignoring the rest, which meant a player could type
     * {@code #logs} into a Stock Node, watch it appear in the list, and get no explanation for why nothing was
     * ever stocked. Refusing at the point of typing is the same information delivered where it is useful.
     */
    private void addEntry(String raw) {
        String text = raw.trim();
        if (text.isEmpty()) {
            return;
        }

        boolean pattern = text.startsWith("#") || text.startsWith("@");
        if (pattern && !this.menu.role().acceptsPatternEntries()) {
            this.patternRefusedTicks = REFUSAL_TICKS;
            return;
        }

        ItemFilter filter = this.menu.settings().filter();
        ItemFilter edited;
        if (text.startsWith("#")) {
            Identifier id = Identifier.tryParse(text.substring(1));
            if (id == null) {
                return;
            }
            List<Identifier> tags = new ArrayList<>(filter.tags());
            tags.add(id);
            edited = filter.withTags(tags);
        } else if (text.startsWith("@")) {
            List<String> mods = new ArrayList<>(filter.mods());
            mods.add(text.substring(1));
            edited = filter.withMods(mods);
        } else {
            // A bare name means minecraft's, which is what a player types: "iron_ingot", not
            // "minecraft:iron_ingot". The Hub's reserve box takes the same shortcut for the same reason.
            Identifier id = Identifier.tryParse(text.contains(":") ? text : "minecraft:" + text);
            Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
            if (item == null || item == Items.AIR) {
                return;
            }
            List<ItemResource> items = new ArrayList<>(filter.items());
            items.add(ItemResource.of(new ItemStack(item)));
            edited = filter.withItems(items);
        }

        this.send(this.menu.settings().withFilter(edited));
        if (this.entry != null) {
            this.entry.setValue("");
        }
    }

    /** Removes the nth entry of the flattened list, in the same order {@link #entries} lays it out. */
    private static @Nullable ItemFilter removeEntry(ItemFilter filter, int index) {
        if (index < filter.items().size()) {
            List<ItemResource> items = new ArrayList<>(filter.items());
            items.remove(index);
            return filter.withItems(items);
        }
        index -= filter.items().size();
        if (index < filter.tags().size()) {
            List<Identifier> tags = new ArrayList<>(filter.tags());
            tags.remove(index);
            return filter.withTags(tags);
        }
        index -= filter.tags().size();
        if (index < filter.mods().size()) {
            List<String> mods = new ArrayList<>(filter.mods());
            mods.remove(index);
            return filter.withMods(mods);
        }
        return null;
    }

    /**
     * Sends an edit, and shows it immediately.
     *
     * <p>Optimistic on purpose: the server echoes back what it stored, so a value it clamps snaps to the real
     * one within a tick, and in the meantime the button the player just pressed has visibly done something.
     */
    private void send(NodeSettings settings) {
        this.menu.applySettings(settings);
        this.scrollRow = 0;
        ClientPacketDistributor.sendToServer(new NodeSettingsPayload(this.menu.containerId, settings));
    }

    private Component redstoneLabel() {
        return Component.translatable(
                "gui.vstorage.node.redstone",
                Component.translatable(
                        "gui.vstorage.node.redstone." + this.menu.settings().redstone().getSerializedName()));
    }

    private Component roundRobinLabel() {
        return Component.translatable(
                this.menu.settings().roundRobin()
                        ? "gui.vstorage.node.round_robin_on"
                        : "gui.vstorage.node.round_robin_off");
    }

    private Component faceLabel() {
        return Component.translatable(
                "gui.vstorage.node.face",
                Component.translatable(this.menu.settings().targetFace().translationKey()));
    }

    private Component modeLabel() {
        return Component.translatable(
                this.menu.settings().filter().mode() == ItemFilter.Mode.WHITELIST
                        ? "gui.vstorage.hub.filter.whitelist"
                        : "gui.vstorage.hub.filter.blacklist");
    }

    private Component componentsLabel() {
        return Component.translatable(
                this.menu.settings().filter().componentSensitive()
                        ? "gui.vstorage.hub.filter.components_on"
                        : "gui.vstorage.hub.filter.components_off");
    }
}
