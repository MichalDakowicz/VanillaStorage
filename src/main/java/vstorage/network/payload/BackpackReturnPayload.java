package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/** The server has a return context for this terminal; show its backpack button (OVERVIEW §9.1). */
public record BackpackReturnPayload(int containerId) implements CustomPacketPayload {
    public static final Type<BackpackReturnPayload> TYPE = new Type<>(VanillaStorage.id("backpack_return"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BackpackReturnPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, BackpackReturnPayload::containerId, BackpackReturnPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
