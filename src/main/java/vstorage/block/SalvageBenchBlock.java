package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.SalvageBenchBlockEntity;
import vstorage.config.VSConfig;
import vstorage.network.graph.NodeKind;

/**
 * The Salvage Bench (OVERVIEW §4.14).
 *
 * <p>An access block like the terminal, so it carries the network and belongs to the graph as
 * {@link NodeKind#TERMINAL} — which is what lets its screen browse the network's worn-out gear rather than only
 * what you are carrying.
 *
 * <p><b>{@code salvageBench.enabled = false} makes it inert, not absent.</b> The block still places and still
 * wires, because a server that turns the feature off after a base was built should not silently delete a wall.
 * What it will not do is open: right-clicking says so once, in the action bar, rather than opening a screen whose
 * every button is greyed.
 */
public class SalvageBenchBlock extends NetworkNodeBlock implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public SalvageBenchBlock(Properties properties) {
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
        return new SalvageBenchBlockEntity(pos, state);
    }

    /** Empty hand opens the three panes; sneaking keeps the facade gesture every block of ours has (§8). */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown()) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        if (!(level instanceof ServerLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        if (!VSConfig.SERVER.salvageEnabled.get()) {
            // One line on the action bar rather than a screen full of greyed buttons. A disabled feature should
            // say it is disabled, not act broken.
            serverPlayer.sendSystemMessage(
                    net.minecraft.network.chat.Component.translatable("message.vstorage.salvage.disabled"), true);
            return InteractionResult.SUCCESS_SERVER;
        }
        if (level.getBlockEntity(pos) instanceof SalvageBenchBlockEntity bench) {
            serverPlayer.openMenu(bench, buffer -> {
                buffer.writeBlockPos(pos);
                vstorage.settings.SalvageSettings.STREAM_CODEC.encode(buffer, bench.settings());
            });
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Redstone changes reach the automation gate (§4.14, §4.7's rule reused).
     *
     * <p>{@code neighborChanged} is the only moment a signal can be known to have <em>changed</em>, which is what
     * makes {@code PULSE} an event rather than a poll. A bench with automation off still receives this and still
     * records the edge, so switching automation on does not need a second redstone change to wake it.
     */
    @Override
    protected void neighborChanged(
            BlockState state,
            Level level,
            BlockPos pos,
            Block neighborBlock,
            @Nullable Orientation orientation,
            boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, orientation, movedByPiston);
        if (level instanceof ServerLevel serverLevel
                && serverLevel.getBlockEntity(pos) instanceof SalvageBenchBlockEntity bench) {
            bench.onSignalChanged(serverLevel.hasNeighborSignal(pos));
        }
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
