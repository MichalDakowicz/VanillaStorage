package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.CraftingTerminalBlockEntity;

/**
 * Crafting Terminal — a Storage Terminal with a 3×3 under it (OVERVIEW §4.5).
 *
 * <p>Subclassing the terminal rather than copying it, because every gesture is the same one: it faces the room,
 * it opens on right-click at the player's own grid size, it explains itself on a broken network, and it says so
 * when placed onto nothing. The only difference is the block entity it builds, which is what turns the grid on.
 */
public class CraftingTerminalBlock extends StorageTerminalBlock {
    public CraftingTerminalBlock(Properties properties) {
        super(properties);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CraftingTerminalBlockEntity(pos, state);
    }

    /**
     * A half-laid-out recipe comes back out when the terminal comes down.
     *
     * <p>The grid persists across a close and a reload now (see {@link CraftingTerminalBlockEntity}), which
     * means the block can be holding items — so it has to give them back, or the change from "tipped into the
     * network on close" to "kept" would be a way to lose eight planks by mining a block.
     */
    @Override
    public net.minecraft.world.level.block.state.BlockState playerWillDestroy(
            net.minecraft.world.level.Level level,
            BlockPos pos,
            BlockState state,
            net.minecraft.world.entity.player.Player player) {
        if (level instanceof net.minecraft.server.level.ServerLevel serverLevel
                && level.getBlockEntity(pos) instanceof CraftingTerminalBlockEntity terminal) {
            terminal.dropGrid(serverLevel);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void affectNeighborsAfterRemoval(
            BlockState state,
            net.minecraft.server.level.ServerLevel level,
            BlockPos pos,
            boolean movedByPiston) {
        if (level.getBlockEntity(pos) instanceof CraftingTerminalBlockEntity terminal) {
            terminal.dropGrid(level);
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }
}
