package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * Toggles a player-owned inventory-slot reservation (OVERVIEW §7).
 *
 * <p>The server checks the actual open terminal/backpack, slot bounds and player-inventory ownership. Empty
 * slots are valid reservations for supplies that have run out. The reply is KeepListPayload, not item data:
 * locking a firework must leave its components identical to the backpack's refill filter.
 *
 * @param containerId the open terminal or backpack menu
 * @param slot the clicked menu slot index; converted to a player-inventory position by the server
 */
public record KeepMarkPayload(int containerId, int slot) implements CustomPacketPayload {

    public static final Type<KeepMarkPayload> TYPE = new Type<>(VanillaStorage.id("keep_mark"));

    public static final StreamCodec<RegistryFriendlyByteBuf, KeepMarkPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    KeepMarkPayload::containerId,
                    ByteBufCodecs.VAR_INT,
                    KeepMarkPayload::slot,
                    KeepMarkPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
