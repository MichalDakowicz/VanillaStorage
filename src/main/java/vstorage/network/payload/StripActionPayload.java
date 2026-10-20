package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;
import vstorage.network.graph.NetworkStatus;

/**
 * "Do this with the network", from the terminal strip beside a backpack (OVERVIEW §9.1).
 *
 * <p>The same shape as {@link TerminalActionPayload} and the same discipline — the client asks, the server
 * decides — with one difference that is worth stating rather than inferring: <b>there is no container id here,
 * because the open menu is not ours.</b> A backpack screen is Sophisticated's menu, so there is nothing of ours
 * to name and nothing to match against. What replaces the id as the security seam is the server's own lookup:
 * the handler finds the player's open storage menu, finds our upgrade in it, and takes the link from that
 * upgrade. A player with no backpack open, or a backpack with no linked upgrade in it, can send this all day and
 * move nothing.
 *
 * <p>{@code knownRevision} is what keeps a polling client from costing the server a snapshot per poll (§10). The
 * strip asks on a slow timer; the server replies with nothing only when index, status and Craft availability match.
 *
 * @param action        what to do
 * @param resource      the item, for withdrawals. Ignored otherwise
 * @param amount        withdrawal count, clamped server-side; for REFRESH, status ordinal plus one in the low
 *                      four bits and known Craft availability in bit four; zero means unknown status
 * @param confirmed     the player accepted breaking an item reserve (§5.3), by clicking the row a second time.
 *                      Meaningless unless a reserve is actually breached
 * @param knownRevision the index version the client's list was built from, or {@code Long.MIN_VALUE} when it
 *                      has none. A refresh matching the current version and status is answered with silence
 */
public record StripActionPayload(
        Action action, ItemResource resource, int amount, boolean confirmed, long knownRevision)
        implements CustomPacketPayload {

    /** Network actions for the compact crafting terminal; native crafting slots use Core's menu protocol. */
    public enum Action {
        /** "Send the list if it has changed." The only thing a client sends on a timer. */
        REFRESH,

        /** Take items out into the player's inventory (Shift-click). */
        WITHDRAW,

        /** Put what the player is holding on their cursor into the network. */
        DEPOSIT_CARRIED,

        /**
         * §9.1, §7 — the quick-deposit button: everything in the <em>backpack</em> except what its own memory
         * slots claim, so an adventuring loadout refills itself and the loot goes to the network.
         */
        DEPOSIT_BACKPACK,

        /** §7 — the same button with shift held: the player's own inventory, minus the keep list. */
        DEPOSIT_PLAYER,

        /**
         * §9.1's swap: close the backpack and open the full terminal on the same hub.
         *
         * <p>The fallback the design guarantees, kept even though the upgrade route worked, because a strip is
         * a column and some jobs want the whole screen. Opening a menu closes the one that was open — vanilla's
         * own rule — which is exactly what "flips between backpack and terminal" means.
         */
        OPEN_TERMINAL,

        /** Top occupied crafting inputs up from the linked network. */
        REFILL_GRID,

        /** Return crafting inputs to the network, keeping anything that cannot fit. */
        CLEAR_GRID,

        /** Take items onto the backpack menu's cursor for placement in crafting inputs. */
        WITHDRAW_CARRIED,

        /** Read the player's keep toggles even when the upgrade has not been linked yet. */
        KEEP_SETTINGS,

        /** Quick-deposit player inventory into the open backpack, using the same keep rules as System. */
        DEPOSIT_PLAYER_TO_BACKPACK,
    }

    public static final Type<StripActionPayload> TYPE = new Type<>(VanillaStorage.id("strip_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, StripActionPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal),
                    StripActionPayload::action,
                    ItemResource.STREAM_CODEC,
                    StripActionPayload::resource,
                    ByteBufCodecs.VAR_INT,
                    StripActionPayload::amount,
                    ByteBufCodecs.BOOL,
                    StripActionPayload::confirmed,
                    ByteBufCodecs.VAR_LONG,
                    StripActionPayload::knownRevision,
                    StripActionPayload::new);

    /** The refresh poll: no item, no amount, just "what do you have that I do not". */
    public static StripActionPayload refresh(long knownRevision) {
        return new StripActionPayload(Action.REFRESH, ItemResource.EMPTY, 0, false, knownRevision);
    }

    /** Status must participate: going online need not change the item index revision. */
    public static StripActionPayload refresh(long knownRevision, NetworkStatus knownStatus) {
        return new StripActionPayload(Action.REFRESH, ItemResource.EMPTY, knownStatus.ordinal() + 1, false, knownRevision);
    }

    public boolean knowsStatus(NetworkStatus status) {
        return (this.amount & 15) == status.ordinal() + 1;
    }

    public static StripActionPayload refresh(long revision, NetworkStatus status, boolean canCraft) {
        return new StripActionPayload(Action.REFRESH, ItemResource.EMPTY,
                status.ordinal() + 1 | (canCraft ? 16 : 0), false, revision);
    }

    public boolean knowsCrafting(boolean canCraft) { return ((this.amount & 16) != 0) == canCraft; }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
