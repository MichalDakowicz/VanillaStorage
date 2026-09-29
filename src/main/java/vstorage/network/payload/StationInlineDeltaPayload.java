package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import vstorage.VanillaStorage;

/** One changed embedded station slot or data value. Negative indexes mean absent. */
public record StationInlineDeltaPayload(
        int containerId, long stationPos, int slot, ItemStack stack, int dataId, int value)
        implements CustomPacketPayload {
    public static final Type<StationInlineDeltaPayload> TYPE =
            new Type<>(VanillaStorage.id("station_inline_delta"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StationInlineDeltaPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, StationInlineDeltaPayload::containerId,
                    ByteBufCodecs.VAR_LONG, StationInlineDeltaPayload::stationPos,
                    ByteBufCodecs.VAR_INT, StationInlineDeltaPayload::slot,
                    ItemStack.OPTIONAL_STREAM_CODEC, StationInlineDeltaPayload::stack,
                    ByteBufCodecs.VAR_INT, StationInlineDeltaPayload::dataId,
                    ByteBufCodecs.VAR_INT, StationInlineDeltaPayload::value,
                    StationInlineDeltaPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
