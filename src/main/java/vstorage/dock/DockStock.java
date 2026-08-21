package vstorage.dock;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import vstorage.block.entity.BackpackDockBlockEntity;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.WiringGraph;
import vstorage.routing.NetworkRouter;
import vstorage.settings.ItemFilter;

/**
 * "Stock from network" — one press, one pack filled from a Config Card list (OVERVIEW §4.9).
 *
 * <p><b>Asked for, never scheduled.</b> This is the one thing the Backpack Dock does on purpose, and it happens
 * on a right-click. A dock that topped its pack up on a timer would be an Export Node with extra steps, and it
 * would mean a level with docks in it doing work every tick for a block whose whole job is to be ready when you
 * walk past (§10).
 *
 * <p><b>Only the filter's explicit items count.</b> Same rule as the Stock Node and the station feeder (§4.7,
 * §4.10): {@code #logs} names no particular thing to take on an expedition, and resolving a tag would mean
 * reading the whole network to guess. So a card carrying a tag-only filter stocks nothing, which is the honest
 * outcome rather than a surprising one.
 *
 * <p><b>Reserves are a floor here, not a prompt.</b> §5.3 lets a player spend a reserve with a confirmation and
 * never lets automation touch it. This is a player action that moves many items at once, so a per-item
 * confirmation would be a stream of dialogs; taking the conservative half instead means a stocking press can
 * never quietly eat the iron you were keeping. What it cannot reach it simply does not take.
 */
public final class DockStock {
    private DockStock() {}

    /** Why a press did nothing, or how much it moved. */
    public enum Outcome {
        /** Nothing is docked, so there is nothing to fill. */
        NOTHING_DOCKED,
        /** Nothing has been asked for: no Config Card has written a stock list, or it names only patterns. */
        NO_FILTER,
        /** The dock is not on an active network — no link has adopted it, or the network has no single hub. */
        OFFLINE,
        /** The network holds none of the listed items, or the pack is already full of them. */
        NOTHING_MOVED,
        /** Items moved. */
        STOCKED
    }

    /** What a press did: an outcome, and the item count it moved. */
    public record Report(Outcome outcome, int moved) {}

    /**
     * Fills the docked pack with everything its stock list names, as far as both sides allow.
     *
     * @param pos the dock's position, which is also where a shortfall would land
     */
    public static Report run(ServerLevel level, NetworkGraphData data, BlockPos pos, BackpackDockBlockEntity dock) {
        ResourceHandler<ItemResource> pack = dock.contents();
        if (pack == null) {
            return new Report(Outcome.NOTHING_DOCKED, 0);
        }

        ItemFilter filter = dock.stockFilter();
        if (filter.isEmpty() || filter.items().isEmpty()) {
            return new Report(Outcome.NO_FILTER, 0);
        }

        int network = data.networkOfContainer(pos);
        if (network == WiringGraph.NO_NETWORK || data.statusOf(network) != NetworkStatus.ACTIVE) {
            return new Report(Outcome.OFFLINE, 0);
        }

        int moved = 0;
        for (ItemResource resource : filter.items()) {
            if (resource.isEmpty()) {
                continue;
            }
            moved += stock(level, data, network, pos, pack, resource);
        }
        return new Report(moved > 0 ? Outcome.STOCKED : Outcome.NOTHING_MOVED, moved);
    }

    /**
     * Moves one listed resource from the network into the pack.
     *
     * <p>Both halves are probed before either happens — the pack is asked how much it can hold, the network is
     * asked for exactly that, and whatever the pack refuses after all goes straight back (§5.6). The same
     * discipline the automation nodes and the station feeder use, and the reason there is no path here that
     * deletes an item.
     */
    private static int stock(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            BlockPos pos,
            ResourceHandler<ItemResource> pack,
            ItemResource resource) {
        // A bound rather than Integer.MAX_VALUE: "as much as would fit" is what a stocking press means, and one
        // full stack per slot is what that is worth for any handler that reports honest capacities.
        int wanted = resource.getMaxStackSize() * Math.max(1, pack.size());
        int room = probeInsert(pack, resource, wanted);
        if (room <= 0) {
            return 0;
        }

        NetworkRouter.Result taken =
                NetworkRouter.extract(level, data, network, resource, room, pos.asLong(), true, false);
        if (taken.moved() <= 0) {
            return 0;
        }

        int accepted = commitInsert(pack, resource, taken.moved());
        int leftover = taken.moved() - accepted;
        if (leftover > 0) {
            NetworkRouter.Result back = NetworkRouter.insert(level, data, network, resource, leftover, false);
            int stillHeld = leftover - back.moved() - back.voided();
            if (stillHeld > 0) {
                // The network handed the items over and then would not take them back, which means its clusters
                // filled in between. The floor is the last resort and this is the only path to it here.
                Containers.dropItemStack(
                        level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, resource.toStack(stillHeld));
            }
        }
        return accepted;
    }

    private static int probeInsert(ResourceHandler<ItemResource> handler, ItemResource resource, int amount) {
        try (Transaction probe = Transaction.openRoot()) {
            return handler.insert(resource, amount, probe);
        }
    }

    private static int commitInsert(ResourceHandler<ItemResource> handler, ItemResource resource, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            int moved = handler.insert(resource, amount, transaction);
            if (moved > 0) {
                transaction.commit();
            }
            return moved;
        }
    }
}
