package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * What a terminal asks about its network's remote workstations (OVERVIEW §4.10).
 *
 * <p>Two requests under one id, because they are the same conversation: <b>list them</b> when the Workstations
 * view opens, and <b>open that one</b> when a row is clicked. Neither is answered from anything the client
 * knows — the list is built from the world and the open is re-checked against the network — so the payload
 * carries an intent and a position and nothing else.
 *
 * <p>Asked, never pushed. A station list is a look at the world (six block reads per Tool Link), so it happens
 * once when terminal side tabs become visible and when the player opens the Workstations view, rather than on
 * a tick or on every index change (§10).
 *
 * @param containerId the terminal this belongs to, so an answer for a closed screen is dropped
 * @param action      which of the two requests this is
 * @param station     the station to open, packed; ignored for {@link Action#LIST}
 */
public record StationActionPayload(int containerId, Action action, long station) implements CustomPacketPayload {

    public enum Action {
        LIST,
        OPEN
    }

    public static final Type<StationActionPayload> TYPE = new Type<>(VanillaStorage.id("station_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StationActionPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    StationActionPayload::containerId,
                    ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal),
                    StationActionPayload::action,
                    ByteBufCodecs.VAR_LONG,
                    StationActionPayload::station,
                    StationActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
