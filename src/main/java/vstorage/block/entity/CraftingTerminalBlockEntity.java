package vstorage.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import vstorage.registry.VSBlockEntities;

/**
 * The Crafting Terminal's block entity (OVERVIEW §4.5).
 *
 * <p>A Storage Terminal with the grid switched on, and that is the whole of it: the two blocks share the menu,
 * the screen, the delta stream and every action, so they share the block entity too. What differs is nine slots
 * and a result, which {@link #hasCraftingGrid} turns on.
 *
 * <p><b>The grid's contents live here, and that is a change of mind.</b> They used to be tipped back into the
 * network on close, on the grounds that a crafting grid is a workbench and not a chest. In play that was wrong:
 * a terminal is a station you come back to, half a recipe laid out is work in progress, and closing the screen
 * to go and fetch the ninth ingredient threw away the eight you had placed. So the nine stacks are saved with
 * the block, reloaded into the menu when it opens, and there is a Clear button for when you actually do want
 * them back on the network. Breaking the block still drops them, so nothing is hidden and nothing is lost.
 */
public class CraftingTerminalBlockEntity extends StorageTerminalBlockEntity {
    /** The nine input slots, as they were when the screen last closed. */
    private final NonNullList<ItemStack> grid = NonNullList.withSize(9, ItemStack.EMPTY);

    public CraftingTerminalBlockEntity(BlockPos pos, BlockState state) {
        super(VSBlockEntities.CRAFTING_TERMINAL.get(), pos, state);
    }

    @Override
    public boolean hasCraftingGrid() {
        return true;
    }

    /** What the grid held. Live list; {@link #storeGrid} is the way to write it. */
    public NonNullList<ItemStack> grid() {
        return this.grid;
    }

    /** Records the grid as the menu is closing. */
    public void storeGrid(NonNullList<ItemStack> stacks) {
        for (int slot = 0; slot < this.grid.size(); slot++) {
            this.grid.set(slot, slot < stacks.size() ? stacks.get(slot).copy() : ItemStack.EMPTY);
        }
        this.setChanged();
    }

    /**
     * Drops the grid where the terminal stood, and empties it.
     *
     * <p>The nine slots are never exposed as an item capability — a hopper reaching into a half-laid-out recipe
     * would be a very confusing hopper — so this is the only way they leave the block other than the menu. It
     * runs from {@code playerWillDestroy}, while the block entity is certainly still there.
     */
    public void dropGrid(net.minecraft.server.level.ServerLevel level) {
        for (int slot = 0; slot < this.grid.size(); slot++) {
            ItemStack stack = this.grid.set(slot, ItemStack.EMPTY);
            if (!stack.isEmpty()) {
                net.minecraft.world.Containers.dropItemStack(
                        level,
                        this.worldPosition.getX() + 0.5,
                        this.worldPosition.getY() + 0.5,
                        this.worldPosition.getZ() + 0.5,
                        stack);
            }
        }
        this.setChanged();
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, this.grid, true);
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        super.loadAdditional(input);
        ContainerHelper.loadAllItems(input, this.grid);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.vstorage.crafting_terminal");
    }
}
