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
 * The answer to {@link NetworkItemQueryPayload}: everything the network holds, once (OVERVIEW §6, §10).
 *
 * <p><b>A whole list, never a delta.</b> The terminal's protocol is a snapshot followed by differences because
 * its list is live for as long as the screen is; a picker's list is read at the moment it opens and acted on by
 * clicking one row, so a stale count in it is a cosmetic wrong number rather than a wrong operation — the
 * insert or extract that follows is planned server-side against the real index either way. Keeping this
 * stateless means no per-menu bookkeeping to invalidate and nothing to get stranded: there is no such thing as
 * a picker that has missed a delta.
 *
 * <p><b>The status rides along so an empty list can say why it is empty.</b> Exactly {@link
 * TerminalSyncPayload}'s reasoning, and for a stronger reason here: a picker inside the Hub could otherwise
 * show "nothing on this network" for a network whose hub was just broken, which is the one message guaranteed
 * to send somebody looking for the wrong bug.
 *
 * <p>No cap on the row count, deliberately. It is the same list a terminal already sends in one packet on every
 * screen it opens, so a network big enough to make this packet a problem has a much bigger problem one keypress
 * away; a truncated list, by contrast, would be a picker that quietly cannot find an item the network holds.
 *
 * @param containerId the menu that asked
 * @param status      the network's status, for the empty states (§7)
 * @param entries     every row, unordered and unfiltered — sorting and search are the client's job (§10)
 */
public record NetworkItemListPayload(int containerId, NetworkStatus status, List<NetworkItemEntry> entries)
        implements CustomPacketPayload {

    public static final Type<NetworkItemListPayload> TYPE = new Type<>(VanillaStorage.id("network_item_list"));

    public static final StreamCodec<RegistryFriendlyByteBuf, NetworkItemListPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    NetworkItemListPayload::containerId,
                    ByteBufCodecs.idMapper(id -> NetworkStatus.values()[id], NetworkStatus::ordinal),
                    NetworkItemListPayload::status,
                    NetworkItemEntry.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    NetworkItemListPayload::entries,
                    NetworkItemListPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
