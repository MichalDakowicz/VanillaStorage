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
 */
public class ConfigCardScreen extends Screen {
    private static final int WIDTH = 220;
    private static final int HEIGHT = 132;
    private static final int SLOT_WIDTH = 92;
    private static final int SLOT_HEIGHT = 26;

    private final InteractionHand hand;
    private final CardSlots slots;
    private int left;
    private int top;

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
            int x = this.left + 16 + (slot % 2) * (SLOT_WIDTH + 4);
            int y = this.top + 48 + (slot / 2) * (SLOT_HEIGHT + 6);
            NodeSettings settings = this.slots.configs().get(slot);
            Component state = Component.translatable(
                    settings == null ? "gui.vstorage.config_card.blank" : "gui.vstorage.config_card.written");
            Button button = Button.builder(
                            Component.translatable("gui.vstorage.config_card.slot", slot + 1, state),
                            pressed -> this.select(index))
                    .bounds(x, y, SLOT_WIDTH, SLOT_HEIGHT)
                    .build();
            button.setTooltip(Tooltip.create(Component.translatable(
                    settings == null
                            ? "gui.vstorage.config_card.slot_blank_tip"
                            : "gui.vstorage.config_card.slot_written_tip")));
            this.addRenderableWidget(button);
        }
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
        int x = this.left + 14 + (selected % 2) * (SLOT_WIDTH + 4);
        int y = this.top + 46 + (selected / 2) * (SLOT_HEIGHT + 6);
        graphics.fill(x, y, x + SLOT_WIDTH + 4, y + SLOT_HEIGHT + 4, VSPanel.SELECT);
        super.extractRenderState(graphics, mouseX, mouseY, partial);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
