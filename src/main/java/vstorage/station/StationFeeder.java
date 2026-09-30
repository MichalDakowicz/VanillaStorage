package vstorage.station;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;
import vstorage.config.VSConfig;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.routing.NetworkRouter;
import vstorage.settings.ItemFilter;

/**
 * Network feeding for a Tool Link's station: input in, fuel in, output back out (OVERVIEW §4.10).
 *
 * <p>§4.10 calls this "the one place the mod touches a machine, and only because you asked for it", and the
 * asking is what makes it safe: <b>a Tool Link with no feed filter does nothing at all</b>. That is the Export
 * Node's asymmetry (§4.7) applied here for the same reason — the other reading is that placing one block starts
 * emptying your network into a furnace.
 *
 * <p><b>The filter's explicit items are the whole configuration, and the split between "input" and "fuel" is
 * vanilla's own fuel table.</b> An entry the level considers fuel goes to the fuel slot; everything else goes to
 * the input. This is the Stock Node's rule about reading only explicit entries (§4.7) for the same reason:
 * {@code #logs} names no particular thing to put in a furnace, and a feeder that had to resolve a tag against the
 * whole network to find out what to smelt would be a network-wide read on a timer.
 *
 * <p><b>Sides, not slot numbers.</b> The three moves use the item capability from above, from the side and from
 * below, which is exactly the hopper semantics every furnace-like already implements — so this works for a modded
 * smelter without knowing that its input is slot 0, and it cannot put charcoal in an output slot because some mod
 * numbered its slots differently.
 *
 * <p><b>Nothing here runs per tick per station.</b> One pass over the small map of links that have a filter,
 * every {@code toolLink.feedInterval} ticks each, and a level with no feed filters reads {@code isEmpty} and
 * stops (§10).
 */
public final class StationFeeder {
    /** Where each move reaches the station from, which is what makes the slot semantics vanilla's own. */
    private static final Direction INPUT_FACE = Direction.UP;

    private static final Direction FUEL_FACE = Direction.NORTH;

    private static final Direction OUTPUT_FACE = Direction.DOWN;

    /**
     * When each link last ran. Transient: the interval is a rate limit, not a schedule, and a saved one would
     * make a restarted server sit still for up to an interval for no reason.
     */
    private final Long2LongMap lastRun = new Long2LongOpenHashMap();

    public StationFeeder() {
        this.lastRun.defaultReturnValue(Long.MIN_VALUE);
    }

    /**
     * One pass over the links that have a feed filter.
     *
     * <p>Called from the level tick that already exists, like the automation nodes and the monitors, rather than
     * from tickers of its own (§10).
     */
    public void tick(ServerLevel level, NetworkGraphData data, long gameTime) {
        if (data.feedFilters().isEmpty()) {
            return;
        }

        int interval = VSConfig.SERVER.feedInterval.get();
        for (long linkPos : data.feedFilters().keySet().toLongArray()) {
            // Through NodeMath rather than as a subtraction, and the reason is round 4's row 53, "doesnt pull
            // items": this read `gameTime - lastRun < interval` against a Long.MIN_VALUE default, which
            // overflows to a large negative number for any real game time. The interval therefore never looked
            // elapsed, the `put` below was never reached to replace the sentinel, and the feeder had never run
            // a single pass in any world.
            //
            // That is the *same* bug, in the same spelling, that the third round found in the automation nodes
            // — which is exactly why the fix then was a named helper with a paragraph on it rather than a
            // corrected subtraction. This file was written afterwards and reached for the subtraction anyway.
            // Every rate limit in the mod now goes through intervalElapsed; if a new one appears, it goes
            // through it too.
            if (!vstorage.automation.NodeMath.intervalElapsed(this.lastRun.get(linkPos), gameTime, interval)) {
                continue;
            }
            this.lastRun.put(linkPos, gameTime);
            this.run(level, data, linkPos, data.feedFilter(linkPos));
        }
    }

    /** Forgets a link's rate limit, so a re-configured link acts at once rather than up to an interval later. */
    public void forget(long linkPos) {
        this.lastRun.remove(linkPos);
    }

    private void run(ServerLevel level, NetworkGraphData data, long linkPos, ItemFilter filter) {
        if (filter.isEmpty()) {
            return;
        }
        BlockPos link = BlockPos.of(linkPos);
        int network = data.networkAt(link);
        if (data.statusOf(network) != NetworkStatus.ACTIVE) {
            return;
        }

        BlockPos station = StationLinks.stationOf(level, link);
        if (station == null) {
            // The block beside it has gone, or another Tool Link owns it now. Nothing to feed, and nothing to
            // say: the Workstations list already reports a link that has adopted nothing.
            return;
        }

        int batch = VSConfig.SERVER.nodeBatch.get();
        // Output first, deliberately. A furnace whose result slot is full stops smelting, so pulling the output
        // is what keeps the machine running — and doing it before the inserts means one pass can both clear the
        // result and refill the input rather than taking two intervals over it.
        boolean crafting = data.jobs().usesStation(station);
        // A planner job owns the in-flight input and result, but not the fuel supply. Leaving fuel feeding
        // active matters for short-burning fuels: one stick cannot finish a 200-tick smelt (§4.6).
        if (!crafting) {
            this.pullOutput(level, data, network, station, linkPos, batch);
        }

        for (ItemResource resource : filter.items()) {
            if (resource.isEmpty()) {
                continue;
            }
            boolean fuel = level.fuelValues().isFuel(resource.toStack(1));
            if (crafting && !fuel) {
                continue;
            }
            this.pushInto(level, data, network, station, fuel ? FUEL_FACE : INPUT_FACE, resource, batch);
        }
    }

    /**
     * Moves one resource from the network into the station, if it will fit.
     *
     * <p>Both halves are probed before either happens, the same discipline the automation nodes use: the
     * station is asked how much it can take, the network is asked for exactly that, and whatever the station
     * refuses after all goes straight back (§5.6). There is no path here that deletes an item.
     */
    private void pushInto(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            BlockPos station,
            Direction face,
            ItemResource resource,
            int batch) {
        ResourceHandler<ItemResource> handler = handler(level, station, face);
        if (handler == null) {
            return;
        }

        int room = probeInsert(handler, resource, batch);
        if (room <= 0) {
            return;
        }

        // Automation respects reserves without asking, which is §5.3's silent floor: a player may spend a
        // reserve, a machine may not.
        NetworkRouter.Result taken =
                NetworkRouter.extract(level, data, network, resource, room, station.asLong(), true, false);
        if (taken.moved() <= 0) {
            return;
        }

        int accepted = commitInsert(handler, resource, taken.moved());
        if (accepted < taken.moved()) {
            int leftover = taken.moved() - accepted;
            NetworkRouter.Result back = NetworkRouter.insert(level, data, network, resource, leftover, false);
            int stillHeld = leftover - back.moved() - back.voided();
            if (stillHeld > 0) {
                // The network took the items out and then refused to take them back, which means the clusters
                // filled up in between. The floor is the last resort and this is the only path to it here.
                net.minecraft.world.Containers.dropItemStack(
                        level,
                        station.getX() + 0.5,
                        station.getY() + 1.0,
                        station.getZ() + 0.5,
                        resource.toStack(stillHeld));
            }
        }
    }

    /**
     * Moves whatever the station has finished back into the network.
     *
     * <p>Reached from below, so what counts as "finished" is whatever the station itself hands a hopper — a
     * furnace's result and not its fuel, without this class knowing which slot either of those is.
     */
    private void pullOutput(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            BlockPos station,
            long linkPos,
            int batch) {
        ResourceHandler<ItemResource> handler = handler(level, station, OUTPUT_FACE);
        if (handler == null) {
            return;
        }

        int size = handler.size();
        for (int index = 0; index < size; index++) {
            ItemResource resource = handler.getResource(index);
            if (resource.isEmpty()) {
                continue;
            }

            int available = probeExtract(handler, index, resource, batch);
            if (available <= 0) {
                continue;
            }
            int fits = NetworkRouter.insert(level, data, network, resource, available, true).moved();
            if (fits <= 0) {
                continue;
            }
            int moved = commitExtract(handler, index, resource, fits);
            if (moved <= 0) {
                continue;
            }
            NetworkRouter.Result inserted =
                    NetworkRouter.insert(level, data, network, resource, moved, false);
            int consumed = inserted.moved() + inserted.voided();
            if (consumed < moved) {
                // Put back what the network turned out not to want, into the slot it came from.
                commitInsert(handler, resource, moved - consumed);
            }
            // One slot per pass. A furnace has one output; a modded smelter with several is fed over several
            // intervals, which is a rate rather than a failure.
            return;
        }
    }

    private static @Nullable ResourceHandler<ItemResource> handler(
            ServerLevel level, BlockPos station, Direction face) {
        // §3.3 — never force-load anything to feed it. An unloaded station simply does nothing.
        return level.isLoaded(station)
                ? level.getCapability(Capabilities.Item.BLOCK, station, face)
                : null;
    }

    // --------------------------------------------------------------- transfers
    // The same four named wrappers the automation nodes use, and for the same reason: the probe/commit pairing
    // is the thing that must not be got wrong, and naming each half is what makes it visible that it is right.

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

    private static int probeExtract(
            ResourceHandler<ItemResource> handler, int index, ItemResource resource, int amount) {
        try (Transaction probe = Transaction.openRoot()) {
            return handler.extract(index, resource, amount, probe);
        }
    }

    private static int commitExtract(
            ResourceHandler<ItemResource> handler, int index, ItemResource resource, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            int moved = handler.extract(index, resource, amount, transaction);
            if (moved > 0) {
                transaction.commit();
            }
            return moved;
        }
    }
}
