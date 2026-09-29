package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * How much experience the Tool Link behind an open remote station is holding (OVERVIEW §4.10).
 *
 * <p>Sent when a station is opened remotely, whenever its bank changes while the screen is up, and after a
 * claim. It carries no container id, and cannot: the screen it decorates is a <em>vanilla</em> station's screen,
 * built by whichever mod or version owns that block, and nothing of ours is in it to key on. The client holds
 * the number until the screen closes.
 *
 * @param points   experience banked, in points rather than levels — a bank of 1,395 is levels 0 to 30
 * @param full     whether the bank has reached the configured cap, which is a different sentence on screen:
 *                 §4.10 promises "XP bank full — claim it first" rather than a number quietly stopping
 * @param active   false clears a previous station's claim button when switching to a station without XP
 */
public record StationBankPayload(int points, boolean full, boolean active) implements CustomPacketPayload {

    public static final Type<StationBankPayload> TYPE = new Type<>(VanillaStorage.id("station_bank"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StationBankPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    StationBankPayload::points,
                    ByteBufCodecs.BOOL,
                    StationBankPayload::full,
                    ByteBufCodecs.BOOL,
                    StationBankPayload::active,
                    StationBankPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
