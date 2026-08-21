package vstorage.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * "Cycle the frame material of the block I am looking at" (OVERVIEW §8).
 *
 * <p>Sent when a player sneak-scrolls at one of our blocks. The client only ever asks; which variant results is
 * decided on the server from the block's current state, so a client cannot name a variant it should not have.
 *
 * @param pos   the block being retextured
 * @param steps how far to move along the variant list, signed, so scrolling back really goes back
 */
public record CycleVariantPayload(BlockPos pos, int steps) implements CustomPacketPayload {
    public static final Type<CycleVariantPayload> TYPE = new Type<>(VanillaStorage.id("cycle_variant"));

    public static final StreamCodec<ByteBuf, CycleVariantPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC,
            CycleVariantPayload::pos,
            ByteBufCodecs.VAR_INT,
            CycleVariantPayload::steps,
            CycleVariantPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
