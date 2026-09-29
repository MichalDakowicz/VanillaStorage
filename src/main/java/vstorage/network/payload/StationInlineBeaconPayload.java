package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/** Beacon powers chosen inside the terminal page; indexes refer to vanilla BEACON_EFFECTS order. */
public record StationInlineBeaconPayload(int containerId, long stationPos, int primary, int secondary)
        implements CustomPacketPayload {
    public static final Type<StationInlineBeaconPayload> TYPE =
            new Type<>(VanillaStorage.id("station_inline_beacon"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StationInlineBeaconPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, StationInlineBeaconPayload::containerId,
                    ByteBufCodecs.VAR_LONG, StationInlineBeaconPayload::stationPos,
                    ByteBufCodecs.VAR_INT, StationInlineBeaconPayload::primary,
                    ByteBufCodecs.VAR_INT, StationInlineBeaconPayload::secondary,
                    StationInlineBeaconPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
