package vstorage.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import vstorage.registry.VSBlockEntities;
import vstorage.registry.VSTags;

/**
 * The Armory Rack's 54 slots, and the rule that only gear may go in them (OVERVIEW §4.13).
 *
 * <p>The filter is <b>inherent to the block, not configured</b>: max stack size 1, and nothing that carries
 * contents of its own. Shulker boxes and bundles are max-stack-1 by nature but are storage rather than gear,
 * and letting them in would turn one rack into fifty-four nested inventories. The
 * {@code vstorage:armory_rack_denied} tag is the seam for anything else a pack wants kept out.
 *
 * <p>Rejected items are not lost: routing finds them another home, exactly as it would if the rack were full
 * (§5.6). "This block will not take it" and "this item is destroyed" are never the same sentence here.
 */
public class ArmoryRackBlockEntity extends BaseContainerBlockEntity {
    /** §4.13 — a double chest's worth of gear in one block, because tool and armour hoards get huge. */
    public static final int SLOTS = 54;

    private NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);

    public ArmoryRackBlockEntity(BlockPos pos, BlockState state) {
        super(VSBlockEntities.ARMORY_RACK.get(), pos, state);
    }

    /**
     * The whole of the rack's filter, in one place.
     *
     * <p>Every way in goes through {@link #canPlaceItem}, which goes through here: the screen, a hopper, our
     * own routing and any other mod's pipe all get the same answer, and there is no second copy of the rule to
     * drift from this one.
     */
    public static boolean accepts(ItemStack stack) {
        return !stack.isEmpty()
                && stack.getMaxStackSize() == 1
                && !stack.has(DataComponents.CONTAINER)
                && !stack.has(DataComponents.BUNDLE_CONTENTS)
                && !stack.is(VSTags.Items.ARMORY_RACK_DENIED);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return accepts(stack);
    }

    /**
     * The rack's contents, saved.
     *
     * <p>{@link BaseContainerBlockEntity} does <b>not</b> do this for you: its own {@code saveAdditional} writes
     * the lock code and the custom name and nothing else, and every vanilla container that extends it — the
     * chest included — writes its items itself. Without these two methods a rack full of gear comes back empty
     * from the next chunk unload, which is the worst bug this mod could have and the one the first test round
     * found by relogging.
     */
    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, this.items);
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        super.loadAdditional(input);
        this.items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, this.items);
    }

    @Override
    protected Component getDefaultName() {
        return Component.translatable("block.vstorage.armory_rack");
    }

    @Override
    protected AbstractContainerMenu createMenu(int containerId, Inventory inventory) {
        // Our own menu rather than ChestMenu.sixRows, and not for novelty: a vanilla Slot returns true from
        // mayPlace and never asks the container, so a chest menu let cobblestone into a rack by hand while
        // routing — which goes through the item capability — refused it. See ArmoryRackMenu.
        return new vstorage.menu.ArmoryRackMenu(containerId, inventory, this);
    }

    @Override
    public int getContainerSize() {
        return SLOTS;
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return this.items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> items) {
        this.items = items;
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }
}
