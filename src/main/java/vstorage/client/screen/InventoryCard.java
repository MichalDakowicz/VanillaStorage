package vstorage.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import vstorage.settings.TerminalGeometry;

/**
 * The player's own inventory, drawn as a card of its own (OVERVIEW §7).
 *
 * <p><b>Two blocks, never one.</b> Every screen in the mod is the mod's panel with the player's inventory under
 * it, and drawing them as a single frame means one width governs both: a 320-pixel Hub then owns a 320-pixel
 * inventory strip with 138 pixels of nothing in it. So the panel is a card, the inventory is a card, and each
 * ends where its own content ends. Nine slots wide, always — that is what the inventory <em>is</em>.
 *
 * <p>Shared because five screens need the same card and the alternative is five copies of the same four
 * rectangles, which is how a mod ends up with an inventory whose header sits two pixels lower on one screen.
 * The terminal lays its own out from {@link TerminalGeometry} directly, since its card is part of an
 * arithmetic that also has to place real {@code Slot}s server-side.
 *
 * <p>The two wells share a border rather than being three pixels apart: vanilla's own
 * {@code addStandardInventorySlots} puts the hotbar 58 pixels below the first row and that number is not ours
 * to change, so a gap wide enough to read would put the hotbar's well two pixels off its own slots.
 */
public final class InventoryCard {

    private InventoryCard() {}

    /**
     * The card, its two wells and its header label.
     *
     * <p>Drawn from the background pass, in screen coordinates — the slot sprites and the items go on top of it
     * exactly as they do inside any other well.
     *
     * @param left the card's own left edge, in screen coordinates
     * @param top  the card's own top edge
     * @param pad  the inner margin, which is the screen's own: a wide panel uses a wider one
     */
    public static void draw(
            GuiGraphicsExtractor graphics, Font font, Component title, int left, int top, int pad) {
        VSPanel.panel(graphics, left, top, TerminalGeometry.inventoryCardWidth(pad),
                TerminalGeometry.inventoryCardHeight(pad));

        int wellLeft = left + pad;
        int wellWidth = TerminalGeometry.inventoryCardWidth(pad) - pad * 2;
        int firstRow = top + TerminalGeometry.inventorySlotsTop(pad);
        VSPanel.inset(
                graphics,
                wellLeft,
                firstRow - TerminalGeometry.SLOT_INSET - TerminalGeometry.WELL_PAD,
                wellWidth,
                3 * TerminalGeometry.CELL + TerminalGeometry.WELL_PAD * 2);
        VSPanel.inset(
                graphics,
                wellLeft,
                firstRow + 56 - TerminalGeometry.SLOT_INSET,
                wellWidth,
                TerminalGeometry.CELL + TerminalGeometry.WELL_PAD * 2);
        graphics.text(font, title, left + pad, top + pad, VSPanel.LABEL, false);
    }
}
