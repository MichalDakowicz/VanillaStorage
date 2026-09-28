package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.BackpackDockBlockEntity;
import vstorage.dock.DockStock;
import vstorage.item.ConfigCardItem;
import vstorage.network.NetworkGraphData;
import vstorage.registry.VSDataComponents;
import vstorage.settings.NodeSettings;

/**
 * Backpack Dock — one container item, on the network, with a stocking button (OVERVIEW §4.9).
 *
 * <p><b>Not a network node</b>, the same as an Armory Rack (§4.13): it is a container, so it clusters by
 * touching and a Storage Link adopts it with the rest of the wall. What makes it special to routing is a tag —
 * {@code vstorage:priority/dock} defaults it to −20/−20, so a docked pack is read from and taken from like any
 * chest but is never where a deposit lands first (§5.5).
 *
 * <p><b>No screen, and no menu.</b> Pillar 4 says configuration lives in the Hub screen and never on a block,
 * and everything a dock has to be told is one filter; the Tool Link had the same shape and the answer there was
 * the Config Card (§4.10), which is already how a setup travels. So the block has three gestures and no UI:
 *
 * <ul>
 *   <li>right-click with a dockable item — dock it;</li>
 *   <li>right-click with a Config Card — read or write the stock list, exactly as at an automation node;</li>
 *   <li>right-click with an empty hand — <b>stock from network</b>, and say what happened;</li>
 *   <li>sneak-right-click with an empty hand — take the pack back.</li>
 * </ul>
 *
 * <p>Sneak is the retrieval gesture rather than the stocking one on purpose: stocking is the thing you do every
 * time you walk past, and taking the pack out is the thing you do when you mean to leave.
 */
public class BackpackDockBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    /**
     * A tray rather than a cube (docs/TEXTURES.md §4.1): the model's own boxes, turned to each facing.
     *
     * <p>Round 4: <em>"backpack dock would look very good as a model instead of a block so items could be visible
     * inside"</em>. §4.9's whole point is that a wall of docks is a kit room — "my mining pack is the third one" —
     * and a cube cannot say that.
     *
     * <p><b>The shape is the model, box for box</b> ({@link DockGeometry}, checked against the model file by
     * {@code DockGeometryTest}). The shape has to match the model or the block is a lie about where it is, and this
     * one was: it was written for the first bracket — a full sixteen-pixel plate three pixels deep, two arms and a
     * shelf — and kept when the user's tray model replaced it, so the outline stood on the side the tray is open, at
     * the wrong size, and the tray's real back wall could be walked through. A dock you can walk through while it
     * looks solid is the same class of bug §4.16 avoids by making a facaded cable a full cube.
     *
     * <p>Built per facing rather than dynamically, because unlike a cable this shape depends only on the
     * blockstate — which means vanilla's per-state shape cache is correct for it and {@code hasDynamicShape} is
     * not needed.
     */
    private static final java.util.Map<Direction, VoxelShape> SHAPES = trayShapes();


    public BackpackDockBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    /**
     * The tray, in the model's own orientation and then rotated to each facing.
     *
     * <p>Model space is FACING=NORTH, which is the blockstate's unrotated variant: the back wall is at the +Z side
     * because that is the wall the dock was placed against, and the opening faces −Z at the player. Getting that
     * backwards puts the wall in the room and the opening in the wall, which reads as a dock mounted inside out —
     * and the user's model, as first imported, was exactly that; {@code tools/generate_dock.py} turns it.
     */
    private static java.util.Map<Direction, VoxelShape> trayShapes() {
        VoxelShape north = Shapes.empty();
        for (double[] box : DockGeometry.BOXES) {
            north = Shapes.or(north, Block.box(box[0], box[1], box[2], box[3], box[4], box[5]));
        }
        north = north.optimize();

        java.util.EnumMap<Direction, VoxelShape> shapes = new java.util.EnumMap<>(Direction.class);
        shapes.put(Direction.NORTH, north);
        shapes.put(Direction.SOUTH, rotateY(north, 2));
        shapes.put(Direction.EAST, rotateY(north, 1));
        shapes.put(Direction.WEST, rotateY(north, 3));
        return java.util.Collections.unmodifiableMap(shapes);
    }

    /** One quarter turn about Y, {@code times} times. Written out because 26.2 has no shape-rotation helper. */
    private static VoxelShape rotateY(VoxelShape shape, int times) {
        VoxelShape turned = shape;
        for (int i = 0; i < times; i++) {
            VoxelShape source = turned;
            java.util.List<net.minecraft.world.phys.AABB> boxes = source.toAabbs();
            VoxelShape next = Shapes.empty();
            for (net.minecraft.world.phys.AABB box : boxes) {
                // (x, z) -> (1 - z, x): a quarter turn clockwise seen from above, which is what Y_ROT_90 does to
                // the model. The two have to agree or the shape and the picture point different ways.
                next = Shapes.or(
                        next,
                        Shapes.box(1.0 - box.maxZ, box.minY, box.minX, 1.0 - box.minZ, box.maxY, box.maxX));
            }
            turned = next;
        }
        return turned;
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
        return new BackpackDockBlockEntity(pos, state);
    }

    /**
     * Docking, and writing the stock list.
     *
     * <p>The Config Card is checked first: a card is not a thing anybody wants docked, and it is the one item
     * whose own capability question does not decide what happens to it.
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
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return stack.getItem() instanceof ConfigCardItem || BackpackDockBlockEntity.accepts(stack)
                    ? InteractionResult.SUCCESS
                    : super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (!(serverLevel.getBlockEntity(pos) instanceof BackpackDockBlockEntity dock)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }

        if (stack.getItem() instanceof ConfigCardItem) {
            // The same gesture, the same two messages and the same record as every automation node, so a player
            // who has configured an Export Node already knows how this works (§4.7).
            ConfigCardItem.exchange(
                    stack,
                    () -> NodeSettings.DEFAULT.withFilter(dock.stockFilter()),
                    settings -> dock.setStockFilter(settings.filter()),
                    serverPlayer,
                    player.isShiftKeyDown());
            return InteractionResult.SUCCESS_SERVER;
        }

        if (!BackpackDockBlockEntity.accepts(stack)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (!dock.isEmpty()) {
            serverPlayer.sendSystemMessage(Component.translatable("message.vstorage.dock.occupied"), true);
            return InteractionResult.SUCCESS_SERVER;
        }

        dock.dock(stack);
        // The pack's slots are the dock's contribution to its cluster, so the index has to be told a container
        // here changed — otherwise the terminal would show the pack's contents only after the next diff scan
        // happened to reach this cluster.
        NetworkGraphData.get(serverLevel).onContainerChanged(pos);
        serverPlayer.sendSystemMessage(
                Component.translatable("message.vstorage.dock.docked", dock.docked().getHoverName()), true);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Stocking, and retrieval.
     *
     * <p>Every outcome says something. The block's whole behaviour is invisible on it — what is docked, whether
     * a stock list exists, whether a link has adopted it — and the three ways it can do nothing look identical
     * from outside (§11).
     */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)
                || !(player instanceof ServerPlayer serverPlayer)
                || !(serverLevel.getBlockEntity(pos) instanceof BackpackDockBlockEntity dock)) {
            return InteractionResult.SUCCESS_SERVER;
        }

        if (player.isShiftKeyDown()) {
            return takeBack(serverLevel, pos, serverPlayer, dock);
        }

        DockStock.Report report = DockStock.run(serverLevel, NetworkGraphData.get(serverLevel), pos, dock);
        serverPlayer.sendSystemMessage(
                switch (report.outcome()) {
                    case NOTHING_DOCKED -> Component.translatable("message.vstorage.dock.empty");
                    case NO_FILTER -> Component.translatable("message.vstorage.dock.no_filter");
                    case OFFLINE -> Component.translatable("message.vstorage.dock.offline");
                    case NOTHING_MOVED -> Component.translatable("message.vstorage.dock.nothing");
                    case STOCKED -> Component.translatable("message.vstorage.dock.stocked", report.moved());
                },
                true);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Hands the docked pack back, to the player if it will fit and to the floor otherwise.
     *
     * <p>Never nowhere: the pack has contents, and §5.6's "reject, never void" is about exactly this kind of
     * moment. Dropping is the last resort, not the first.
     */
    private static InteractionResult takeBack(
            ServerLevel level, BlockPos pos, ServerPlayer player, BackpackDockBlockEntity dock) {
        if (dock.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.vstorage.dock.empty"), true);
            return InteractionResult.SUCCESS_SERVER;
        }

        ItemStack taken = dock.undock();
        NetworkGraphData.get(level).onContainerChanged(pos);
        if (!player.addItem(taken)) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, taken);
        }
        player.sendSystemMessage(Component.translatable("message.vstorage.dock.taken"), true);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * A broken dock gives the pack back.
     *
     * <p>On the floor rather than inside the dropped dock item, the same call the Armory Rack makes (§4.13): a
     * dock you could pocket with a full backpack inside it would be a bag of holding, which is a different block
     * from the one §4.9 describes.
     */
    @Override
    protected void affectNeighborsAfterRemoval(
            BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        if (level.getBlockEntity(pos) instanceof BackpackDockBlockEntity dock && !dock.isEmpty()) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, dock.undock());
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    @Override
    public ItemStack getCloneItemStack(
            LevelReader level, BlockPos pos, BlockState state, boolean includeData, Player player) {
        ItemStack stack = super.getCloneItemStack(level, pos, state, includeData, player);
        return stack;
    }
}
