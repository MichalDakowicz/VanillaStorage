package vstorage.cosmetic;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import vstorage.block.NetworkNodeBlock;
import vstorage.network.NetworkGraphData;
import vstorage.registry.VSAttachments;

/**
 * What the face screen asks the server to do (OVERVIEW §8.3).
 *
 * <p>Separate from {@link Painting} because the two answer different questions. {@code Painting} decides what
 * one click on one block means; this applies an edit the player has already described in a screen, to a set of
 * blocks they have already chosen. Keeping them apart is what stops the click path growing a "…unless the face
 * screen sent it" branch, which is the shape the brush's gestures were in before round 4 split the tools.
 *
 * <p><b>Everything here is re-checked server-side.</b> The face screen owns no menu, so there is no container id
 * to match a packet against — see {@code PaintActionPayload}. The check that replaces it is: the position is one
 * of ours, it is loaded, and the player is within reach of it. That is exactly what a right-click on the block
 * could have done.
 */
public final class FacePainting {

    private FacePainting() {}

    /** Sets one block's face mask outright. The screen sends the whole six bits, never a toggle. */
    public static void setMask(ServerLevel level, BlockPos pos, BlockState state, int mask) {
        NetworkGraphData.get(level).setFaceMask(level, pos, state, mask);
    }

    /**
     * Copies one block's face mask onto a set of others, and records what they were showing (§8.3).
     *
     * <p>Faces only — see {@link PaintUndo} for why the facade and the dye are not part of a copy.
     *
     * <p>Unloaded positions are skipped rather than loaded. Reading a block's state is what says what its
     * <em>default</em> mask is, and forcing a chunk in to answer that would make a cosmetic button the most
     * expensive thing in the mod on a large base — §10's rule is that nothing here is ever the reason a server
     * stalls. The count that comes back is what actually changed, so the screen can say so.
     *
     * @param targets packed positions to paint, which may include the source
     * @return how many blocks now show something different from what they did
     */
    public static int copy(ServerLevel level, ServerPlayer player, BlockPos source, LongSet targets) {
        NetworkGraphData data = NetworkGraphData.get(level);
        BlockState sourceState = level.getBlockState(source);
        int mask = data.faceMaskAt(source.asLong(), sourceState);
        Block kind = sourceState.getBlock();

        PaintUndo.Recorder undo = new PaintUndo.Recorder();
        int changed = 0;
        for (long packed : targets) {
            BlockPos pos = BlockPos.of(packed);
            if (pos.equals(source) || !level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() != kind) {
                // The set was gathered a moment ago and the world may have moved since. Cheap to re-check, and
                // the alternative is painting a face mask onto whatever was built in the gap.
                continue;
            }
            int before = data.faceMaskAt(packed, state);
            if (before == mask) {
                continue;
            }
            undo.record(packed, before);
            data.setFaceMask(level, pos, state, mask);
            changed++;
        }

        if (undo.overflowed()) {
            // This paint is too big to record, so there is nothing honest to offer — and leaving the previous
            // record in place would offer an undo that puts back the wrong paint.
            player.setData(VSAttachments.PAINT_UNDO.get(), PaintUndo.EMPTY);
        } else if (changed > 0) {
            // Only when something changed. A copy that found everything already matching must not wipe the
            // record of the copy before it: pressing the same button twice would otherwise cost you the undo.
            player.setData(VSAttachments.PAINT_UNDO.get(), undo.build());
        }
        if (changed > 0) {
            level.playSound(null, source, SoundEvents.DYE_USE, SoundSource.BLOCKS, 0.6F, 1.0F);
        }
        return changed;
    }

    /**
     * Puts back the faces the last copy changed (§8.3).
     *
     * <p>Positions whose block has changed since are skipped rather than painted — undoing onto a block that is
     * no longer the one that was painted would be a second mistake rather than a correction. The record is
     * cleared either way: an undo that half-worked is not one to offer twice.
     *
     * @return how many blocks were put back
     */
    public static int undo(ServerLevel level, ServerPlayer player) {
        PaintUndo record = player.getData(VSAttachments.PAINT_UNDO.get());
        if (record.isEmpty()) {
            return 0;
        }
        NetworkGraphData data = NetworkGraphData.get(level);
        int restored = 0;
        for (Long2IntMap.Entry entry : record.masks().long2IntEntrySet()) {
            BlockPos pos = BlockPos.of(entry.getLongKey());
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof NetworkNodeBlock)) {
                continue;
            }
            data.setFaceMask(level, pos, state, entry.getIntValue());
            restored++;
        }
        player.setData(VSAttachments.PAINT_UNDO.get(), PaintUndo.EMPTY);
        return restored;
    }

    /**
     * Takes everything off one block: the facade, the dye and the face edits (§8.3).
     *
     * <p><b>Not undoable, and it does not need to be.</b> The facade's donor block pops back out exactly as it
     * does for the sneak gesture, so nothing is lost — and an undo that put a facade back would have to charge
     * for the block it put back or duplicate it, which is the reason {@link PaintUndo} is faces-only.
     *
     * <p>The dye goes through {@code reseat} for the ordering reason that method spells out: under
     * {@code colorSegregation} a colour is wiring, and clearing one in the middle of a run has to be a real
     * merge rather than a cosmetic one.
     *
     * @return whether anything was actually taken off
     */
    public static boolean strip(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        NetworkGraphData data = NetworkGraphData.get(level);
        boolean changed = false;

        BlockState donor = data.facadeAt(pos.asLong());
        if (donor != null) {
            data.setFacade(level, pos, null);
            Painting.dropDonor(level, pos, donor);
            changed = true;
        }

        int mask = data.faceMaskAt(pos.asLong(), state);
        if (mask != FaceOverlay.defaultMask(state)) {
            data.setFaceMask(level, pos, state, FaceOverlay.defaultMask(state));
            changed = true;
        }

        if (state.hasProperty(NetworkNodeBlock.COLOR) && state.getValue(NetworkNodeBlock.COLOR) != TrimColor.NONE) {
            level.setBlock(pos, state.setValue(NetworkNodeBlock.COLOR, TrimColor.NONE), Block.UPDATE_ALL);
            data.reseat(pos, () -> data.setColor(pos, TrimColor.NONE));
            changed = true;
        }

        if (changed) {
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.6F, 0.9F);
        } else {
            player.sendSystemMessage(Component.translatable("hint.vstorage.paint_nothing_to_strip"), true);
        }
        return changed;
    }
}
