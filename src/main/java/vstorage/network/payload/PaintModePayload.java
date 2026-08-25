package vstorage.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * "Turn the wheel on the brush I am holding" (OVERVIEW §8.3).
 *
 * <p>A direction, never a mode. The client says which way the wheel went and the server works out what that
 * lands on, so a client cannot hand itself a mode the enum does not have — and a scroll that crosses with
 * another one cannot end with the two sides disagreeing about where the wheel stopped, because both are
 * applying the same increment to the same stored value.
 *
 * <p>The server still checks the main hand actually holds a brush. The packet names a gesture, never an item.
 *
 * @param step which way the wheel went; only its sign is read
 */
public record PaintModePayload(int step) implements CustomPacketPayload {
    public static final Type<PaintModePayload> TYPE = new Type<>(VanillaStorage.id("paint_mode"));

    public static final StreamCodec<ByteBuf, PaintModePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PaintModePayload::step, PaintModePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
