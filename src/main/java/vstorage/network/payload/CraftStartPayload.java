package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;

/**
 * "Run it", client to server (OVERVIEW §4.6, §5.3).
 *
 * <p>The plan is <b>re-resolved on the server</b> rather than sent back up. The client has a plan it was shown,
 * but the network may have changed in the seconds the player spent reading it, and a job built from a stale tree
 * would extract items that are no longer there. Re-planning also means the packet cannot describe work the
 * server would not have agreed to.
 *
 * @param containerId       the terminal menu this belongs to
 * @param resource          the item to make
 * @param amount            how many
 * @param confirmedReserve  whether the player accepted dipping into an item reserve (§5.3). Automation never
 *                          gets to say yes to this; a player pressing a confirmed Craft button does
 */
public record CraftStartPayload(int containerId, ItemResource resource, int amount, boolean confirmedReserve)
        implements CustomPacketPayload {

    public static final Type<CraftStartPayload> TYPE = new Type<>(VanillaStorage.id("craft_start"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CraftStartPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    CraftStartPayload::containerId,
                    ItemResource.STREAM_CODEC,
                    CraftStartPayload::resource,
                    ByteBufCodecs.VAR_INT,
                    CraftStartPayload::amount,
                    ByteBufCodecs.BOOL,
                    CraftStartPayload::confirmedReserve,
                    CraftStartPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
