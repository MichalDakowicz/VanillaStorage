package vstorage.network.sync;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import vstorage.routing.FlowVerdict;

/**
 * One cluster's part in a routing decision, for the Flow tab (OVERVIEW §6, tab 3).
 *
 * <p>Deliberately thin: the screen already has a {@link ClusterInfo} for every cluster on the network, so the
 * name, the fill and the container count are all in hand. What it does not have — and cannot work out, because
 * the decision is the server's — is which clusters won and why the others did not.
 *
 * @param clusterKey the cluster's Storage Link position, its identity everywhere in the mod
 * @param verdict    what the routing rules decided about this cluster
 * @param amount     how much this cluster would take or give, zero for anything that did not win
 * @param priority   the insert or extract priority the decision used, whichever direction was asked about
 */
public record FlowEntry(long clusterKey, FlowVerdict verdict, int amount, int priority) {

    public static final StreamCodec<RegistryFriendlyByteBuf, FlowEntry> STREAM_CODEC =
            StreamCodec.of(FlowEntry::write, FlowEntry::read);

    private static void write(RegistryFriendlyByteBuf buffer, FlowEntry entry) {
        buffer.writeLong(entry.clusterKey);
        buffer.writeVarInt(entry.verdict.ordinal());
        buffer.writeVarInt(entry.amount);
        buffer.writeVarInt(entry.priority);
    }

    private static FlowEntry read(RegistryFriendlyByteBuf buffer) {
        long clusterKey = buffer.readLong();
        int ordinal = buffer.readVarInt();
        FlowVerdict[] verdicts = FlowVerdict.values();
        return new FlowEntry(
                clusterKey,
                // A verdict this client does not know about reads as "eligible" rather than throwing: a
                // mismatched build should draw a slightly vaguer explanation, not disconnect the player.
                ordinal >= 0 && ordinal < verdicts.length ? verdicts[ordinal] : FlowVerdict.ELIGIBLE,
                buffer.readVarInt(),
                buffer.readVarInt());
    }
}
