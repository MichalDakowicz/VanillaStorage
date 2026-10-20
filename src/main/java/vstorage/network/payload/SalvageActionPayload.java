package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;

/**
 * "Do this at the Salvage Bench", client to server (OVERVIEW §4.14, §4.15).
 *
 * <p>The client asks; the server decides, and here that discipline matters more than anywhere else in the mod,
 * because this is the one screen whose button destroys items. So: the queue lives on the server, every row is
 * re-resolved against the world before anything is consumed, and {@link Action#COMMIT} carries no list of its
 * own — it acts on the queue the server built from the client's earlier requests. A client cannot ask for a
 * salvage of something it never queued, and it cannot ask for a yield the resolver did not compute.
 *
 * @param containerId the menu this belongs to
 * @param action      what to do
 * @param resource    the item a queue edit or a filter toggle names. Empty for the actions that need none
 * @param amount      how many of it, or the new threshold for {@link Action#SET_THRESHOLD}
 */
public record SalvageActionPayload(int containerId, Action action, ItemResource resource, int amount)
        implements CustomPacketPayload {

    /** What the screen can ask for. */
    public enum Action {
        /** Switch to the Salvage tab (§4.14). Clears the queue: its yields were computed for the other mode. */
        MODE_SALVAGE,

        /** Switch to the Uncraft tab (§4.15). Clears the queue, for the same reason. */
        MODE_UNCRAFT,

        /** Switch to the Automation tab, which edits the block rather than the queue (§4.14). */
        MODE_AUTOMATION,

        /** Add one row for {@code resource}, {@code amount} of them. */
        QUEUE_ADD,

        /** Remove {@code amount} from the row naming {@code resource}, dropping the row when it empties. */
        QUEUE_REMOVE,

        /** Empty the queue. */
        QUEUE_CLEAR,

        /**
         * Do it.
         *
         * <p>The only action that consumes anything, and the only one the screen puts behind a confirmation.
         * Carries no payload of its own on purpose — see the class note.
         */
        COMMIT,

        /**
         * Move a refused item's contents into the network (§4.15).
         *
         * <p>The "Move contents to network" button that sits inside the warning rather than in a menu somewhere,
         * because the moment a player learns a backpack is full is the moment they want to empty it.
         */
        MOVE_CONTENTS,

        /** Turn this bench's automation on or off (§4.14). */
        TOGGLE_AUTOMATION,

        /** Step the automation redstone mode on by one. */
        CYCLE_REDSTONE,

        /** Toggle {@code resource} in the automation filter. */
        TOGGLE_FILTER,

        /** Flip the automation filter between whitelist and blacklist. */
        CYCLE_FILTER_MODE,

        /** Set the automation durability threshold to {@code amount}, clamped server-side. */
        SET_THRESHOLD,
        TOGGLE_GRIND,
        CLEAR_FILTER,
        REFRESH_AUTOMATION,
        CLAIM_GRINDSTONE_XP
    }

    private static final Action[] ACTIONS = Action.values();

    public static final Type<SalvageActionPayload> TYPE = new Type<>(VanillaStorage.id("salvage_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SalvageActionPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    SalvageActionPayload::containerId,
                    ByteBufCodecs.idMapper(id -> ACTIONS[id], Action::ordinal),
                    SalvageActionPayload::action,
                    ItemResource.STREAM_CODEC,
                    SalvageActionPayload::resource,
                    ByteBufCodecs.VAR_INT,
                    SalvageActionPayload::amount,
                    SalvageActionPayload::new);

    /** An action that names no item — a mode switch, a commit, a clear. */
    public static SalvageActionPayload of(int containerId, Action action) {
        return new SalvageActionPayload(containerId, action, ItemResource.EMPTY, 0);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
