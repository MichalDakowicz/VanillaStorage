package vstorage.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import vstorage.menu.ArmoryRackMenu;

/**
 * The Armory Rack's screen (OVERVIEW §4.13).
 *
 * <p>A double chest's worth of slots, drawn rather than blitted like every other screen in this mod. It exists
 * only because the rack needed a menu of its own to enforce its filter (see {@link ArmoryRackMenu}); the layout
 * is deliberately a vanilla chest's, because a rack is a chest for gear and every player already knows how to
 * use one.
 */
public class ArmoryRackScreen extends AbstractContainerScreen<ArmoryRackMenu> {
    public ArmoryRackScreen(ArmoryRackMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ArmoryRackMenu.IMAGE_WIDTH, ArmoryRackMenu.IMAGE_HEIGHT);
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
                this, this.leftPos + this.imageWidth - 18, this.topPos + 5, "racks"));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        super.extractBackground(graphics, mouseX, mouseY, partial);
        VSPanel.panel(graphics, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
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
    }
}
