package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;
import vstorage.network.sync.FlowEntry;

/**
 * The routing decision, explained (OVERVIEW §6, tab 3), server to client.
 *
 * <p>Sent once per question. The entries carry the verdict per cluster and nothing the screen already knows, so
 * a fifty-cluster network's whole explanation is a few hundred bytes.
 *
 * @param containerId the hub menu this belongs to
 * @param resource    the item that was asked about, echoed so a late answer cannot be drawn under a new question
 * @param extract     which direction was asked about
 * @param amount      how much the explanation reasoned about, so the screen can say "a stack of 64 would…"
 * @param entries     one per cluster, winners first (see {@code RoutingExplainer})
 */
public record FlowResultPayload(
        int containerId, ItemResource resource, boolean extract, int amount, List<FlowEntry> entries)
        implements CustomPacketPayload {

    public static final Type<FlowResultPayload> TYPE = new Type<>(VanillaStorage.id("flow_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FlowResultPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    FlowResultPayload::containerId,
                    ItemResource.STREAM_CODEC,
                    FlowResultPayload::resource,
                    ByteBufCodecs.BOOL,
                    FlowResultPayload::extract,
                    ByteBufCodecs.VAR_INT,
                    FlowResultPayload::amount,
                    FlowEntry.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    FlowResultPayload::entries,
                    FlowResultPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
