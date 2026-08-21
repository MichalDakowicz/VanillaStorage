package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.sync.ClusterInfo;
import vstorage.network.sync.GroupInfo;
import vstorage.network.sync.NetworkDiagnostics;
import vstorage.network.sync.NetworkItemEntry;

/**
 * Everything the Hub screen draws, server to client (OVERVIEW §6).
 *
 * <p>Sent whole rather than as deltas, and only when the screen is open or something it shows changed. A hub
 * screen is a configuration surface, not a live feed: a player is reading a ladder and dragging rows, and a few
 * kilobytes on open plus a resend when the graph changes is cheaper to be correct about than an incremental
 * protocol for a screen nobody keeps open for hours.
 *
 * <p>The trim list is what makes tab 1 a <em>map</em> rather than a diagram: the wiring is drawn from real
 * positions, so the picture on screen has the shape of the thing you built. It is capped — a network can hold
 * unlimited trims (§3.3) and a screen cannot usefully draw a hundred thousand dots — and {@code trimsTruncated}
 * says so out loud rather than quietly drawing half a network as if it were the whole one.
 *
 * @param containerId     the menu this belongs to
 * @param hubPos          the hub's position, the map's centre and the key for the reserve table (§5.3)
 * @param clusters        every cluster on the network, for tabs 1 and 2
 * @param reserves        the network's reserve table, for tab 4
 * @param groups          the named Cluster Groups, for tab 5
 * @param trims           trim and access-block positions, for the map's wiring
 * @param trimsTruncated  whether {@code trims} was cut short by the cap
 * @param diagnostics     the measured cost and health figures tab 6 draws (§6, §10), so a laggy setup is
 *                        diagnosable in the UI rather than a mystery
 * @param status          whether the network is active, hubless or conflicted — the screen opens either way
 *                        now, so it has to be able to say which (§3.3)
 */
public record HubSyncPayload(
        int containerId,
        long hubPos,
        List<ClusterInfo> clusters,
        List<NetworkItemEntry> reserves,
        List<GroupInfo> groups,
        List<Long> trims,
        boolean trimsTruncated,
        NetworkDiagnostics diagnostics,
        NetworkStatus status)
        implements CustomPacketPayload {

    /** How many wiring positions the map will draw. Beyond this the picture stops being readable anyway. */
    public static final int MAX_TRIMS = 4096;

    public static final Type<HubSyncPayload> TYPE = new Type<>(VanillaStorage.id("hub_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HubSyncPayload> STREAM_CODEC =
            StreamCodec.of(HubSyncPayload::write, HubSyncPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, HubSyncPayload payload) {
        buffer.writeVarInt(payload.containerId);
        buffer.writeLong(payload.hubPos);
        ClusterInfo.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, payload.clusters);
        NetworkItemEntry.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, payload.reserves);
        GroupInfo.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, payload.groups);
        buffer.writeVarInt(payload.trims.size());
        for (long trim : payload.trims) {
            buffer.writeLong(trim);
        }
        buffer.writeBoolean(payload.trimsTruncated);
        NetworkDiagnostics.STREAM_CODEC.encode(buffer, payload.diagnostics);
        buffer.writeVarInt(payload.status.ordinal());
    }

    private static HubSyncPayload read(RegistryFriendlyByteBuf buffer) {
        int containerId = buffer.readVarInt();
        long hubPos = buffer.readLong();
        List<ClusterInfo> clusters = ClusterInfo.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer);
        List<NetworkItemEntry> reserves = NetworkItemEntry.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer);
        List<GroupInfo> groups = GroupInfo.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer);
        int trimCount = Math.min(buffer.readVarInt(), MAX_TRIMS);
        List<Long> trims = new java.util.ArrayList<>(trimCount);
        for (int i = 0; i < trimCount; i++) {
            trims.add(buffer.readLong());
        }
        return new HubSyncPayload(
                containerId,
                hubPos,
                clusters,
                reserves,
                groups,
                trims,
                buffer.readBoolean(),
                NetworkDiagnostics.STREAM_CODEC.decode(buffer),
                readStatus(buffer));
    }

    /** An unknown status from a mismatched build reads as inert rather than throwing. */
    private static NetworkStatus readStatus(RegistryFriendlyByteBuf buffer) {
        int ordinal = buffer.readVarInt();
        NetworkStatus[] values = NetworkStatus.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : NetworkStatus.INERT;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
