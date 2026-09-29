package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * "Keep this stack" or "stop keeping it", client to server (OVERVIEW §7).
 *
 * <p>A slot rather than an item, because the thing being kept is now the stack in that slot and not its type —
 * see {@code VSDataComponents#KEPT} for the bug that changed it. The pin gesture used to ride on
 * {@link KeepListPayload}, and could, because a type pin was a field of the player's list; a mark is a change to
 * an item in the player's inventory, so the server has to find that item itself.
 *
 * <p>Its own payload rather than another {@code TerminalActionPayload} action, because that record's fields
 * are a resource and an amount, and carrying a slot index in {@code amount} would be a field that means two
 * things depending on a third.
 *
 * <p>Nothing here is trusted: the server re-checks that the slot exists in the open menu, that it shows the
 * player's own inventory, and that it holds something. The client asks; the menu decides.
 *
 * @param containerId the terminal menu this belongs to
 * @param slot        the menu slot index clicked, as {@code Slot#index}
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
