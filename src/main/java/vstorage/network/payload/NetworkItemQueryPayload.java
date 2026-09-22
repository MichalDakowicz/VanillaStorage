package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * "What does this network hold?", asked by a screen that is not a terminal (OVERVIEW §6, §10).
 *
 * <p>Every filter in the mod is written by clicking an item, and the item you most want in a filter is one you
 * are not carrying. Dragging from a recipe viewer covers the case where the item exists in the game; this covers
 * the case a filter is usually about — the item exists <em>on this network</em>. The Hub, a node and the Salvage
 * Bench all need the same answer and none of them is sent the item list, because none of them is a terminal.
 *
 * <p><b>A question rather than a subscription, and that is the §10 decision here.</b> The terminal keeps a delta
 * stream because its whole content is the list, and it pays for that with a version comparison every tick it is
 * open. A picker is opened for a few seconds inside a screen whose content is something else entirely, so
 * subscribing would charge every open Hub for a list nobody is looking at. One request, one answer, and the
 * screen holds it for as long as the picker is up.
 *
 * <p>It names nothing but the menu: <em>which</em> network is the one the player has open, which the server
 * already knows and the client cannot lie about.
 *
 * @param containerId the menu asking, so an answer for a screen that has since closed is dropped rather than
 *                    applied to whatever the player opened next
 */
public record NetworkItemQueryPayload(int containerId) implements CustomPacketPayload {

    public static final Type<NetworkItemQueryPayload> TYPE = new Type<>(VanillaStorage.id("network_item_query"));

    public static final StreamCodec<RegistryFriendlyByteBuf, NetworkItemQueryPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    NetworkItemQueryPayload::containerId,
                    NetworkItemQueryPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
