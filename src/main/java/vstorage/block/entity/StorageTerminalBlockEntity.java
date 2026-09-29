package vstorage.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.menu.TerminalMenu;
import vstorage.registry.VSAttachments;
import vstorage.registry.VSBlockEntities;
import vstorage.settings.TerminalLayout;

/**
 * The terminal's block entity, and the {@link MenuProvider} the screen opens through.
 *
 * <p>Does not tick. A terminal costs the server nothing at all while nobody has it open (OVERVIEW §10); the
 * delta stream that keeps an open screen current is driven by the menu, not by the block.
 *
 * <p>What this will own is the per-block state a terminal cannot derive: its facade donor (§8) and its frame
 * material. Player-specific state — grid size, sort order, pins — belongs to the player, not to the block, so
 * two people using the same terminal do not fight over its layout (§7).
 */
public class StorageTerminalBlockEntity extends BlockEntity implements MenuProvider {
    public StorageTerminalBlockEntity(BlockPos pos, BlockState state) {
        this(VSBlockEntities.STORAGE_TERMINAL.get(), pos, state);
    }

    /** For the Crafting Terminal (§4.5), which is this block entity with the grid switched on. */
    protected StorageTerminalBlockEntity(
            net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /**
     * Whether the terminal this block entity belongs to has a 3x3 under its item list (§4.5).
     *
     * <p>Asked here rather than read off the block, because the answer has to travel with the menu-open packet
     * and the resize path reopens the menu from the block entity it already has in hand.
     */
    public boolean hasCraftingGrid() {
        return false;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.vstorage.storage_terminal");
    }

    /**
     * The player's own grid size decides the menu's shape (§7), which is why this reads the player rather than
     * the block: two people at one terminal each get the layout they set.
     */
    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new TerminalMenu(
                containerId, inventory, this.getBlockPos(), layoutOf(player), this.hasCraftingGrid(),
                false, null,
                this.hasCraftingGrid() || (player.level() instanceof net.minecraft.server.level.ServerLevel level
                        && TerminalMenu.stationAreaFor(level, this.getBlockPos())));
    }

    public static TerminalLayout layoutOf(Player player) {
        return player.getData(VSAttachments.TERMINAL_LAYOUT.get());
    }
}
