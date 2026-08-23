package vstorage.client.screen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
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
 * <p>Four controls and a list, which is the whole of §4.7: what to move, when to move it, whether to spread the
 * work, and — for a Stock Node — how much to keep. It deliberately reuses the Hub screen's filter vocabulary
 * rather than inventing a second one: click an item in your own inventory to list it, or type {@code #tag} or
 * {@code @mod}. A player who has configured a chest wall already knows how to configure a node.
 *
 * <p><b>The empty-filter warning is the one piece of text that is not decoration.</b> An Import Node with no
 * filter takes everything and an Export Node with no filter does nothing, and those are opposite answers to the
 * same blank list, so the screen says which one is in front of you instead of leaving it to be discovered.
 */
public class NodeScreen extends AbstractContainerScreen<NodeMenu> {
    private static final int CONTENT_X = 8;
    private static final int CONTENT_WIDTH = NodeMenu.IMAGE_WIDTH - 16;

    /** The filter list's own well, below the controls and the entry box. */
    private static final int LIST_Y = 86;

    private static final int LIST_HEIGHT = 60;

    private static final int ROW_HEIGHT = 12;

    /** Where the mode and component-sensitivity lines are drawn, and hit-tested. */
    private static final int MODE_Y = 58;

    /** The right-hand column: component sensitivity, and the Stock Node's amount. */
    private static final int RIGHT_X = 90;

    private static final int OK_COLOUR = 0xFF7BC46C;

    private static final int WARN_COLOUR = 0xFFE0A030;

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
    private @Nullable Button stockDownButton;
    private @Nullable Button stockUpButton;
    private @Nullable EditBox entry;

    private int scrollRow;

    public NodeScreen(NodeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, NodeMenu.IMAGE_WIDTH, NodeMenu.IMAGE_HEIGHT);
        this.inventoryLabelY = NodeMenu.INVENTORY_TOP - 11;
    }

    @Override
    protected void init() {
        super.init();

        // §11 — "every screen has a '?' that opens the relevant page". This screen had none until round 4's
        // audit of that promise; the automation chapter is the one that explains what these three roles do.
        this.addRenderableWidget(VSPanel.helpButton(
                this, this.leftPos + this.imageWidth - 18, this.topPos + 5, "automation"));

        this.redstoneButton = this.addRenderableWidget(Button.builder(
                        this.redstoneLabel(), button -> this.cycleRedstone())
                .bounds(this.leftPos + CONTENT_X, this.topPos + 18, CONTENT_WIDTH, 16)
                .build());

        this.roundRobinButton = this.addRenderableWidget(Button.builder(
                        this.roundRobinLabel(), button -> this.toggleRoundRobin())
                .bounds(this.leftPos + CONTENT_X, this.topPos + 36, 78, 16)
                .build());

        // The stock stepper exists only on a Stock Node. Hidden rather than greyed: a control that does nothing
        // on the block in front of you is noise, and the Hub screen already made that choice for its tabs.
        boolean stock = this.menu.role() == NodeRole.STOCK;
        this.stockDownButton = this.addRenderableWidget(Button.builder(
                        Component.literal("-"), button -> this.stepStock(-1))
                .bounds(this.leftPos + RIGHT_X, this.topPos + 36, 16, 16)
                .build());
        this.stockUpButton = this.addRenderableWidget(Button.builder(
                        Component.literal("+"), button -> this.stepStock(1))
                .bounds(this.leftPos + CONTENT_X + CONTENT_WIDTH - 16, this.topPos + 36, 16, 16)
                .build());
        this.stockDownButton.visible = stock;
        this.stockUpButton.visible = stock;

        this.entry = new EditBox(
                this.font,
                this.leftPos + CONTENT_X + 6,
                this.topPos + 72,
                CONTENT_WIDTH - 12,
                12,
                Component.translatable("gui.vstorage.hub.filter.add"));
        this.entry.setBordered(false);
        this.entry.setMaxLength(64);
        this.entry.setHint(Component.translatable("gui.vstorage.hub.filter.add"));
        this.addRenderableWidget(this.entry);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        // The labels are the state: the server echoes every edit back, and a button still reading the old value
        // after a clamp would be the screen disagreeing with the block.
        if (this.redstoneButton != null) {
            this.redstoneButton.setMessage(this.redstoneLabel());
            this.roundRobinButton.setMessage(this.roundRobinLabel());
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

        NodeSettings settings = this.menu.settings();
        ItemFilter filter = settings.filter();

        if (this.menu.role() == NodeRole.STOCK) {
            // A stock list is a list of things to keep, so whitelist/blacklist has nothing to say about it.
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.node.stock_list"),
                    CONTENT_X + 6,
                    MODE_Y,
                    VSPanel.TEXT_DIM,
                    false);
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.node.stock_amount", settings.stockAmount()),
                    RIGHT_X + 18,
                    41,
                    VSPanel.TEXT,
                    false);
            if (this.patternRefusedTicks > 0) {
                // §4.7 — a stock list names items, so a #tag or @mod entry was refused rather than accepted
                // and quietly ignored. Drawn over the label it replaces, so it cannot be missed.
                graphics.text(
                        this.font,
                        Component.translatable("gui.vstorage.node.stock_needs_items"),
                        CONTENT_X + 6,
                        MODE_Y,
                        WARN_COLOUR,
                        false);
            }
        } else {
            graphics.text(
                    this.font,
                    Component.translatable(
                            filter.mode() == ItemFilter.Mode.WHITELIST
                                    ? "gui.vstorage.hub.filter.whitelist"
                                    : "gui.vstorage.hub.filter.blacklist"),
                    CONTENT_X + 6,
                    MODE_Y,
                    filter.mode() == ItemFilter.Mode.WHITELIST ? OK_COLOUR : WARN_COLOUR,
                    false);
            graphics.text(
                    this.font,
                    Component.translatable(
                            filter.componentSensitive()
                                    ? "gui.vstorage.hub.filter.components_on"
                                    : "gui.vstorage.hub.filter.components_off"),
                    RIGHT_X,
                    MODE_Y,
                    VSPanel.TEXT_DIM,
                    false);
        }

        graphics.enableScissor(
                CONTENT_X + 1, LIST_Y + 1, CONTENT_X + CONTENT_WIDTH - 1, LIST_Y + LIST_HEIGHT - 1);

        List<Component> rows = filterRows(filter);
        if (rows.isEmpty()) {
            // The two blank-filter meanings are opposites, so the screen names the one that applies here.
            graphics.text(
                    this.font,
                    Component.translatable(this.menu.role() == NodeRole.IMPORT
                            ? "gui.vstorage.node.empty_takes_all"
                            : "gui.vstorage.node.empty_does_nothing"),
                    CONTENT_X + 6,
                    LIST_Y + 6,
                    this.menu.role() == NodeRole.IMPORT ? VSPanel.LABEL : WARN_COLOUR,
                    false);
            graphics.disableScissor();
            return;
        }

        int visible = LIST_HEIGHT / ROW_HEIGHT;
        for (int i = 0; i < visible; i++) {
            int index = this.scrollRow + i;
            if (index >= rows.size()) {
                break;
            }
            int y = LIST_Y + 2 + i * ROW_HEIGHT;
            if (this.rowAt(mouseX, mouseY) == index) {
                graphics.fill(CONTENT_X + 2, y - 1, CONTENT_X + CONTENT_WIDTH - 2, y + ROW_HEIGHT - 2, VSPanel.HOVER);
            }
            graphics.text(this.font, rows.get(index), CONTENT_X + 6, y + 1, VSPanel.TEXT, false);
        }
        graphics.disableScissor();
    }

    /** Every entry as one flat list: items, then tags, then mods — the order they are matched in. */
    private static List<Component> filterRows(ItemFilter filter) {
        List<Component> rows = new ArrayList<>(filter.items().size() + filter.tags().size() + filter.mods().size());
        for (ItemResource item : filter.items()) {
            rows.add(item.getHoverName());
        }
        for (Identifier tag : filter.tags()) {
            rows.add(Component.literal("#" + tag));
        }
        for (String mod : filter.mods()) {
            rows.add(Component.literal("@" + mod));
        }
        return rows;
    }

    // ----------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (this.entry != null && this.entry.isFocused() && !this.entry.isMouseOver(event.x(), event.y())) {
            this.entry.setFocused(false);
        }

        int localX = (int) event.x() - this.leftPos;
        int localY = (int) event.y() - this.topPos;

        if (this.menu.role() != NodeRole.STOCK
                && localY >= MODE_Y - 2
                && localY < MODE_Y + 10
                && localX >= CONTENT_X
                && localX < CONTENT_X + CONTENT_WIDTH) {
            ItemFilter filter = this.menu.settings().filter();
            ItemFilter edited = localX < RIGHT_X
                    ? filter.withMode(
                            filter.mode() == ItemFilter.Mode.WHITELIST
                                    ? ItemFilter.Mode.BLACKLIST
                                    : ItemFilter.Mode.WHITELIST)
                    : filter.withComponentSensitive(!filter.componentSensitive());
            this.send(this.menu.settings().withFilter(edited));
            return true;
        }

        int row = this.rowAt(event.x(), event.y());
        if (row >= 0) {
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
        if (scrollY == 0.0 || this.rowRegion(mouseX, mouseY) < 0) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        int size = filterRows(this.menu.settings().filter()).size();
        int max = Math.max(0, size - LIST_HEIGHT / ROW_HEIGHT);
        this.scrollRow = Math.clamp(this.scrollRow - (int) Math.signum(scrollY), 0, max);
        return true;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (this.entry != null
                && this.entry.isFocused()
                && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
            this.addEntry(this.entry.getValue());
            return true;
        }
        // While the box has focus, typing goes to the box — otherwise "e" closes the screen mid-word.
        if (this.entry != null && this.entry.isFocused() && event.key() != GLFW.GLFW_KEY_ESCAPE) {
            return this.entry.keyPressed(event) || super.keyPressed(event);
        }
        return super.keyPressed(event);
    }

    private int rowAt(double mouseX, double mouseY) {
        int offset = this.rowRegion(mouseX, mouseY);
        if (offset < 0) {
            return -1;
        }
        int index = this.scrollRow + offset / ROW_HEIGHT;
        return index < filterRows(this.menu.settings().filter()).size() ? index : -1;
    }

    /** Pixels down the list well, or −1 when the mouse is not over it. Shared by the hit test and the scroll. */
    private int rowRegion(double mouseX, double mouseY) {
        int x = (int) mouseX - this.leftPos - CONTENT_X;
        int y = (int) mouseY - this.topPos - LIST_Y - 2;
        if (x < 0 || x >= CONTENT_WIDTH || y < 0 || y >= LIST_HEIGHT - 2) {
            return -1;
        }
        return y;
    }

    // ----------------------------------------------------------------- edits

    private void cycleRedstone() {
        this.send(this.menu.settings().withRedstone(this.menu.settings().redstone().next()));
    }

    private void toggleRoundRobin() {
        this.send(this.menu.settings().withRoundRobin(!this.menu.settings().roundRobin()));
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
            Identifier id = Identifier.tryParse(text);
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

    /** Removes the nth entry of the flattened list, in the same order {@link #filterRows} lays it out. */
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
}
