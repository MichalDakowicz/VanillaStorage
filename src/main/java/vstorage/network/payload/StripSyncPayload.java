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
 * The backpack strip's view of the network, server to client (OVERVIEW §9.1, §10).
 *
 * <p><b>Whole lists, not deltas, and that is a deliberate difference from {@link TerminalSyncPayload}.</b> A
 * terminal's delta stream lives inside {@code TerminalMenu} and is driven by that menu's per-tick
 * {@code broadcastChanges}; the strip has no menu of ours to be driven from, because the open menu belongs to
 * Sophisticated. Rebuilding that bookkeeping in a second place to save a packet every few seconds would be two
 * implementations of the protocol to keep in step, and the protocol is the part of this mod that has cost the
 * most to get right.
 *
 * <p>What keeps that honest against §10 is the revision, not the packet size: the client polls with the version
 * it already has, and a server whose index has not moved answers with <em>nothing at all</em>. A strip open
 * beside an idle network costs one comparison of a long every couple of seconds, which is the same bound the
 * terminal's early-out has.
 *
 * <p><b>A refusal is a payload too.</b> §9.1 promises the strip greys out with the reason when the network is
 * out of reach, so "you cannot see the network" travels as a message rather than as an absence — an absence is
 * indistinguishable from a dropped packet, and the player is owed the difference between "walk closer" and
 * "build a Resonator".
 *
 * @param connected whether the strip may act at all. When false the list is empty and {@code reasonKey} says why
 * @param reasonKey the translation key for the refusal, or empty when connected
 * @param status    the network's own status, so an empty list can say whether the network is inert or just empty
 * @param revision  the index version this list was built from; the client sends it back on its next poll
 * @param entries   the whole list, unordered and unfiltered — sorting and search are the client's (§10)
 * @param canCraft  whether a linked, enabled Artisan Bench makes the normal Craft mode available
 */
public record StripSyncPayload(
        boolean connected,
        String reasonKey,
        NetworkStatus status,
        long revision,
        List<NetworkItemEntry> entries,
        boolean canCraft)
        implements CustomPacketPayload {

    public static final Type<StripSyncPayload> TYPE = new Type<>(VanillaStorage.id("strip_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StripSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BOOL,
                    StripSyncPayload::connected,
                    ByteBufCodecs.STRING_UTF8,
                    StripSyncPayload::reasonKey,
                    ByteBufCodecs.idMapper(id -> NetworkStatus.values()[id], NetworkStatus::ordinal),
                    StripSyncPayload::status,
                    ByteBufCodecs.VAR_LONG,
                    StripSyncPayload::revision,
                    NetworkItemEntry.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    StripSyncPayload::entries,
                    ByteBufCodecs.BOOL,
                    StripSyncPayload::canCraft,
                    StripSyncPayload::new);

    public StripSyncPayload(boolean connected, String reasonKey, NetworkStatus status, long revision,
            List<NetworkItemEntry> entries) {
        this(connected, reasonKey, status, revision, entries, false);
    }

    /** A refusal: no list, one sentence, and the reach state that produced it. */
    public static StripSyncPayload refused(String reasonKey) {
        return new StripSyncPayload(false, reasonKey, NetworkStatus.INERT, Long.MIN_VALUE, List.of());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
