package vstorage.compat.sophisticated;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;
import vstorage.index.NetworkSnapshot;
import vstorage.item.WirelessTerminalItem;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.StripActionPayload;
import vstorage.network.payload.StripSyncPayload;
import vstorage.registry.VSAttachments;
import vstorage.routing.NetworkRouter;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import vstorage.settings.KeepList;
import vstorage.wireless.WirelessLink;
import vstorage.wireless.WirelessReach;
import vstorage.wireless.WirelessSession;

/**
 * The network half of the backpack terminal strip (OVERVIEW §9.1).
 *
 * <p><b>Deliberately names no Sophisticated type.</b> Everything about this that is interesting — reach, routing,
 * reserves, the keep list — is the same logic every other access point in the mod uses, and it should be readable
 * and reviewable without the third-party API in front of you. What Sophisticated owns is the screen the strip is
 * drawn on and the bag its quick deposit empties, and both of those reach this class through one small interface
 * ({@link Bag}) and one already-resolved {@link WirelessLink}.
 *
 * <p><b>The link is the security seam.</b> There is no container id to match on, because the open menu belongs to
 * Sophisticated (see {@link StripActionPayload}); what replaces it is that the link comes from the server's own
 * look at the player's open backpack, never from the packet. A client can therefore ask for anything it likes and
 * only ever operates the network its backpack is genuinely linked to, from within the reach §4.11 grants.
 *
 * <p><b>Reaching cross-dimension routes in the network's level, not the player's.</b> A network id is a
 * connected-component id in one level's graph and means nothing in another's, so an uplinked strip used from the
 * Nether has to resolve the Overworld's graph to see anything at all.
 */
public final class BackpackStrip {
    private BackpackStrip() {}

    /**
     * The docked pack, as much of it as a deposit needs.
     *
     * <p>Four methods rather than an item handler, because the one thing that makes this deposit different from
     * every other one is {@link #kept(int)} — Sophisticated's <em>memory slots</em>, which are a property of the
     * slot rather than of the stack in it and have no equivalent in the transfer API. §9.1 promises an
     * adventuring loadout refills itself while the loot goes to the network, and that promise is exactly this
     * method.
     */
    public interface Bag {
        int size();

        ItemStack get(int slot);

        void set(int slot, ItemStack stack);

        /** Whether the pack's own settings claim this slot, i.e. it is a memory slot with a remembered item. */
        boolean kept(int slot);

        /** Includes the open storage item and any equipment vanilla refuses to let the player remove. */
        default boolean keepsPlayerSlot(int slot) { return false; }
    }

    /**
     * Answers one request from a strip.
     *
     * @param link the link read from the upgrade in the player's open backpack, or {@code null} if there is none
     * @param bag  the open backpack, or {@code null} when the caller could not resolve one. Only a backpack
     *             deposit needs it, and it refuses rather than falling back to the player's inventory — a button
     *             that emptied the wrong container would be the worst possible failure for this feature
     */
    public static void handle(
            ServerPlayer player,
            StripActionPayload payload,
            @Nullable WirelessLink link,
            @Nullable Bag bag) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (link == null) {
            send(player, StripSyncPayload.refused("message.vstorage.wireless.unlinked"));
            return;
        }

        WirelessReach.Result reach = WirelessReach.resolve(level, link, player);
        ServerLevel networkLevel = WirelessReach.networkLevel(level, link);
        if (!reach.connected() || networkLevel == null) {
            send(player, StripSyncPayload.refused(WirelessReach.refusalKey(reach)));
            return;
        }

        NetworkGraphData data = NetworkGraphData.get(networkLevel);
        int network = reach.network();

        boolean mutated = switch (payload.action()) {
            case REFRESH -> false;
            case REFILL_GRID, CLEAR_GRID, KEEP_SETTINGS, DEPOSIT_PLAYER_TO_BACKPACK -> false; // Authenticated owner handles these.
            case WITHDRAW, WITHDRAW_CARRIED -> withdraw(player, networkLevel, data, network, payload);
            case DEPOSIT_CARRIED -> depositCarried(player, networkLevel, data, network);
            case DEPOSIT_BACKPACK -> depositBag(player, networkLevel, data, network, bag);
            case DEPOSIT_PLAYER -> depositPlayer(player, networkLevel, data, network, bag);
            case OPEN_TERMINAL -> {
                var backpack = SophisticatedSupport.backpackReturn(player);
                // Opening a menu closes the backpack, which is the whole of §9.1's swap. Nothing is sent back:
                // the terminal that is about to open does its own first sync, and a strip payload arriving for
                // a screen that has just been replaced would be answered by nobody.
                //
                // The grant is what keeps it open: a wireless terminal stays valid only while the player holds
                // a linked Wireless Terminal, and after this swap they hold nothing of the sort — the upgrade is
                // inside a pack whose screen is closing. Granted *after* the open, so that the close the open
                // itself causes cannot clear it. See WirelessSession.
                // The upgrade always owns a crafting terminal, including the fallback used when its window
                // cannot fit beside the backpack. The plain wireless overload silently removed that grid.
                WirelessTerminalItem.open(player, link, reach.tier(), true);
                WirelessSession.grant(player, link, backpack);
                yield false;
            }
        };
        if (payload.action() == StripActionPayload.Action.OPEN_TERMINAL) {
            return;
        }

        long revision = data.index().version();
        boolean canCraft = data.statusOf(network) == NetworkStatus.ACTIVE
                && vstorage.config.VSConfig.SERVER.artisanBenchEnabled.get()
                && vstorage.block.entity.ArtisanBenchBlockEntity.hasBench(networkLevel, data, network);
        if (!mutated
                && payload.action() == StripActionPayload.Action.REFRESH
                && payload.knownRevision() == revision && payload.knowsStatus(data.statusOf(network))
                && payload.knowsCrafting(canCraft)) {
            // §10 — an idle poll compares the index and status and sends no packet. Status changes still
            // have to arrive when no items moved, or online recovery cannot reload the workstation tabs.
            // This is the early-out that keeps a polling client from being worse than the terminal's deltas.
            return;
        }

        NetworkStatus status = data.statusOf(network);
        send(
                player,
                new StripSyncPayload(
                        true,
                        "",
                        status,
                        revision,
                        status == NetworkStatus.ACTIVE
                                ? NetworkSnapshot.of(networkLevel, data, network)
                                : java.util.List.of(), canCraft));
    }

    /**
     * Takes items onto the native menu cursor, or into the inventory when Shift is held.
     *
     * <p>Virtual grid clicks consume the UI event before the native slot path, so cursor withdrawal can safely
     * feed real crafting slots. Cursor capacity is checked before extraction; inventory overflow returns to the
     * network or drops without losing items (§5.6).
     *
     * <p><b>The reserve is confirmed by clicking again, not by a dialog.</b> §5.3 says a player may always break
     * a reserve manually and never by accident; a modal over a backpack screen would be a modal over somebody
     * else's screen, so the refusal is an actionbar sentence and the confirmation is the second click. The check
     * is still entirely server-side — a client that never showed the sentence cannot skip it.
     */
    private static boolean withdraw(
            ServerPlayer player,
            ServerLevel level,
            NetworkGraphData data,
            int network,
            StripActionPayload payload) {
        ItemResource resource = payload.resource();
        if (resource.isEmpty()) {
            return false;
        }
        int wanted = Math.min(Math.max(1, payload.amount()), resource.getMaxStackSize());
        boolean toCursor = payload.action() == StripActionPayload.Action.WITHDRAW_CARRIED;
        ItemStack carried = player.containerMenu.getCarried();
        if (toCursor) {
            if (!carried.isEmpty() && !resource.equals(ItemResource.of(carried))) {
                return false;
            }
            wanted = Math.min(wanted, resource.getMaxStackSize() - carried.getCount());
            if (wanted <= 0) {
                return false;
            }
        }

        int breach = NetworkRouter.reserveBreach(level, data, network, resource, wanted);
        if (breach > 0 && !payload.confirmed()) {
            player.sendSystemMessage(
                    Component.translatable(
                            "message.vstorage.strip.reserve",
                            NetworkRouter.reserveOf(data, network, resource)),
                    true);
            return false;
        }

        NetworkRouter.Result result =
                NetworkRouter.extract(level, data, network, resource, wanted, player.blockPosition().asLong(), false, false);
        if (result.moved() <= 0) {
            return false;
        }

        int accepted;
        if (toCursor) {
            accepted = result.moved();
            player.containerMenu.setCarried(resource.toStack(carried.getCount() + accepted));
            player.containerMenu.broadcastChanges();
        } else {
            try (Transaction transaction = Transaction.openRoot()) {
                accepted = PlayerInventoryWrapper.of(player).insert(resource, result.moved(), transaction);
                transaction.commit();
            }
        }
        int leftover = result.moved() - accepted;
        if (leftover > 0) {
            // Already out of the network, so refusing to handle the remainder would destroy it (§5.6).
            NetworkRouter.Result returned = NetworkRouter.insert(level, data, network, resource, leftover, false);
            int stillHeld = leftover - returned.moved() - returned.voided();
            if (stillHeld > 0) {
                player.drop(resource.toStack(stillHeld), false);
            }
        }
        return true;
    }

    /** Puts what is on the cursor into the network. What no cluster accepts stays on the cursor (§5.6). */
    private static boolean depositCarried(
            ServerPlayer player, ServerLevel level, NetworkGraphData data, int network) {
        ItemStack carried = player.containerMenu.getCarried();
        if (carried.isEmpty()) {
            return false;
        }
        NetworkRouter.Result result =
                NetworkRouter.insert(level, data, network, ItemResource.of(carried), carried.getCount(), false);
        int consumed = result.moved() + result.voided();
        if (consumed <= 0) {
            return false;
        }
        player.containerMenu.setCarried(carried.copyWithCount(carried.getCount() - consumed));
        return true;
    }

    /**
     * §9.1's quick deposit: the backpack, minus what its own memory slots claim.
     *
     * <p>The player's keep list applies here as well as the pack's memory slots, and that is not a redundancy:
     * a pin means "this stays with me" and a backpack is with you, so a pinned item that lived in your pack
     * rather than your pockets would otherwise be the one thing the button could take that you had explicitly
     * told it not to.
     */
    private static boolean depositBag(
            ServerPlayer player, ServerLevel level, NetworkGraphData data, int network, @Nullable Bag bag) {
        if (bag == null) {
            return false;
        }
        KeepList keep = player.getData(VSAttachments.KEEP_LIST.get());
        boolean moved = false;
        for (int slot = 0; slot < bag.size(); slot++) {
            if (bag.kept(slot)) {
                continue;
            }
            ItemStack stack = bag.get(slot);
            if (stack.isEmpty() || keep.keeps(stack)) {
                continue;
            }
            NetworkRouter.Result result =
                    NetworkRouter.insert(level, data, network, ItemResource.of(stack), stack.getCount(), false);
            int consumed = result.moved() + result.voided();
            if (consumed > 0) {
                bag.set(slot, stack.copyWithCount(stack.getCount() - consumed));
                moved = true;
            }
        }
        if (moved) {
            depositSound(player);
        }
        return moved;
    }

    /** §7's quick deposit, unchanged: the player's own inventory minus the keep list. */
    private static boolean depositPlayer(
            ServerPlayer player, ServerLevel level, NetworkGraphData data, int network, @Nullable Bag bag) {
        KeepList keep = player.getData(VSAttachments.KEEP_LIST.get());
        Inventory inventory = player.getInventory();
        boolean moved = false;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (keep.keepsSlot(inventory, slot) || bag != null && bag.keepsPlayerSlot(slot)) {
                continue;
            }
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || keep.keeps(stack)) {
                continue;
            }
            NetworkRouter.Result result =
                    NetworkRouter.insert(level, data, network, ItemResource.of(stack), stack.getCount(), false);
            int consumed = result.moved() + result.voided();
            if (consumed > 0) {
                inventory.setItem(slot, stack.copyWithCount(stack.getCount() - consumed));
                moved = true;
            }
        }
        if (moved) {
            depositSound(player);
        }
        return moved;
    }

    /**
     * §7's chest-open sound, played at the player rather than at a block.
     *
     * <p>The terminal plays it at the terminal because that is where the player is looking; a strip has no block
     * anywhere near them — the network it fed may be in another dimension — so the sound belongs where the
     * gesture happened.
     */
    private static void depositSound(ServerPlayer player) {
        player.level()
                .playSound(
                        null,
                        player.blockPosition(),
                        SoundEvents.BARREL_CLOSE,
                        SoundSource.PLAYERS,
                        0.4F,
                        1.6F);
    }

    private static void send(ServerPlayer player, StripSyncPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }
}
