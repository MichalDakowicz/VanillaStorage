package vstorage.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import vstorage.menu.ArmoryRackMenu;
import vstorage.settings.TerminalGeometry;

/**
 * The Armory Rack's screen (OVERVIEW §4.13).
 *
 * <p>A double chest's worth of slots, drawn rather than blitted like every other screen in this mod. The layout
 * is deliberately a vanilla chest's, because a rack is a chest for gear and every player already knows how to
 * use one — two cards since round 5, the rack's and the player's, for the reason §7 gives.
 *
 * <p><b>Two lines of chrome, and both are about the same confusion.</b> A rack refuses cobblestone silently:
 * the slot simply does not take it, and a player who has not read §4.13 has a chest that appears broken. So the
 * header carries how full it is and the line under the slots says what it accepts. Nothing else on this screen
 * needs explaining, and neither would if the refusal were visible in the moment it happened — but a slot cannot
 * say why it said no, so the screen says it in advance.
 */
public class ArmoryRackScreen extends AbstractContainerScreen<ArmoryRackMenu> {

    /** The inner margin of both cards. Five, because at 176 pixels wide there is no room for more. */
    private static final int CARD_PAD = ArmoryRackMenu.CARD_PAD;

    public ArmoryRackScreen(ArmoryRackMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ArmoryRackMenu.IMAGE_WIDTH, ArmoryRackMenu.IMAGE_HEIGHT);
        this.titleLabelX = CARD_PAD;
        this.titleLabelY = CARD_PAD;
        // The inventory card draws its own header, so the inherited label is moved out of the way rather than
        // drawn twice — see extractLabels.
        this.inventoryLabelY = ArmoryRackMenu.INVENTORY_TOP - 11;
    }

    /**
     * §11 — "every screen has a '?' that opens the relevant page", which this screen did not have.
     *
     * <p>Round 4's row 101 was about the Hub's button naming the wrong chapter; checking the promise across the
     * mod turned up two screens with no button at all. A missing one is the same failure as a wrong one from the
     * player's side, so both are fixed together.
     */
    @Override
    protected void init() {
        super.init();
        this.addRenderableWidget(VSPanel.helpButton(
                this, this.leftPos + this.imageWidth - 18, this.topPos + 4, "racks"));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        super.extractBackground(graphics, mouseX, mouseY, partial);
        VSPanel.panel(graphics, this.leftPos, this.topPos, this.imageWidth, ArmoryRackMenu.CARD_HEIGHT);
        VSPanel.inset(
                graphics,
                this.leftPos + CARD_PAD,
                this.topPos + ArmoryRackMenu.SLOTS_TOP - TerminalGeometry.SLOT_INSET - TerminalGeometry.WELL_PAD,
                this.imageWidth - CARD_PAD * 2,
                ArmoryRackMenu.ROWS * TerminalGeometry.CELL + TerminalGeometry.WELL_PAD * 2);
        InventoryCard.draw(
                graphics,
                this.font,
                this.playerInventoryTitle,
                this.leftPos,
                this.topPos + ArmoryRackMenu.CARD_HEIGHT + TerminalGeometry.GAP,
                CARD_PAD);
        for (Slot slot : this.menu.slots) {
            VSPanel.slot(graphics, this.leftPos + slot.x, this.topPos + slot.y);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.text(this.font, this.title, this.titleLabelX, this.titleLabelY, VSPanel.LABEL, false);

        // How full, in the header. Slots rather than items, and the two differ once the terminal collapses a
        // pile: this number is about whether there is room to put another axe in, which is a question about
        // slots, and it is the question somebody looking at a rack is asking.
        Component fill = Component.translatable(
                "gui.vstorage.rack.fill", this.usedSlots(), ArmoryRackMenu.ROWS * ArmoryRackMenu.COLUMNS);
        graphics.text(
                this.font,
                fill,
                this.imageWidth - CARD_PAD - 16 - this.font.width(fill),
                this.titleLabelY,
                VSPanel.TEXT_DIM,
                false);

        graphics.text(
                this.font,
                VSPanel.clip(
                        this.font,
                        Component.translatable("gui.vstorage.rack.accepts"),
                        this.imageWidth - CARD_PAD * 2),
                CARD_PAD,
                ArmoryRackMenu.ACCEPTS_Y,
                VSPanel.TEXT_DIM,
                false);
    }

    /** How many of the rack's own slots hold something. Its slots are the first block of the menu's. */
    private int usedSlots() {
        int used = 0;
        for (int i = 0; i < ArmoryRackMenu.ROWS * ArmoryRackMenu.COLUMNS; i++) {
            if (this.menu.slots.get(i).hasItem()) {
                used++;
            }
        }
        return used;
    }
}
