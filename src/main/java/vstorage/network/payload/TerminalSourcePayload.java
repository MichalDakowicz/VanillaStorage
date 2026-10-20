package vstorage.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/** Server-owned source slot, mirrored to the client so prediction also keeps the hotkey terminal in place. */
public record TerminalSourcePayload(int containerId, int inventorySlot) implements CustomPacketPayload {
    public static final Type<TerminalSourcePayload> TYPE = new Type<>(VanillaStorage.id("terminal_source"));
    public static final StreamCodec<ByteBuf, TerminalSourcePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TerminalSourcePayload::containerId,
            ByteBufCodecs.VAR_INT, TerminalSourcePayload::inventorySlot, TerminalSourcePayload::new);
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
