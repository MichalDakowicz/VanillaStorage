package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;
import vstorage.network.sync.StationEntry;

/**
 * The answer to {@link StationActionPayload.Action#LIST}: every Tool Link on the network (OVERVIEW §4.10).
 *
 * <p>Sent whole rather than as deltas, and the difference from the item list is deliberate — the same split the
 * Hub screen makes. An item list is a live view of a moving thing; a station list is a short answer to a question
 * a player just asked, and a network gaining a Tool Link while the view is open is not a thing worth a protocol.
 * Re-opening the view re-asks.
 *
 * @param containerId the terminal that asked
 * @param stations    the rows, ordered by Tool Link position so the list keeps its shape between askings
 */
public record StationListPayload(int containerId, List<StationEntry> stations) implements CustomPacketPayload {

    public static final Type<StationListPayload> TYPE = new Type<>(VanillaStorage.id("station_list"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StationListPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    StationListPayload::containerId,
                    StationEntry.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    StationListPayload::stations,
                    StationListPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
