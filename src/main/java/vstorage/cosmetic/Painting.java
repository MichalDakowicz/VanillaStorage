package vstorage.cosmetic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.block.NetworkNodeBlock;
import vstorage.item.PaintBrushItem;
import vstorage.network.NetworkGraphData;

/**
 * What a Paint Brush click does (OVERVIEW §8.3).
 *
 * <p><b>Every appearance change in the mod goes through here, and every one of them needs the brush.</b> That is
 * the round-3 request taken literally — <em>"changing color and texture should be done while using a tool, not by
 * hand, it's hard to do anything with a block in your hand"</em> — and round 4's split of the two tools apart.
 * Before it, a facade was "right-click one of our blocks holding any block", which meant carrying oak planks past
 * a Hub facaded the Hub instead of opening it; the patch for that was a rule saying "unless the Tuner is in your
 * other hand", which is not a rule a player can guess. One tool, one gesture set, no exceptions.
 *
 * <p><b>Round 5 added a mode, and this is where it lands.</b> The gesture set above used every click the brush
 * had, and §8.3's face screen needed one more to open from — so the fifth gesture is not a click: sneak-scroll
 * cycles {@link PaintMode}. What a click does is now:
 *
 * <ul>
 *   <li>sneaking — strip the facade; the donor pops back out. Every mode, unchanged.</li>
 *   <li>a copy armed from the face screen — paste the armed block's faces here, and disarm.</li>
 *   <li>{@link PaintMode#FACADE} — wear the block in the other hand (§8.3)</li>
 *   <li>{@link PaintMode#RECOLOUR} — apply the dye in the other hand (§8.2: dyes stay)</li>
 *   <li>{@link PaintMode#FACES} — open the face screen for this block, which is where the six overlays and the
 *       three copy-from scopes live. The screen is opened by the client; see {@code VSClientInput}.</li>
 * </ul>
 *
 * <p>The other hand still supplies the material, because a dye or a donor is a thing you have to be holding
 * either way. What changed for somebody who never touches the wheel is that the brush now says what it wanted
 * instead of guessing: a dye in hand while the wheel is on Facade is a sentence, not a spent dye.
 *
 * <p><b>The empty-hand face toggle is gone, and that is the one real loss.</b> Clicking the face you mean was
 * fewer steps than opening a list of six, and it is now two clicks instead of one. What it buys is the rest of
 * §8.3: a screen can show all six faces at once — which the gesture never could — and it is the only place the
 * copy-from scopes could have lived.
 *
 * <p>Called from two places on purpose. A plain click reaches {@link NetworkNodeBlock}'s item hook, but a
 * <em>sneaking</em> click never does: {@code ServerPlayerGameMode.useItemOn} suppresses the block interaction
 * whenever the player is sneaking with anything in either hand, so the sneak gesture can only arrive through
 * {@code PaintBrushItem.useOn}. Both entry points call this, and the first one to consume wins.
 */
public final class Painting {
    private Painting() {}

    /**
     * Applies whichever gesture the player's hands describe.
     *
     * @param hand the hand holding the brush; the other one is read for a donor or a dye
     * @param face the face that was clicked, which is the face a face toggle speaks about
     */
    public static InteractionResult paint(
            BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, Direction face) {
        if (!(state.getBlock() instanceof NetworkNodeBlock)) {
            // Not ours. Pass rather than fail: a brush is a tool somebody may be holding while doing something
            // else entirely, and swallowing the click would make it feel broken everywhere but here.
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            // Let the client swing; the server decides what actually happened.
            return InteractionResult.SUCCESS;
        }

        ItemStack brush = player.getItemInHand(hand);
        ItemStack other = player.getItemInHand(
                hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);

        if (player.isShiftKeyDown()) {
            return strip(serverLevel, pos, player);
        }

        // An armed copy beats the mode. It was armed by a deliberate click in the face screen, it is exactly
        // one click long, and the tooltip has been saying so since it was armed — so a click that did anything
        // else here would be the tool ignoring the thing it is visibly holding.
        GlobalPos armed = PaintBrushItem.copySourceOf(brush);
        if (armed != null) {
            return paste(state, serverLevel, pos, player, brush, armed);
        }

        return switch (PaintBrushItem.modeOf(brush)) {
            case FACADE -> other.getItem() instanceof BlockItem donor
                    ? isValidDonor(donor)
                            ? applyFacade(other, donor, serverLevel, pos, player)
                            : refuse(player, "hint.vstorage.paint_bad_donor")
                    : refuse(player, "hint.vstorage.paint_need_block");
            case RECOLOUR -> {
                DyeColor dye = other.get(DataComponents.DYE);
                yield dye == null
                        ? refuse(player, "hint.vstorage.paint_need_dye")
                        : recolour(state, serverLevel, pos, player, other, TrimColor.of(dye));
            }
            // The screen is the feedback, and the client has already opened it — see VSClientInput. CONSUME
            // rather than SUCCESS_SERVER so the server does not also swing the arm for something that did not
            // change the world.
            case FACES -> InteractionResult.CONSUME;
        };
    }

    /**
     * Applies the faces of a block armed in the face screen to the one just clicked (§8.3).
     *
     * <p>Faces only, like every other copy-from scope — see {@link PaintUndo} for why a copy does not carry the
     * facade or the dye. The arming is cleared whatever happens, including when the source has gone: an arming
     * that survived its own failure would be a brush that pastes something unexpected several minutes later.
     */
    private static InteractionResult paste(
            BlockState state,
            ServerLevel level,
            BlockPos pos,
            Player player,
            ItemStack brush,
            GlobalPos armed) {
        PaintBrushItem.disarm(brush);
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.CONSUME;
        }
        if (!armed.dimension().equals(level.dimension()) || !level.isLoaded(armed.pos())) {
            return refuse(player, "hint.vstorage.paint_copy_source_gone");
        }
        BlockState source = level.getBlockState(armed.pos());
        if (source.getBlock() != state.getBlock()) {
            return refuse(player, "hint.vstorage.paint_copy_wrong_kind");
        }
        int copied = FacePainting.copy(
                level, serverPlayer, armed.pos(), it.unimi.dsi.fastutil.longs.LongSet.of(pos.asLong()));
        say(player, copied > 0 ? "hint.vstorage.paint_copy_one" : "hint.vstorage.paint_copy_same");
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Wears a donor block's appearance (§8.3).
     *
     * <p>The donor is stored as the block's default state: a facade is a picture, not a block — no neighbour
     * updates, no block entity, nothing the donor would normally do.
     */
    private static InteractionResult applyFacade(
            ItemStack stack, BlockItem donor, ServerLevel level, BlockPos pos, Player player) {
        NetworkGraphData data = NetworkGraphData.get(level);
        BlockState donorState = donor.getBlock().defaultBlockState();
        BlockState previous = data.facadeAt(pos.asLong());
        if (previous != null && previous.getBlock() == donorState.getBlock()) {
            // Already wearing this. Refusing rather than swapping it for itself is what stops V5's "new one
            // drops but block changes": re-applying the same donor consumed a block and popped one back out.
            return InteractionResult.CONSUME;
        }
        data.setFacade(level, pos, donorState);
        if (previous != null) {
            // The old donor comes back rather than being eaten: swapping a facade costs one block, not two.
            dropDonor(level, pos, previous);
        }
        stack.consume(1, player);
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.6F, 1.0F);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** Sneak-right-click strips the facade and pops the donor block out (§8.3). */
    private static InteractionResult strip(ServerLevel level, BlockPos pos, Player player) {
        NetworkGraphData data = NetworkGraphData.get(level);
        BlockState donor = data.facadeAt(pos.asLong());
        if (donor == null) {
            return refuse(player, "hint.vstorage.paint_nothing_to_strip");
        }
        data.setFacade(level, pos, null);
        dropDonor(level, pos, donor);
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.6F, 0.9F);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Dyeing (§8.2).
     *
     * <p>Goes through the graph rather than only through {@code setBlock} because with
     * {@code colorSegregation} on this is a wiring change: dyeing a trim in the middle of a run can split a
     * network in two, and that has to be a real split rather than a cosmetic one. It goes through
     * {@code reseat} for the ordering reason that method spells out, which is what makes the split actually
     * happen.
     */
    private static InteractionResult recolour(
            BlockState state,
            ServerLevel level,
            BlockPos pos,
            Player player,
            ItemStack dyeStack,
            TrimColor colour) {
        if (state.getValue(NetworkNodeBlock.COLOR) == colour) {
            return InteractionResult.CONSUME;
        }
        level.setBlock(pos, state.setValue(NetworkNodeBlock.COLOR, colour), Block.UPDATE_ALL);
        NetworkGraphData data = NetworkGraphData.get(level);
        // Inside reseat, not before it. The colour is what the adjacency rule reads, and writing it first makes
        // the edge it just severed invisible to the split detection — see NetworkGraphData#reseat. This used to
        // be two statements and it is the reason dyeing a trim in the middle of a run never actually split a
        // network under colorSegregation.
        data.reseat(pos, () -> data.setColor(pos, colour));
        dyeStack.consume(1, player);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Whether a block may be worn as a disguise (§8.3).
     *
     * <p>Two refusals. <b>Our own blocks</b>, because a facade model that delegated to another of ours would
     * eventually be asked to draw itself. And <b>anything with a block entity</b> — a chest, a furnace, a
     * shulker box — which the first test round found the hard way: holding a chest and right-clicking a trim ate
     * the chest to paint a wall. A facade is a picture, and a block that holds contents is not one; it is also
     * exactly the block a player is most likely to be carrying when they reach for something to paint with.
     */
    public static boolean isValidDonor(BlockItem donor) {
        Block block = donor.getBlock();
        return !(block instanceof NetworkNodeBlock) && !block.defaultBlockState().hasBlockEntity();
    }

    /** Drops a donor at the block it was covering. The floor is the last resort everywhere (§5.6). */
    public static void dropDonor(ServerLevel level, BlockPos pos, BlockState donor) {
        Containers.dropItemStack(
                level,
                pos.getX() + 0.5,
                pos.getY() + 0.5,
                pos.getZ() + 0.5,
                new ItemStack(donor.getBlock()));
    }

    private static InteractionResult refuse(Player player, String translationKey) {
        say(player, translationKey);
        // CONSUME rather than FAIL: the click did reach the right block and the player was told why nothing
        // happened. FAIL here would also let the click fall through to placing whatever is in the other hand.
        return InteractionResult.CONSUME;
    }

    private static void say(Player player, String translationKey) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.sendSystemMessage(Component.translatable(translationKey), true);
        }
    }

    /** The donor a position wears, for callers that only need to read it. */
    public static @Nullable BlockState facadeAt(ServerLevel level, BlockPos pos) {
        return NetworkGraphData.get(level).facadeAt(pos.asLong());
    }
}
