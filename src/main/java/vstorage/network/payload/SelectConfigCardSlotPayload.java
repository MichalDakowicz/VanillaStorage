package vstorage.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * "Make this Config Card slot active" (OVERVIEW §4.7).
 *
 * <p>The hand is part of the request because a player can use a card from either hand. The server still checks
 * that exact hand contains a card and that the slot is real; the packet names a preference, never an inventory
 * stack or its settings.
 *
 * @param offHand whether the card is in the offhand rather than the main hand
 * @param selected the zero-based slot to make active
 */
public record SelectConfigCardSlotPayload(boolean offHand, int selected) implements CustomPacketPayload {
    public static final Type<SelectConfigCardSlotPayload> TYPE =
            new Type<>(VanillaStorage.id("select_config_card_slot"));

    public static final StreamCodec<ByteBuf, SelectConfigCardSlotPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            SelectConfigCardSlotPayload::offHand,
            ByteBufCodecs.VAR_INT,
            SelectConfigCardSlotPayload::selected,
            SelectConfigCardSlotPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
