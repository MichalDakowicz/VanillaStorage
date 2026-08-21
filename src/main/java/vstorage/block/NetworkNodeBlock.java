package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import vstorage.cosmetic.TrimColor;
import vstorage.cosmetic.WoodVariant;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NodeKind;
import vstorage.registry.VSDataComponents;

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
 *   <li><b>The frame material.</b> A wood variant is a data component on the item and a blockstate on the
 *       placed block (OVERVIEW §8), so fifteen materials cost one item and one registry entry instead of
 *       fifteen of each. Placement carries the component into the state; picking the block carries it back.</li>
 * </ul>
 */
public abstract class NetworkNodeBlock extends Block {
    /** OVERVIEW §8 — the frame material. On the blockstate so a trim can render without a block entity. */
    public static final EnumProperty<WoodVariant> VARIANT = EnumProperty.create("variant", WoodVariant.class);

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

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(VARIANT, COLOR);
    }

    // ------------------------------------------------------------- the variant

    /** The frame material a placement should use, taken from the item that was placed. */
    /**
     * Wears a donor block's appearance (§8).
     *
     * <p>The donor is stored as the block's default state: a facade is a picture, not a block — no neighbour
     * updates, no block entity, nothing the donor would normally do. Our own blocks are refused as donors,
     * which is also what keeps the model from being asked to draw itself.
     */
    private InteractionResult applyFacade(
            ItemStack stack, BlockItem donor, Level level, BlockPos pos, Player player) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }

        NetworkGraphData data = NetworkGraphData.get(serverLevel);
        BlockState donorState = donor.getBlock().defaultBlockState();
        BlockState previous = data.facadeAt(pos.asLong());
        if (previous != null && previous.getBlock() == donorState.getBlock()) {
            // Already wearing this. Refusing rather than swapping it for itself is what stops V5's "new one
            // drops but block changes": re-applying the same donor consumed a block and popped one back out.
            return InteractionResult.CONSUME;
        }
        data.setFacade(serverLevel, pos, donorState);
        if (previous != null) {
            // The old donor comes back rather than being eaten: swapping a facade costs one block, not two.
            dropDonor(serverLevel, pos, previous);
        }
        stack.consume(1, player);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** Sneak with an empty hand strips the facade and pops the donor block out (§8). */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown() || !(level instanceof ServerLevel serverLevel)) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }

        NetworkGraphData data = NetworkGraphData.get(serverLevel);
        BlockState donor = data.facadeAt(pos.asLong());
        if (donor == null) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }

        data.setFacade(serverLevel, pos, null);
        dropDonor(serverLevel, pos, donor);
        return InteractionResult.SUCCESS_SERVER;
    }

    private static void dropDonor(ServerLevel level, BlockPos pos, BlockState donor) {
        net.minecraft.world.Containers.dropItemStack(
                level,
                pos.getX() + 0.5,
                pos.getY() + 0.5,
                pos.getZ() + 0.5,
                new ItemStack(donor.getBlock()));
    }

    /**
     * Whether a block may be worn as a disguise (§8).
     *
     * <p>Two refusals. <b>Our own blocks</b>, because a facade model that delegated to another of ours would
     * eventually be asked to draw itself. And <b>anything with a block entity</b> — a chest, a furnace, a
     * shulker box — which the first test round found the hard way: holding a chest and right-clicking a trim ate
     * the chest to paint a wall. A facade is a picture, and a block that holds contents is not one; it is also
     * exactly the block a player is most likely to be carrying when they click a trim by accident.
     */
    private static boolean isValidDonor(BlockItem donor) {
        Block block = donor.getBlock();
        return !(block instanceof NetworkNodeBlock) && !block.defaultBlockState().hasBlockEntity();
    }

    protected static WoodVariant variantOf(ItemStack stack) {
        return stack.getOrDefault(VSDataComponents.WOOD_VARIANT.get(), WoodVariant.DEFAULT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(VARIANT, variantOf(context.getItemInHand()));
    }

    @Override
    public ItemStack getCloneItemStack(
            LevelReader level, BlockPos pos, BlockState state, boolean includeData, Player player) {
        ItemStack stack = super.getCloneItemStack(level, pos, state, includeData, player);
        stack.set(VSDataComponents.WOOD_VARIANT.get(), state.getValue(VARIANT));
        return stack;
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
            dropDonor(level, pos, donor);
        }
    }

    /**
     * Dyeing (§8): right-click with any dye.
     *
     * <p>No GUI and no crafting step, the same shape as the wood-variant scroll beside it. With
     * {@code colorSegregation} on this is also a wiring change, which is why it goes through the graph rather
     * than only through {@code setBlock} — dyeing a trim in the middle of a run can split a network in two, and
     * that has to be a real split rather than a cosmetic one.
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
        if (!this.cosmeticsUnlocked(player)) {
            // The block has a job and the player is holding something that is not for it. Do the job. See
            // cosmeticsUnlocked for why this is not simply "paint it".
            return this.useWithoutItem(state, level, pos, player, hit);
        }
        return this.applyCosmetic(stack, state, level, pos, player, hand, hit);
    }

    /**
     * Whether a right-click holding an item may paint this block.
     *
     * <p><b>Wiring: always. A block with a screen: only with a Tuner in the off hand.</b> The third round's note
     * was "changing color and texture should be done while using a tool, not by hand, it's hard to do anything
     * with a block in your hand", and it is right twice over. Right-clicking a Hub while carrying oak planks
     * facaded the Hub instead of opening it, so a player ferrying building blocks could not use their own
     * network; and a facade applied by accident to a functional block costs a plank and a confused minute.
     *
     * <p>Trims, links and resonators have no competing use, so nothing is gained by putting their gesture behind
     * anything — and they are the blocks you paint by the hundred. Everything with a screen or an action keeps
     * that action on a plain click and paints only when the Tuner, which is already the mod's maintenance tool
     * and already the thing that reveals facades, is in the other hand. It cannot happen by accident, and it is
     * a tool rather than a modifier key, which is what was asked for.
     *
     * <p>Deliberately <em>not</em> the sneak modifier: sneak-right-click with a block in hand is how a player
     * places a block against an interactive one, and stealing that would break building next to every terminal
     * in the game.
     */
    protected boolean cosmeticsUnlocked(Player player) {
        return true;
    }

    /** Whether the Tuner is in the off hand, which is what unlocks painting a block that has its own use. */
    protected static boolean holdingTuner(Player player) {
        return player.getOffhandItem().getItem() instanceof vstorage.item.TunerItem
                || player.getMainHandItem().getItem() instanceof vstorage.item.TunerItem;
    }

    /**
     * Dyes or facades, or falls through to vanilla if the held item is neither.
     *
     * <p>Split out of {@link #useItemOn} so a subclass that owns the plain click can still offer the gesture,
     * and so there is exactly one implementation of "what does holding this at one of our blocks mean".
     */
    protected final InteractionResult applyCosmetic(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit) {
        // The dye is a data component in 26.2 rather than a property of the item class, which is the better
        // seam anyway: anything a pack marks as a dye works here, not only vanilla's sixteen items.
        DyeColor dye = stack.get(DataComponents.DYE);
        if (dye == null) {
            // §8 — camouflage: hold any block, right-click, and this one wears its appearance. No GUI, no
            // slot, no crafting step, exactly like applying an armour trim.
            if (stack.getItem() instanceof BlockItem donor && isValidDonor(donor)) {
                return this.applyFacade(stack, donor, level, pos, player);
            }
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }

        TrimColor colour = TrimColor.of(dye);
        if (state.getValue(COLOR) == colour) {
            return InteractionResult.CONSUME;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }

        serverLevel.setBlock(pos, state.setValue(COLOR, colour), Block.UPDATE_ALL);
        NetworkGraphData data = NetworkGraphData.get(serverLevel);
        data.setColor(pos, colour);
        data.recolour(pos);
        stack.consume(1, player);
        return InteractionResult.SUCCESS_SERVER;
    }
}
