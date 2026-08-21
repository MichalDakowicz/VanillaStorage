package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * "Give me the experience this station has banked" (OVERVIEW §4.10).
 *
 * <p><b>It names nothing, on purpose.</b> Which Tool Link is meant is the one the player has open, which the
 * server already knows and the client cannot lie about — so there is no position on the wire and no way to claim
 * somebody else's bank by editing a packet. That is the same reasoning the terminal's own actions follow: the
 * client sends an intent, the server decides what it applies to.
 */
public record StationClaimPayload() implements CustomPacketPayload {

    public static final Type<StationClaimPayload> TYPE = new Type<>(VanillaStorage.id("station_claim"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StationClaimPayload> STREAM_CODEC =
            StreamCodec.unit(new StationClaimPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
