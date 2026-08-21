package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.sync.NetworkItemEntry;

/**
 * The terminal's view of the network, server to client (OVERVIEW §10, §7).
 *
 * <p>The whole of the sync protocol, in one packet shape used two ways:
 *
 * <ul>
 *   <li><b>A full snapshot</b> when a terminal opens — the client has nothing, so it gets everything once.</li>
 *   <li><b>Deltas afterwards</b>, and only while the screen is open, and only when the index actually changed.
 *       A network where nothing moved sends nothing at all, however many terminals are open on it.</li>
 * </ul>
 *
 * <p>Sorting, filtering and searching all happen on the client against this list (§10), which is why the server
 * never sends an ordered or filtered view: typing in the search box has to stay instant regardless of what the
 * server tick is doing, and it cannot do that if every keystroke is a round trip.
 *
 * @param containerId the menu this belongs to; a stale packet for a closed screen is dropped rather than
 *                    applied to whatever the player opened next
 * @param full        whether to replace the client's list or merge into it
 * @param status      the network's status, so an empty list can say <em>why</em> it is empty (§7's empty states)
 * @param entries     rows to set; a count of zero removes a row
 * @param canCraft    whether the network has an Artisan Bench, which is what puts a Craft button on the
 *                    terminal (§4.6). It rides here rather than in its own packet because it is a fact about
 *                    the network like {@code status} is, and it changes at the same moments
 * @param hasStations whether the network carries any Tool Link, which is what puts the Workstations button on
 *                    the terminal (§4.10). Read straight out of the graph, never from the world: whether a
 *                    given Tool Link has adopted anything is a question for the list itself, and answering it
 *                    here would mean six block reads per Tool Link on every delta the network sends
 */
public record TerminalSyncPayload(
        int containerId,
        boolean full,
        NetworkStatus status,
        List<NetworkItemEntry> entries,
        boolean canCraft,
        boolean hasStations)
        implements CustomPacketPayload {

    public static final Type<TerminalSyncPayload> TYPE = new Type<>(VanillaStorage.id("terminal_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    TerminalSyncPayload::containerId,
                    ByteBufCodecs.BOOL,
                    TerminalSyncPayload::full,
                    ByteBufCodecs.idMapper(
                            id -> NetworkStatus.values()[id], NetworkStatus::ordinal),
                    TerminalSyncPayload::status,
                    NetworkItemEntry.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    TerminalSyncPayload::entries,
                    ByteBufCodecs.BOOL,
                    TerminalSyncPayload::canCraft,
                    ByteBufCodecs.BOOL,
                    TerminalSyncPayload::hasStations,
                    TerminalSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
