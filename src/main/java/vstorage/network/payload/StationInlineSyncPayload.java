package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import vstorage.VanillaStorage;

/** State of a vanilla workstation page inside the still-open terminal menu. */
public record StationInlineSyncPayload(
        int containerId, long stationPos, String menuType, String title,
        List<ItemStack> slots, List<Integer> data)
        implements CustomPacketPayload {
    public static final Type<StationInlineSyncPayload> TYPE =
            new Type<>(VanillaStorage.id("station_inline_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StationInlineSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, StationInlineSyncPayload::containerId,
                    ByteBufCodecs.VAR_LONG, StationInlineSyncPayload::stationPos,
                    ByteBufCodecs.STRING_UTF8, StationInlineSyncPayload::menuType,
                    ByteBufCodecs.STRING_UTF8, StationInlineSyncPayload::title,
                    ItemStack.OPTIONAL_LIST_STREAM_CODEC, StationInlineSyncPayload::slots,
                    ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), StationInlineSyncPayload::data,
                    StationInlineSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
