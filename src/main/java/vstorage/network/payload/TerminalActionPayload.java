package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;

/**
 * "Do this with the network", client to server (OVERVIEW §7).
 *
 * <p>The client asks; the server decides. Nothing here is trusted: the amount is clamped, the resource is
 * re-looked-up in the index, the network is re-resolved from the block the menu was opened on, and the
 * reserve confirmation is only honoured if a reserve is actually being broken. A withdrawal packet naming an
 * item the network does not hold takes items from nowhere, because there is nowhere to take them from.
 *
 * @param containerId the menu this belongs to
 * @param action      what to do
 * @param resource    the item, for withdrawals. Ignored for deposits, which act on what the player is holding
 * @param amount      how much, clamped server-side to a stack and to what exists
 * @param confirmed   the player accepted breaking an item reserve (§5.3). Meaningless unless one is breached
 */
public record TerminalActionPayload(
        int containerId, Action action, ItemResource resource, int amount, boolean confirmed)
        implements CustomPacketPayload {

    /** What the terminal can ask for. Deliberately small: everything else is a client-side view decision. */
    public enum Action {
        /** Take items out onto the cursor. */
        WITHDRAW_TO_CURSOR,

        /** Take items out into the player's inventory — the shift-click of §7. */
        WITHDRAW_TO_INVENTORY,

        /** Put what the player is holding into the network. Refused items stay on the cursor (§5.6). */
        DEPOSIT_CARRIED,

        /**
         * Quick deposit (§7): the whole inventory, minus the keep list.
         *
         * <p>One action rather than a client-side loop of single deposits, because the keep list is the
         * server's to enforce — a client that skipped the check could otherwise deposit a pinned item — and
         * because one transaction is one sound and one index refresh instead of thirty-six.
         */
        DEPOSIT_ALL,

        /**
         * Empty the Crafting Terminal's 3×3 into the network (§4.5).
         *
         * <p>Needed only because the grid now persists across a close: emptying it used to be what closing the
         * screen did. Ignored by a plain terminal, which has no grid to empty.
         */
        CLEAR_GRID,

        /**
         * Top every occupied slot of the 3×3 up to a full stack from the network (§4.5).
         *
         * <p>The other half of Clear, and the gesture that makes shift-crafting worth having: a recipe laid out
         * one item per slot crafts once, and the only way to craft it forty times was to drag each ingredient
         * in by hand. Occupied slots only — an empty slot is part of the pattern, not a gap to be filled.
         */
        REFILL_GRID,

        /**
         * "I still have nothing — send the list again."
         *
         * <p>The one request the client makes about the protocol rather than about the network, and it exists
         * because the protocol had a state it could not leave: the server sends one full snapshot and only
         * differences after it, so a first snapshot the client failed to apply left the screen reading
         * "Reading the network" until it was closed and reopened. A screen that has had nothing for a second
         * asks once, twice, three times, and then stops — an unbounded retry would be a client that can make
         * the server rebuild a snapshot every tick.
         */
        RESYNC,

        /** Return to the specific backpack that opened this terminal; ignored without a server return context. */
        RETURN_BACKPACK,

        /** Shift-double-click on the crafting result: bounded maximum, rather than one output stack. */
        CRAFT_MAX
    }

    private static final Action[] ACTIONS = Action.values();

    public static final Type<TerminalActionPayload> TYPE = new Type<>(VanillaStorage.id("terminal_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalActionPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    TerminalActionPayload::containerId,
                    ByteBufCodecs.idMapper(id -> ACTIONS[id], Action::ordinal),
                    TerminalActionPayload::action,
                    ItemResource.STREAM_CODEC,
                    TerminalActionPayload::resource,
                    ByteBufCodecs.VAR_INT,
                    TerminalActionPayload::amount,
                    ByteBufCodecs.BOOL,
                    TerminalActionPayload::confirmed,
                    TerminalActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
