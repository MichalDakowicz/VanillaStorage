package vstorage.menu;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import vstorage.block.entity.ArmoryRackBlockEntity;
import vstorage.registry.VSMenus;
import vstorage.settings.TerminalGeometry;

/**
 * The Armory Rack's 54 slots (OVERVIEW §4.13).
 *
 * <p><b>This exists because {@code Slot#mayPlace} does not ask the container.</b> Vanilla's {@code Slot} returns
 * {@code true} unconditionally and never consults {@code Container#canPlaceItem}, so a rack opened as a plain
 * {@code ChestMenu} accepted cobblestone and shulker boxes by hand while routing — which goes through the item
 * capability and does honour the filter — refused them. The first test round found exactly that asymmetry: "it
 * doesn't accept blocks when used via terminal but by hand it accepts them".
 *
 * <p>So the rack gets its own menu whose slots ask {@link ArmoryRackBlockEntity#accepts}. One rule, one place,
 * every way in: the screen, a hopper, our own routing and any other mod's pipe all get the same answer.
 */
public class ArmoryRackMenu extends AbstractContainerMenu {
    public static final int COLUMNS = 9;

    public static final int ROWS = 6;

    public static final int IMAGE_WIDTH = 176;

    /** The inner margin of both cards. Five: at 176 pixels wide, nine slots and their well leave no more. */
    public static final int CARD_PAD = 5;

    public static final int SLOTS_TOP = TerminalGeometry.inventorySlotsTop(CARD_PAD);

    /** The line that says what the rack takes, under the slots — see the screen for why it is there. */
    public static final int ACCEPTS_Y = SLOTS_TOP + ROWS * 18 + 5;

    /** The rack's own card ends under that line. */
    public static final int CARD_HEIGHT = ACCEPTS_Y + 9 + CARD_PAD;

    public static final int INVENTORY_TOP =
            CARD_HEIGHT + TerminalGeometry.GAP + TerminalGeometry.inventorySlotsTop(CARD_PAD);

    public static final int IMAGE_HEIGHT =
            CARD_HEIGHT + TerminalGeometry.GAP + TerminalGeometry.inventoryCardHeight(CARD_PAD);

    private final Container rack;

    public ArmoryRackMenu(int containerId, Inventory inventory, Container rack) {
        super(VSMenus.ARMORY_RACK.get(), containerId);
        this.rack = rack;
        rack.startOpen(inventory.player);

        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                this.addSlot(new GearSlot(
                        rack,
                        row * COLUMNS + column,
                        TerminalGeometry.inventorySlotsLeft(CARD_PAD) + column * 18,
                        SLOTS_TOP + row * 18));
            }
        }
        this.addStandardInventorySlots(
                inventory, TerminalGeometry.inventorySlotsLeft(CARD_PAD), INVENTORY_TOP);
    }

    public ArmoryRackMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(containerId, inventory, new SimpleContainer(ROWS * COLUMNS));
    }

    @Override
    public boolean stillValid(Player player) {
        return this.rack.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.rack.stopOpen(player);
    }

    /**
     * Shift-click moves gear in and out, and refuses what the rack refuses.
     *
     * <p>{@code moveItemStackTo} consults {@code mayPlace} on the way in, so the filter is enforced here for
     * free rather than needing a second copy of the rule.
     */
    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        Slot slot = this.slots.get(slotIndex);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int rackSlots = ROWS * COLUMNS;

        if (slotIndex < rackSlots) {
            if (!this.moveItemStackTo(stack, rackSlots, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!this.moveItemStackTo(stack, 0, rackSlots, false)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    /** A slot that only takes what the rack takes (§4.13). */
    private static final class GearSlot extends Slot {
        private GearSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return ArmoryRackBlockEntity.accepts(stack);
        }

        @Override
        public int getMaxStackSize() {
            // A rack holds non-stackables, so a slot holds one. Saying so here also stops a shift-click from
            // trying to pile sixty-four of something into a slot that would refuse them one at a time.
            return 1;
        }
    }
}
