package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;

/**
 * "Reserve this much of this item on this network", client to server (OVERVIEW §5.3, §6 tab 4).
 *
 * <p>An amount of zero removes the reserve rather than storing a floor of nothing, so the table has one
 * representation for "no opinion" and the screen's delete button is the same message as its edit button.
 *
 * @param containerId the hub menu this belongs to
 * @param resource    the item to reserve
 * @param amount      the floor; zero or less clears it
 */
public record SetReservePayload(int containerId, ItemResource resource, int amount)
        implements CustomPacketPayload {

    public static final Type<SetReservePayload> TYPE = new Type<>(VanillaStorage.id("set_reserve"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetReservePayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    SetReservePayload::containerId,
                    ItemResource.STREAM_CODEC,
                    SetReservePayload::resource,
                    ByteBufCodecs.VAR_INT,
                    SetReservePayload::amount,
                    SetReservePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
