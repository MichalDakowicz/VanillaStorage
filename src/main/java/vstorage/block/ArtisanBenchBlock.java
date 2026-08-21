package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.ArtisanBenchBlockEntity;
import vstorage.network.graph.NodeKind;

/**
 * Artisan Bench — the block that lets a network craft (OVERVIEW §4.6).
 *
 * <p>It is an access block like the terminal, so it carries the network and belongs to the graph as
 * {@link NodeKind#TERMINAL}. Placing one is the whole gate: terminals on the same network gain a Craft button,
 * and what the bench holds decides how clever the planner is allowed to be.
 *
 * <p>Right-click opens its four upgrade slots and nothing else. There is no crafting grid here — the crafting
 * you do by hand belongs to the Crafting Terminal (§4.5), and a bench that also had a grid would be two blocks
 * wearing one name.
 */
public class ArtisanBenchBlock extends NetworkNodeBlock implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public ArtisanBenchBlock(Properties properties) {
        super(NodeKind.TERMINAL, properties);
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context)
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ArtisanBenchBlockEntity(pos, state);
    }

    /** Empty hand opens the upgrade slots; sneaking keeps the facade gesture every block of ours has (§8). */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown()) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        if (!(level instanceof ServerLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof ArtisanBenchBlockEntity bench) {
            serverPlayer.openMenu(bench, buffer -> buffer.writeBlockPos(pos));
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * The upgrades come back out when a player breaks the bench.
     *
     * <p><b>Here rather than only in the removal hook, and that is the fix for AJ11.</b> This runs while the
     * bench is still standing, so the block entity is certainly reachable; the removal hook runs after the
     * block has gone, where whether the container is still there depends on the path that took it away. That
     * dependency is why the upgrades sometimes stayed in the hole.
     */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel serverLevel
                && level.getBlockEntity(pos) instanceof ArtisanBenchBlockEntity bench) {
            bench.dropUpgrades(serverLevel);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /**
     * The upgrades come back out when the bench comes down some other way — an explosion, a piston, a mod.
     *
     * <p>Not on the item and not in a loot table: an upgrade is a crafted item worth real resources, and
     * pocketing a bench's worth of them inside one block is the same mistake the rack deliberately avoids
     * (§4.13). Dropping is idempotent because {@code dropContents} empties the container as it goes, so this
     * finds nothing left after a player break.
     */
    @Override
    protected void affectNeighborsAfterRemoval(
            BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        if (level.getBlockEntity(pos) instanceof ArtisanBenchBlockEntity bench) {
            Containers.dropContents(level, pos, bench.upgradeSlots());
        }
        // Jobs are anchored to the bench that started them (§4.6): with the bench gone there is nothing left to
        // read a step time from, and a job that kept running from a hole in the ground would be a ghost.
        vstorage.network.NetworkGraphData data = level.getDataStorage().get(vstorage.network.NetworkGraphData.TYPE);
        if (data != null) {
            data.jobs().cancelAt(pos.asLong());
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    /**
     * A plain right-click here does this block's job; painting it needs the Tuner in hand.
     *
     * <p>See {@link NetworkNodeBlock#cosmeticsUnlocked}: carrying building blocks past your own network should
     * not repaint it, and reaching a screen should not depend on having empty hands.
     */
    @Override
    protected boolean cosmeticsUnlocked(net.minecraft.world.entity.player.Player player) {
        return holdingTuner(player);
    }

}
