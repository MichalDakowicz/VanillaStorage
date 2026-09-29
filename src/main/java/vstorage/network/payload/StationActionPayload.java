package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * What a terminal asks about its network's remote workstations (OVERVIEW §4.10).
 *
 * <p>List linked workstations, open one as a page, or return to the crafting page. The list and open are
 * checked against the current network on the server.
 *
 * <p>Asked, never pushed. A station list is a look at the world (six block reads per Tool Link), so it happens
 * once when terminal side tabs become visible and when the player opens the Workstations view, rather than on
 * a tick or on every index change (§10).
 *
 * @param containerId the terminal this belongs to, so an answer for a closed screen is dropped
 * @param action      which request this is
 * @param station     the station to open, packed; ignored for {@link Action#LIST}
 */
public record StationActionPayload(int containerId, Action action, long station) implements CustomPacketPayload {

    public enum Action {
        LIST,
        OPEN,
        CRAFTING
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
