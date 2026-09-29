package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;

/** A request from the terminal pane beside an open Tool Link workstation. */
public record StationPanelActionPayload(
        int containerId, Action action, ItemResource resource, int amount, long targetOrRevision, boolean confirmed)
        implements CustomPacketPayload {

    public enum Action {
        REFRESH, WITHDRAW, DEPOSIT_CARRIED, DEPOSIT_PLAYER, RETURN, SWITCH
    }

    public static final Type<StationPanelActionPayload> TYPE = new Type<>(VanillaStorage.id("station_panel_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StationPanelActionPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, StationPanelActionPayload::containerId,
                    ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal), StationPanelActionPayload::action,
                    ItemResource.STREAM_CODEC, StationPanelActionPayload::resource,
                    ByteBufCodecs.VAR_INT, StationPanelActionPayload::amount,
                    ByteBufCodecs.VAR_LONG, StationPanelActionPayload::targetOrRevision,
                    ByteBufCodecs.BOOL, StationPanelActionPayload::confirmed,
                    StationPanelActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
