package vstorage.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/** A hotkey gesture, never a client-supplied link or inventory identity. Server discovers the owned source. */
public record OpenTerminalPayload(boolean backpack) implements CustomPacketPayload {
    public static final Type<OpenTerminalPayload> TYPE = new Type<>(VanillaStorage.id("open_terminal"));
    public static final StreamCodec<ByteBuf, OpenTerminalPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, OpenTerminalPayload::backpack, OpenTerminalPayload::new);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
