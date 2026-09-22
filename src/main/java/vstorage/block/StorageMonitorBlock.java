package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.StorageMonitorBlockEntity;
import vstorage.network.graph.NodeKind;

/**
 * Storage Monitor — one item's count, on the wall, without opening anything (OVERVIEW §4.8).
 *
 * <p>Item-frame thin, so a row of them reads as a label board rather than as machinery, and the three gestures
 * are the ones the block is for: sneak-right-click assigns the item it watches, left-click withdraws a stack,
 * right-click deposits what you are holding. No screen, because a monitor that opened a screen would just be a
 * worse terminal.
 *
 * <p>It is an access block on the network like the terminal is, so it belongs to the graph as
 * {@link NodeKind#TERMINAL} — the kind is "something that opens a view on the network", and a monitor is
 * exactly that with the view fixed to one row.
 */
public class StorageMonitorBlock extends NetworkNodeBlock implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** Two pixels deep, flat against the wall behind it. */
    private static final VoxelShape NORTH = Block.box(0.0, 0.0, 14.0, 16.0, 16.0, 16.0);
    private static final VoxelShape SOUTH = Block.box(0.0, 0.0, 0.0, 16.0, 16.0, 2.0);
    private static final VoxelShape WEST = Block.box(14.0, 0.0, 0.0, 16.0, 16.0, 16.0);
    private static final VoxelShape EAST = Block.box(0.0, 0.0, 0.0, 2.0, 16.0, 16.0);

    public StorageMonitorBlock(Properties properties) {
        super(NodeKind.TERMINAL, properties);
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    /**
     * The monitor's base coat does not join its neighbours' (OVERVIEW §8.6).
     *
     * <p>Its whole front is the screen and its body is a two-pixel plate, so there is no 16×16 frame for a join
     * line to continue into — the same reason {@code VSModelSwap} leaves it out of the paint wrapper entirely.
     * Saying so here rather than relying on that omission matters because this answer is also read of the
     * monitor as somebody else's <em>neighbour</em>: a trim beside a monitor must not open its own frame towards
     * a block that has no frame to meet it.
     */
    @Override
    public boolean baseCoatConnects() {
        return false;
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
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
            default -> NORTH;
        };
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
        return new StorageMonitorBlockEntity(pos, state);
    }

    /**
     * Right-click with something in hand: assign it while sneaking, deposit it otherwise (§4.8).
     *
     * <p>Assigning is the sneak gesture because it is the rarer one — you set a monitor up once and then use
     * it for weeks — and because putting the destructive-looking action behind a modifier means a mis-click
     * while ferrying items cannot silently repoint the display.
     */
    @Override
    protected InteractionResult useNonPaintItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit) {
        if (stack.isEmpty()) {
            return super.useNonPaintItemOn(stack, state, level, pos, player, hand, hit);
        }
        // A monitor's job is to take what you are holding, and every appearance gesture is behind the Paint Brush
        // now (§8.3), which NetworkNodeBlock intercepts before this method is reached. So there is nothing left to
        // exempt here: a dye in hand is sixteen dyes to deposit, not a repaint.
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof StorageMonitorBlockEntity monitor)) {
            return InteractionResult.SUCCESS_SERVER;
        }

        // An unassigned monitor assigns on a plain click; an assigned one deposits, and sneak reassigns.
        //
        // Round 4 asked for the first half: "if has no item it should be a simple right click without sneak, its
        // more intuitive then shift right click to change". It is, and the reason is that the two gestures are
        // answering different questions. A blank monitor has nothing to deposit *into* — depositing through it
        // is just depositing at a wall — so the only thing a plain click can sensibly mean there is "watch this
        // one". Once it is watching something, a plain click is the deposit it was built for and changing the
        // subject is the rarer, deliberate act, which is what sneak is for everywhere else in this mod.
        if (player.isShiftKeyDown() || monitor.assigned().isEmpty()) {
            // Reached only when the held item opts out of the sneak bypass. The gesture that actually works for
            // an ordinary item is handled in VSNetworkEvents, which sees the click before vanilla suppresses it;
            // this branch stays so that both routes do the same thing rather than one of them depositing.
            monitor.assign(ItemResource.of(stack));
            return InteractionResult.SUCCESS_SERVER;
        }
        monitor.deposit(serverLevel, serverPlayer, hand);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** Empty-handed right-click deposits nothing and says what the monitor is showing instead. */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel serverLevel
                && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof StorageMonitorBlockEntity monitor) {
            monitor.describe(serverLevel, serverPlayer);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * Left-click withdraws a stack (§4.8).
     *
     * <p>{@code attack} rather than a break: a monitor you cannot punch for a stack of iron is missing the
     * point of the block, and it is the one place in the mod where hitting something is a use rather than a
     * mistake. Breaking it still works — that is a held swing against a block with almost no hardness.
     *
     * <p>One item a click, a stack while sneaking. The amount comes from the block entity so that the two
     * gestures cannot disagree with the tooltip about which is which.
     */
    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (level instanceof ServerLevel serverLevel
                && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof StorageMonitorBlockEntity monitor) {
            monitor.withdraw(serverLevel, serverPlayer, monitor.withdrawAmount(serverPlayer));
        }
    }
}
