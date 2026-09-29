package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/** Anvil text for an embedded vanilla anvil; vanilla rename packet targets active TerminalMenu. */
public record StationInlineRenamePayload(int containerId, long stationPos, String name)
        implements CustomPacketPayload {
    public static final Type<StationInlineRenamePayload> TYPE =
            new Type<>(VanillaStorage.id("station_inline_rename"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StationInlineRenamePayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, StationInlineRenamePayload::containerId,
                    ByteBufCodecs.VAR_LONG, StationInlineRenamePayload::stationPos,
                    ByteBufCodecs.STRING_UTF8, StationInlineRenamePayload::name,
                    StationInlineRenamePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
