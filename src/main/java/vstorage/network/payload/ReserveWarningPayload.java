package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;

/**
 * "That withdrawal would break your reserve — still want it?", server to client (OVERVIEW §5.3).
 *
 * <p>The refusal is server-side and the confirmation is a re-send, not a client-side decision. That ordering
 * matters: it means a modified client cannot skip the check by not showing the dialog, and it means the numbers
 * in the dialog are the ones the server just measured rather than a client's possibly stale idea of the
 * network's contents.
 *
 * @param containerId the menu that asked
 * @param resource    the item in question
 * @param amount      how much was requested
 * @param reserve     the floor the player set
 * @param wouldLeave  what the network would hold afterwards, which is the number that makes the warning read
 *                    as a sentence rather than as an error
 */
public record ReserveWarningPayload(
        int containerId, ItemResource resource, int amount, int reserve, long wouldLeave)
        implements CustomPacketPayload {

    public static final Type<ReserveWarningPayload> TYPE = new Type<>(VanillaStorage.id("reserve_warning"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ReserveWarningPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    ReserveWarningPayload::containerId,
                    ItemResource.STREAM_CODEC,
                    ReserveWarningPayload::resource,
                    ByteBufCodecs.VAR_INT,
                    ReserveWarningPayload::amount,
                    ByteBufCodecs.VAR_INT,
                    ReserveWarningPayload::reserve,
                    ByteBufCodecs.VAR_LONG,
                    ReserveWarningPayload::wouldLeave,
                    ReserveWarningPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
