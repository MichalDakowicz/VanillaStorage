package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import vstorage.cosmetic.Painting;
import vstorage.cosmetic.TrimColor;
import vstorage.item.PaintBrushItem;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NodeKind;

/**
 * Base class for every block that carries the network: trims, links, the hub, access blocks.
 *
 * <p>It does exactly two jobs, and it is worth being clear that neither of them is ticking.
 *
 * <ul>
 *   <li><b>Graph bookkeeping.</b> Placement and removal are the only moments the network topology can change,
 *       so they are the only moments any work happens (OVERVIEW §10). Each is one incremental update against
 *       the saved graph — a union for a placement, a bounded local re-walk for a removal — and both merely
 *       append to a queue that is drained once per tick.</li>
 *   <li><b>Letting the Paint Brush through.</b> Appearance is one item's job (§8.3) and the decisions all live
 *       in {@link Painting}; what this class owns is the guarantee that a brush click reaches it whatever the
 *       subclass does with its own right-click. See {@link #useNonPaintItemOn}.</li>
 * </ul>
 *
 * <p>The frame material that used to live here is gone. §8.2 replaced the fifteen wood variants with one base
 * coat, because they were a second appearance system competing with facades and facades win on every axis — more
 * choices, no scrolling, and they already worked on every block. An existing world's blocks fall back to the base
 * coat on load, which is the whole of the migration: they were only ever a texture.
 */
public abstract class NetworkNodeBlock extends Block {
    /**
     * OVERVIEW §8, §3.2 — the dye. Also on the blockstate, and for a second reason beyond colour: with
     * {@code colorSegregation} on it decides what connects to what, and connectivity may not depend on a block
     * entity that might not be loaded.
     */
    public static final EnumProperty<TrimColor> COLOR = EnumProperty.create("color", TrimColor.class);

    private final NodeKind nodeKind;

    protected NetworkNodeBlock(NodeKind nodeKind, Properties properties) {
        super(properties);
        this.nodeKind = nodeKind;
    }

    public final NodeKind nodeKind() {
        return this.nodeKind;
    }

    /**
     * Whether this block's base coat joins its neighbours' into one continuous frame (OVERVIEW §8.6).
     *
     * <p><b>True is the default because being a full cube is the default</b>, and §8.6's frame is drawn on a
     * full cube's six 16×16 faces. A block added later gets the joining base coat without anybody remembering to
     * ask for it, which is the right way round: the exceptions are the blocks with an unusual shape, and there
     * are two of them, and both are visibly odd enough that whoever writes one will already be overriding half
     * this class.
     *
     * <p>Overridden to false only where the shape makes a continuing frame meaningless — the monitor's two-pixel
     * plate — and additionally denied to every cable by {@link vstorage.cosmetic.BaseCoatJoin}, which tests the
     * {@link vstorage.block.CableBlock} marker rather than asking each cable class to remember to say no. A
     * cable's frame is a six-pixel core and three arms; a join line drawn across that reads as damage.
     */
    public boolean baseCoatConnects() {
        return true;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(COLOR);
    }

    /**
     * A Paint Brush click paints this block; anything else does the block's own job (§8.3).
     *
     * <p><b>Final, and the hook subclasses override is {@link #useNonPaintItemOn}.</b> That is not tidiness: a
     * plain right-click reaches the block before it reaches the item, so if a subclass that owns its click — a
     * dock, a monitor, a node with a Config Card — forgot to let the brush through, that block would simply be
     * unpaintable, silently, and the report would read "the brush does nothing on docks". Making the interception
     * unskippable means a block added later cannot have that bug.
     */
    @Override
    protected final InteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit) {
        if (stack.getItem() instanceof PaintBrushItem) {
            return Painting.paint(state, level, pos, player, hand, hit.getDirection());
        }
        return this.useNonPaintItemOn(stack, state, level, pos, player, hand, hit);
    }

    /** What a right-click with something that is not a Paint Brush does. Override this, not {@code useItemOn}. */
    protected InteractionResult useNonPaintItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit) {
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    // -------------------------------------------------------- graph bookkeeping

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        // A blockstate change on the same block — waterlogging, a variant cycle — is not a topology change.
        if (level instanceof ServerLevel serverLevel && !oldState.is(this)) {
            NetworkGraphData data = NetworkGraphData.get(serverLevel);
            // Colour before placement: the connection rule is consulted the moment the position joins, so a
            // dyed block that registered its colour afterwards would merge with its neighbours first and be
            // separated only by the next rebuild.
            data.setColor(pos, state.getValue(COLOR));
            data.place(pos, this.nodeKind);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);

        NetworkGraphData data = level.getDataStorage().get(NetworkGraphData.TYPE);
        if (data == null) {
            return;
        }

        // A block of ours replaced in place by another of ours — a trim swapped for a hub — reaches this hook as a
        // removal, because the block did change. The position is still a network node though, so removing it here
        // would delete the replacement. Reading the world rather than trusting the hook makes this correct
        // whichever order the engine runs placement and removal in.
        if (level.getBlockState(pos).getBlock() instanceof NetworkNodeBlock) {
            return;
        }

        data.remove(pos);
        data.setColor(pos, TrimColor.NONE);
        // §4.11 — an uplink's cached beacon goes with it. Harmless for every other kind, which has no entry:
        // one call here rather than an override on one block keeps the removal path in one place.
        data.uplinks().forget(pos.asLong());
        // The disguise goes with the block, and its donor comes back — a wall you dismantle should hand you
        // the blocks you dressed it with.
        BlockState donor = data.facadeAt(pos.asLong());
        if (donor != null) {
            data.setFacade(level, pos, null);
            Painting.dropDonor(level, pos, donor);
        }
        // §4.16 — a broken cable's cuts go with it. Left behind, they would apply to whatever was placed in that
        // position next, which is a run that refuses to join for a reason nothing on screen could explain.
        data.forgetCuts(level, pos);
    }
}
