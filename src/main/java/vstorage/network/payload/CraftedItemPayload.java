package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;

/** A job produced its requested output; the open terminal may promote it until close (OVERVIEW §4.6). */
public record CraftedItemPayload(int containerId, ItemResource resource) implements CustomPacketPayload {
    public static final Type<CraftedItemPayload> TYPE = new Type<>(VanillaStorage.id("crafted_item"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CraftedItemPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CraftedItemPayload::containerId,
            ItemResource.STREAM_CODEC, CraftedItemPayload::resource, CraftedItemPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
