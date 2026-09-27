package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.sync.NetworkItemEntry;
import vstorage.network.sync.StationEntry;

/** Network items and Tool Link tabs while a station's own menu is open. */
public record StationPanelSyncPayload(
        int containerId, long stationPos, long revision, NetworkStatus status,
        List<NetworkItemEntry> entries, List<StationEntry> stations)
        implements CustomPacketPayload {

    public static final Type<StationPanelSyncPayload> TYPE = new Type<>(VanillaStorage.id("station_panel_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StationPanelSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, StationPanelSyncPayload::containerId,
                    ByteBufCodecs.VAR_LONG, StationPanelSyncPayload::stationPos,
                    ByteBufCodecs.VAR_LONG, StationPanelSyncPayload::revision,
                    ByteBufCodecs.idMapper(id -> NetworkStatus.values()[id], NetworkStatus::ordinal),
                    StationPanelSyncPayload::status,
                    NetworkItemEntry.STREAM_CODEC.apply(ByteBufCodecs.list()), StationPanelSyncPayload::entries,
                    StationEntry.STREAM_CODEC.apply(ByteBufCodecs.list()), StationPanelSyncPayload::stations,
                    StationPanelSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
