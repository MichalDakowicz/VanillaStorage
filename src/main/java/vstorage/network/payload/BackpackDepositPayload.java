package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/** A deliberate player-slot deposit from the backpack terminal (OVERVIEW §9.1). */
public record BackpackDepositPayload(int containerId, int slot) implements CustomPacketPayload {
    public static final Type<BackpackDepositPayload> TYPE = new Type<>(VanillaStorage.id("backpack_deposit"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BackpackDepositPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, BackpackDepositPayload::containerId,
                    ByteBufCodecs.VAR_INT, BackpackDepositPayload::slot, BackpackDepositPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
