package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import vstorage.automation.NodeRole;
import vstorage.block.entity.AutomationNodeBlockEntity;
import vstorage.item.ConfigCardItem;
import vstorage.network.NetworkGraphData;
import vstorage.network.PlacementNotices;
import vstorage.network.graph.NodeKind;
import vstorage.settings.NodeSettings;

/**
 * The three automation nodes — Import, Export and Stock (OVERVIEW §4.7).
 *
 * <p>One class for all three, parameterised by {@link NodeRole}, because what differs between them is which
 * direction items travel and what an empty filter means; everything else — the frame, the facing, the filter,
 * the redstone modes, the rate — is shared, and three near-identical classes would be three places to fix a
 * bug.
 *
 * <p><b>The facing points into the container, not away from it.</b> A node is placed <em>against</em> the thing
 * it works on, so the face the player clicked is the one the node's front ends up touching. That makes the
 * gesture the same as placing a hopper against a chest, and it means a node is never left pointing at air by a
 * placement that looked right.
 *
 * <p><b>Nodes are the only blocks in this mod that act on their own, and they still do not tick.</b> Each
 * registers with the level's graph on load and is driven from the one per-tick pass that already exists
 * (§10, and see {@code NetworkGraphData#tickNodes}). A level with no nodes pays nothing; a level with fifty
 * pays one walk of a fifty-entry set, and each node's own rate limit is checked before anything at all is read
 * out of the world.
 */
public class AutomationNodeBlock extends NetworkNodeBlock implements EntityBlock {
    /**
     * Six-way rather than horizontal-only, and it matters: an Import Node under a mob farm and an Export Node
     * on top of a composter are both the obvious build, and neither is expressible with four directions.
     */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;

    private final NodeRole role;

    public AutomationNodeBlock(NodeRole role, Properties properties) {
        super(NodeKind.TERMINAL, properties);
        this.role = role;
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    public NodeRole role() {
        return this.role;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(FACING, facingFor(context));
    }

    /**
     * Which way the funnel ends up pointing.
     *
     * <p>The clicked face's normal points out of the block that was clicked and towards the player, so its
     * opposite is "into the thing I placed this against" — and that is still the first answer, because it is the
     * gesture the player made.
     *
     * <p><b>But a face with nothing on it is not an answer.</b> The third test round reported the funnel "always
     * on the underside", which is what placing a node on the floor beside a chest correctly produces: the
     * clicked face was the floor's top, so the node faced down into the floor and then did nothing for ever. A
     * hopper has the same problem and solves it by having somewhere to fall to; a node has six faces and no
     * reason to prefer a wall. So if the named face holds no item handler, the node turns to one that does,
     * trying where the player was looking first. It only settles for the clicked face when no neighbour at all
     * could be worked on — at which point the placement hint is already telling them something is wrong.
     */
    private static Direction facingFor(BlockPlaceContext context) {
        Direction clicked = context.getClickedFace().getOpposite();
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (holdsItems(level, pos, clicked)) {
            return clicked;
        }

        Direction look = context.getNearestLookingDirection();
        if (look != clicked && holdsItems(level, pos, look)) {
            return look;
        }
        for (Direction candidate : Direction.values()) {
            if (candidate != clicked && candidate != look && holdsItems(level, pos, candidate)) {
                return candidate;
            }
        }
        return clicked;
    }

    /** Whether the block on the far side of {@code into} would give a node something to talk to. */
    private static boolean holdsItems(Level level, BlockPos pos, Direction into) {
        BlockPos target = pos.relative(into);
        return level.isLoaded(target)
                && level.getCapability(
                                net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK,
                                target,
                                into.getOpposite())
                        != null;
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
        return new AutomationNodeBlockEntity(pos, state, this.role);
    }

    /** Empty hand opens the node's screen; sneaking keeps the facade gesture every block of ours has (§8). */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown()) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        if (!(level instanceof ServerLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof AutomationNodeBlockEntity node) {
            openNode(serverPlayer, node, pos);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Opens a node's screen with its role and current settings in the extra-data buffer.
     *
     * <p>The client needs both before the first frame: the role decides which controls exist at all, and the
     * settings are what those controls are showing. Sending them with the open packet means the screen is never
     * briefly blank and never briefly wrong.
     */
    public static void openNode(ServerPlayer player, AutomationNodeBlockEntity node, BlockPos pos) {
        player.openMenu(node, buffer -> {
            buffer.writeBlockPos(pos);
            buffer.writeEnum(node.role());
            NodeSettings.STREAM_CODEC.encode(buffer, node.settings());
        });
    }

    /**
     * A Config Card in hand reads or writes this node's setup (§4.7, roadmap 3.5); anything else falls through
     * to the dye and camouflage gestures every block of ours shares.
     */
    @Override
    protected InteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit) {
        if (stack.getItem() instanceof ConfigCardItem) {
            if (!(level instanceof ServerLevel) || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.SUCCESS;
            }
            if (level.getBlockEntity(pos) instanceof AutomationNodeBlockEntity node) {
                ConfigCardItem.exchange(stack, node, serverPlayer, player.isShiftKeyDown());
            }
            return InteractionResult.SUCCESS_SERVER;
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    /**
     * A rising edge, recorded rather than acted on (§4.7's Pulse mode).
     *
     * <p>The signal is read here because this is the only moment it can be known to have <em>changed</em>.
     * Polling instead would either miss a pulse shorter than the node's interval or cost a neighbour read per
     * node per tick, and both are worse than one boolean on the block entity.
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
                && level.getBlockEntity(pos) instanceof AutomationNodeBlockEntity node) {
            node.onSignalChanged(serverLevel.hasNeighborSignal(pos));
        }
    }

    /** §11 — a node placed onto nothing says so, like the terminal does, rather than silently doing nothing. */
    @Override
    public void setPlacedBy(
            Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel serverLevel && placer instanceof ServerPlayer player) {
            NetworkGraphData.get(serverLevel).notices().queue(player, pos, PlacementNotices.Kind.TERMINAL);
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
