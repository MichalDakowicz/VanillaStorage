package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/** A native workstation button, authenticated against the host menu and its selected Tool Link. */
public record StationInlineButtonPayload(int containerId, long stationPos, int button) implements CustomPacketPayload {
    public static final Type<StationInlineButtonPayload> TYPE = new Type<>(VanillaStorage.id("station_inline_button"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StationInlineButtonPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, StationInlineButtonPayload::containerId,
                    ByteBufCodecs.VAR_LONG, StationInlineButtonPayload::stationPos,
                    ByteBufCodecs.VAR_INT, StationInlineButtonPayload::button, StationInlineButtonPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
