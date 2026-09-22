package vstorage.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * Everything the face screen asks the server to do (OVERVIEW §8.3).
 *
 * <p>One payload for six requests rather than six payloads, because they share their whole validation — the
 * position has to be one of ours, in reach, in the player's own level, and the player has to be holding a brush.
 * Six copies of that check is six places for one of them to be forgotten.
 *
 * <p><b>There is no open-menu check here, because there is no menu.</b> The face screen owns no slots, so it is
 * a plain {@code Screen} rather than an {@code AbstractContainerMenu}, and a container id could not be part of
 * this the way it is for every other client-to-server message in the mod. The reach check plus "you are holding
 * the tool this is about" is the equivalent seam: a packet from a client with no screen open can do exactly what
 * that client could have done by right-clicking the block, and nothing more.
 *
 * @param pos    the block the screen was opened on
 * @param action which of the six requests this is
 * @param mask   the six face bits, read only by {@link Action#SET_MASK}
 */
public record PaintActionPayload(BlockPos pos, Action action, int mask) implements CustomPacketPayload {

    /** The six things the face screen can ask for. */
    public enum Action {
        /** Replace this block's face mask outright. The screen sends the whole set, never a toggle. */
        SET_MASK,

        /**
         * Arm "copy this block onto the next one I click".
         *
         * <p>Armed on the brush rather than on the server, so the state is visible in the tooltip — see
         * {@code VSDataComponents.PAINT_COPY_SOURCE}.
         */
        COPY_NEXT,

        /** Copy onto every block of the same kind reachable through touching blocks of that kind. */
        COPY_TOUCHING,

        /** Copy onto every block of the same kind on this network (§6). */
        COPY_NETWORK,

        /** Take the facade, the dye and the face edits off this one block. */
        STRIP,

        /** Put back whatever the last copy or strip on this brush changed. */
        UNDO;

        private static final Action[] VALUES = values();

        static Action byOrdinal(int ordinal) {
            // Clamped rather than throwing: this arrives from a client, and a bad ordinal should be a request
            // that does nothing rather than an exception on the network thread.
            return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : SET_MASK;
        }
    }

    public static final Type<PaintActionPayload> TYPE = new Type<>(VanillaStorage.id("paint_action"));

    public static final StreamCodec<ByteBuf, PaintActionPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC,
            PaintActionPayload::pos,
            ByteBufCodecs.idMapper(Action::byOrdinal, Action::ordinal),
            PaintActionPayload::action,
            ByteBufCodecs.VAR_INT,
            PaintActionPayload::mask,
            PaintActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
