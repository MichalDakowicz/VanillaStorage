package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;

/**
 * "Where would this go?" — the Flow tab's question, client to server (OVERVIEW §6, tab 3).
 *
 * <p>Asked on a click, never on a timer: the answer is a simulation of the whole routing decision, which is
 * cheap once and would be silly every tick (§10). An empty resource clears the tab rather than asking about
 * nothing.
 *
 * @param containerId the hub menu this belongs to
 * @param resource    the item to explain the routing of
 * @param extract     false asks where it would be stored, true asks where it would come from
 * @param amount      how many to reason about. The clicked stack's count, because "where would this go" is a
 *                    question about the items in your hand — the tab used to assume a full stack and then
 *                    answer about sixty-four ingots you did not have. Clamped server-side
 */
public record FlowQueryPayload(int containerId, ItemResource resource, boolean extract, int amount)
        implements CustomPacketPayload {

    public static final Type<FlowQueryPayload> TYPE = new Type<>(VanillaStorage.id("flow_query"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FlowQueryPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    FlowQueryPayload::containerId,
                    ItemResource.STREAM_CODEC,
                    FlowQueryPayload::resource,
                    ByteBufCodecs.BOOL,
                    FlowQueryPayload::extract,
                    ByteBufCodecs.VAR_INT,
                    FlowQueryPayload::amount,
                    FlowQueryPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
