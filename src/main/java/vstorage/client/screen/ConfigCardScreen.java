package vstorage.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import vstorage.network.payload.SelectConfigCardSlotPayload;
import vstorage.registry.VSDataComponents;
import vstorage.settings.CardSlots;
import vstorage.settings.NodeSettings;

/**
 * The four stable places on a Config Card (OVERVIEW §4.7).
 *
 * <p>This is a chooser, not a second node editor: opening a complex screen merely to pick which template a
 * card writes would make the quick gesture slower than carrying four cards. It tells the player which slots are
 * blank, highlights the live one, and closes as soon as a new choice is made. The node's own screen remains the
 * place where settings are edited.
 *
 * <p><b>Each slot says what it holds, not merely that it holds something.</b> "Stored" and "Blank" made four
 * numbered boxes; how many filter entries a setup has, when it is allowed to act and which face it reaches
 * through make four named setups, and naming them is the whole difference between a card you can use and a card
 * you have to remember. The well under the grid carries the long version for whichever slot the mouse is over,
 * because a 92-pixel button cannot hold a sentence.
 *
 * <p>A slot cannot say which <em>role</em> it is for: a card stores a {@link NodeSettings}, and the role belongs
 * to the block rather than to the settings — the same card writes an Import Node and an Export Node. That is by
 * design (§4.7) and it is why the summary talks about the filter, the redstone mode and the face instead.
 */
public class ConfigCardScreen extends Screen {
    private static final int WIDTH = 220;

    /** Where the grid of four starts, and how big each of them is. */
    private static final int GRID_TOP = 48;

    private static final int SLOT_WIDTH = 92;

    private static final int SLOT_HEIGHT = 26;

    /** The well under the grid that carries the hovered slot's summary. */
    private static final int DETAIL_TOP = GRID_TOP + 2 * (SLOT_HEIGHT + 6) + 4;

    private static final int DETAIL_HEIGHT = 16;

    private static final int HEIGHT = DETAIL_TOP + DETAIL_HEIGHT + 10;

    private final InteractionHand hand;
    private final CardSlots slots;
    private int left;
    private int top;

    /** Which slot the mouse is over, decided while drawing so the detail well cannot disagree with the grid. */
    private int hovered = -1;

    public ConfigCardScreen(InteractionHand hand, ItemStack card) {
        super(Component.translatable("gui.vstorage.config_card.title"));
        this.hand = hand;
        CardSlots stored = card.get(VSDataComponents.CARD_SLOTS.get());
        NodeSettings legacy = card.get(VSDataComponents.NODE_SETTINGS.get());
        this.slots = stored != null ? stored : legacy == null ? CardSlots.EMPTY : CardSlots.ofLegacy(legacy);
    }

    @Override
    protected void init() {
        this.left = (this.width - WIDTH) / 2;
        this.top = (this.height - HEIGHT) / 2;
        for (int slot = 0; slot < CardSlots.SLOTS; slot++) {
            int index = slot;
            NodeSettings settings = this.slots.configs().get(slot);
            // Only the slot number on the button's own label: it is centred, and a centred two-line label is
            // not something vanilla's button draws. The summary goes on underneath in extractRenderState,
            // left-aligned, where it reads as a caption rather than as a second title.
            Button button = Button.builder(
                            Component.translatable("gui.vstorage.config_card.slot_number", slot + 1),
                            pressed -> this.select(index))
                    .bounds(this.slotX(slot), this.slotY(slot), SLOT_WIDTH, SLOT_HEIGHT)
                    .build();
            button.setTooltip(Tooltip.create(Component.translatable(
                    settings == null
                            ? "gui.vstorage.config_card.slot_blank_tip"
                            : "gui.vstorage.config_card.slot_written_tip")));
            this.addRenderableWidget(button);
        }
    }

    private int slotX(int slot) {
        return this.left + 16 + (slot % 2) * (SLOT_WIDTH + 4);
    }

    private int slotY(int slot) {
        return this.top + GRID_TOP + (slot / 2) * (SLOT_HEIGHT + 6);
    }

    /**
     * The one line a slot's button has room for: how many filter entries, and when it is allowed to act.
     *
     * <p>Those two because they are what distinguishes two setups a player made for different jobs. A blank
     * slot says so, since "no entries" and "nothing written here" are not the same thing — the first is a
     * filter that accepts everything.
     */
    private Component summary(int slot) {
        NodeSettings settings = this.slots.configs().get(slot);
        if (settings == null) {
            return Component.translatable("gui.vstorage.config_card.blank");
        }
        return Component.translatable(
                "gui.vstorage.config_card.summary",
                settings.filter().entryCount(),
                Component.translatable(
                        "gui.vstorage.node.redstone." + settings.redstone().getSerializedName()));
    }

    /** The long version, for the well: everything a slot holds that is worth a word. */
    private Component detail(int slot) {
        NodeSettings settings = this.slots.configs().get(slot);
        if (settings == null) {
            return Component.translatable("gui.vstorage.config_card.detail_blank");
        }
        return Component.translatable(
                "gui.vstorage.config_card.detail",
                settings.filter().entryCount(),
                Component.translatable(
                        "gui.vstorage.node.redstone." + settings.redstone().getSerializedName()),
                Component.translatable(settings.targetFace().translationKey()),
                settings.stockAmount());
    }

    private void select(int slot) {
        // A click is a request, as every inventory edit is. The server checks the selected hand still holds a
        // Config Card; closing immediately also prevents a stale snapshot from pretending the choice landed.
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                new SelectConfigCardSlotPayload(this.hand == InteractionHand.OFF_HAND, slot));
        this.onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        VSPanel.panel(graphics, this.left, this.top, WIDTH, HEIGHT);
        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.config_card.choose"),
                this.left + 16,
                this.top + 18,
                WIDTH - 32);
        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.config_card.hint"),
                this.left + 16,
                this.top + 32,
                VSPanel.TEXT_DIM,
                false);

        // The fill is deliberately behind vanilla's normal button: selection is context, while the button still
        // needs to look pressable. A colour-only selected state would lose that distinction at low GUI scales.
        int selected = this.slots.selected();
        graphics.fill(
                this.slotX(selected) - 2,
                this.slotY(selected) - 2,
                this.slotX(selected) + SLOT_WIDTH + 2,
                this.slotY(selected) + SLOT_HEIGHT + 2,
                VSPanel.SELECT);

        VSPanel.inset(graphics, this.left + 14, this.top + DETAIL_TOP, WIDTH - 28, DETAIL_HEIGHT);
        super.extractRenderState(graphics, mouseX, mouseY, partial);

        // Over the buttons, because it is a caption on each of them. Drawn after super for that reason alone.
        this.hovered = -1;
        for (int slot = 0; slot < CardSlots.SLOTS; slot++) {
            int x = this.slotX(slot);
            int y = this.slotY(slot);
            if (mouseX >= x && mouseX < x + SLOT_WIDTH && mouseY >= y && mouseY < y + SLOT_HEIGHT) {
                this.hovered = slot;
            }
            graphics.text(
                    this.font,
                    VSPanel.clip(this.font, this.summary(slot), SLOT_WIDTH - 8),
                    x + 4,
                    y + SLOT_HEIGHT - 10,
                    VSPanel.TEXT_DIM,
                    false);
        }

        int described = this.hovered >= 0 ? this.hovered : selected;
        graphics.text(
                this.font,
                VSPanel.clip(this.font, this.detail(described), WIDTH - 36),
                this.left + 18,
                this.top + DETAIL_TOP + 4,
                VSPanel.TEXT,
                false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
