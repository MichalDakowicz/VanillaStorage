package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.inventory.ContainerInput;
import vstorage.VanillaStorage;

/** Click in embedded workstation's slot coordinate space. */
public record StationInlineClickPayload(int containerId, long stationPos, int slot, int button, ContainerInput input)
        implements CustomPacketPayload {
    public static final Type<StationInlineClickPayload> TYPE =
            new Type<>(VanillaStorage.id("station_inline_click"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StationInlineClickPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, StationInlineClickPayload::containerId,
                    ByteBufCodecs.VAR_LONG, StationInlineClickPayload::stationPos,
                    ByteBufCodecs.VAR_INT, StationInlineClickPayload::slot,
                    ByteBufCodecs.VAR_INT, StationInlineClickPayload::button,
                    ByteBufCodecs.idMapper(id -> ContainerInput.values()[id], ContainerInput::ordinal),
                    StationInlineClickPayload::input,
                    StationInlineClickPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
