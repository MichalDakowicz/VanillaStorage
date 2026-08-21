package vstorage.network;

import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import vstorage.VanillaStorage;
import vstorage.config.VSConfig;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.PackedPos;
import vstorage.network.graph.WiringGraph;

/**
 * Keeps a network's chunks loaded, so nothing on it is ever offline (OVERVIEW §3.3, §4.11).
 *
 * <p><b>This reverses a stated non-goal, and it is worth being explicit about that.</b> §3.3 said the mod never
 * force-loads a chunk and §4.11 said "no force-loading, ever"; the reasoning was that an unloaded cluster is
 * honest — you are told it is offline and nothing pretends otherwise. In play that turned out to be the wrong
 * trade for the thing the mod is actually for: a base you walk away from is a base whose terminal shows greyed
 * rows, an automation node that stops, and a Beacon Uplink that goes dark because its beacon's chunk unloaded
 * even though the beacon is still standing. A logistics network that only works while you stand in it is not a
 * logistics network. So this exists, it is a server config, and the honesty is kept in a different place: the
 * cost is bounded by a hard cap, printed by {@code /vstorage graph} beside what the graph believes, and the
 * whole thing can be switched off — in which case the old offline behaviour is exactly what you get back.
 *
 * <p><b>Tickets, not a per-tick pass.</b> Chunks are held by NeoForge {@link TicketController} tickets owned by
 * a block position, which NeoForge persists for us — so a server that restarts comes back with its networks
 * loaded before anybody logs in, and a network whose hub was mined in the meantime drops its tickets through
 * its validation callback. Nothing here runs per tick: the set is recomputed only when the graph says it changed,
 * which is already coalesced to once per tick per level (§10), and a level with no networks computes nothing.
 *
 * <p><b>The owner is the hub.</b> One owner per network, which is the honest description of the relationship —
 * the hub is what makes a graph a network (§3.3), and a graph with no hub is inert and has nothing worth
 * keeping loaded. Uplinks own their beacon's chunk separately, because a beacon is not part of the network and
 * the uplink is the block that cares whether it is loaded.
 */
public final class ChunkKeeper {
    /** Held loaded but not spawning mobs: a storage room should not become a mob farm because you left. */
    private static final boolean NATURAL_SPAWNING = false;

    private static final Identifier CONTROLLER_ID = VanillaStorage.id("network");

    private static TicketController controller;

    /** What this level currently holds, by owner position. The diff is against this, not against the world. */
    private final Long2ObjectMap<LongSet> held = new Long2ObjectOpenHashMap<>();

    /** The last cap warning, so a network over the cap says so once rather than every time it changes. */
    private boolean warnedOverCap;

    /**
     * Whether this level has never had its set computed.
     *
     * <p>The reason this exists: every other trigger is a <em>change</em> — a graph flush, a cluster gaining a
     * chest, an uplink finding its beacon — and a server that has just started has had none of them. Without a
     * first pass, a world would come back from a restart with its tickets correctly discarded and never
     * re-created, so force-loading would work perfectly until the first restart and then silently stop.
     */
    private boolean primed;

    /**
     * Registers the controller on the mod bus.
     *
     * <p>The validation callback is what makes persisted tickets safe: on world load NeoForge hands back every
     * ticket it saved, and rather than trying to work out which are still wanted — the graph may not even have
     * been read yet — every one is dropped and the first recompute puts back exactly what the world now says.
     * A ticket that outlives its reason is a chunk loaded for ever with nothing to explain it, which is the
     * failure mode that gives force-loading its bad name.
     */
    public static void register(net.neoforged.bus.api.IEventBus modBus) {
        modBus.addListener(ChunkKeeper::onRegisterControllers);
    }

    private static void onRegisterControllers(RegisterTicketControllersEvent event) {
        controller = new TicketController(CONTROLLER_ID, (level, helper) -> {
            helper.getBlockTickets().keySet().forEach(helper::removeAllTickets);
            helper.getEntityTickets().keySet().forEach(helper::removeAllTickets);
        });
        event.register(controller);
    }

    /**
     * Brings this level's held chunks in line with what the graph now says.
     *
     * <p>Called after a graph flush and after the uplink tracker has had its say, both of which happen at most
     * once per tick. Recomputing the whole set rather than tracking deltas is deliberate: the set is derived
     * from wiring positions and cluster membership, both of which can change in ways a delta would have to
     * reason about — a link losing its last container, a trim run splitting into two networks — and a stale
     * ticket is a chunk nobody can account for. A full recompute of a few thousand longs, only when something
     * changed, is the cheaper mistake.
     */
    public void refresh(ServerLevel level, NetworkGraphData data) {
        if (controller == null) {
            return;
        }
        this.primed = true;
        if (!VSConfig.SERVER.forceLoadChunks.get()) {
            if (!this.held.isEmpty()) {
                // Turned off while chunks were held: give them all back rather than leaving them loaded until
                // the next restart, which would make the toggle look broken.
                this.releaseAll(level);
            }
            return;
        }

        Long2ObjectMap<LongSet> wanted = this.wantedChunks(level, data);
        this.apply(level, wanted);
    }

    /** Whether the set has never been computed for this level. See {@link #primed}. */
    public boolean needsPrime() {
        return !this.primed;
    }

    /** Hands every chunk back. For a level shutting down, and for the config being switched off. */
    public void releaseAll(ServerLevel level) {
        if (controller == null) {
            return;
        }
        for (Long2ObjectMap.Entry<LongSet> entry : this.held.long2ObjectEntrySet()) {
            BlockPos owner = BlockPos.of(entry.getLongKey());
            for (LongIterator it = entry.getValue().iterator(); it.hasNext();) {
                long chunk = it.nextLong();
                controller.forceChunk(
                        level, owner, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), false, NATURAL_SPAWNING);
            }
        }
        this.held.clear();
        // Unloading is not "we decided to hold nothing": the next load has to compute the set again.
        this.primed = false;
    }

    /** How many chunks this level is holding, for the Health tab (§6, tab 6). */
    public int heldCount() {
        int count = 0;
        for (LongSet chunks : this.held.values()) {
            count += chunks.size();
        }
        return count;
    }

    // ------------------------------------------------------------------ the set

    /**
     * Which chunks each owner should be holding.
     *
     * <p>Three sources, in the order they are added, and the order is the priority when the cap bites: the
     * <b>hub and the wiring</b>, because a network whose trim run is half loaded is a network that has split in
     * two as far as anything reading the graph is concerned; the <b>containers</b>, which are what the terminal
     * is actually listing; and each active uplink's <b>beacon</b>, which is a fact about the world the network
     * depends on and which no amount of network wiring will keep loaded.
     */
    private Long2ObjectMap<LongSet> wantedChunks(ServerLevel level, NetworkGraphData data) {
        Long2ObjectMap<LongSet> wanted = new Long2ObjectOpenHashMap<>();
        WiringGraph wiring = data.wiring();
        int cap = VSConfig.SERVER.maxForcedChunks.get();
        boolean overCap = false;

        // Which networks are worth holding, and who owns each one's tickets. An inert or conflicted network is
        // not a network (§3.3): nothing about it is worth a loaded chunk, and a hub conflict in particular
        // should not be a thing that silently costs a server memory until somebody notices.
        Int2LongMap ownerByNetwork = new Int2LongOpenHashMap();
        for (int network : wiring.networkIds()) {
            if (data.statusOf(network) != NetworkStatus.ACTIVE) {
                continue;
            }
            LongList hubs = wiring.hubsIn(network);
            if (!hubs.isEmpty()) {
                ownerByNetwork.put(network, hubs.getLong(0));
            }
        }
        if (ownerByNetwork.isEmpty()) {
            return wanted;
        }

        // One pass over the wiring for the whole level, not one per network. The naive version asked
        // "is this position on network N" once per network per position, which on a level with ten networks and
        // a few thousand trims is tens of thousands of lookups for an answer each position already knows.
        // Trims are deliberately not indexed by kind (they are the bulk of the graph), so this level-wide set is
        // the only place to read them from.
        for (LongIterator it = wiring.positions().iterator(); it.hasNext();) {
            long pos = it.nextLong();
            long owner = ownerByNetwork.getOrDefault(wiring.networkAt(pos), Long.MIN_VALUE);
            if (owner != Long.MIN_VALUE) {
                wanted.computeIfAbsent(owner, key -> new LongOpenHashSet()).add(chunkOf(pos));
            }
        }

        // The containers. Cluster membership is cached and derived (see NetworkGraphData), so this asks the
        // cache rather than re-scanning the world.
        for (Int2LongMap.Entry entry : ownerByNetwork.int2LongEntrySet()) {
            LongSet chunks = wanted.get(entry.getLongValue());
            if (chunks == null) {
                continue;
            }
            for (LongIterator links = wiring.linksIn(entry.getIntKey()).iterator(); links.hasNext();) {
                long link = links.nextLong();
                for (LongIterator members = data.clusterMembers(BlockPos.of(link)).iterator();
                        members.hasNext(); ) {
                    chunks.add(chunkOf(members.nextLong()));
                }
            }
        }

        // The cap, applied across the level rather than per network, because it is a budget for the server and
        // not an allowance per build. Networks are taken in a stable order so that the same world over the same
        // cap keeps the same chunks every time.
        int total = 0;
        LongList owners = new LongArrayList(wanted.keySet());
        owners.sort(null);
        for (int index = 0; index < owners.size(); index++) {
            LongSet chunks = wanted.get(owners.getLong(index));
            if (total + chunks.size() <= cap) {
                total += chunks.size();
                continue;
            }
            overCap = true;
            trimTo(chunks, Math.max(0, cap - total));
            total = cap;
        }

        // The beacons, owned by their uplinks. Added after the cap on purpose: a beacon is one chunk and losing
        // it costs a whole tier of wireless, so it is the last thing to give up rather than the first.
        for (Int2LongMap.Entry entry : ownerByNetwork.int2LongEntrySet()) {
            for (LongIterator uplinks = wiring.uplinksIn(entry.getIntKey()).iterator(); uplinks.hasNext();) {
                long uplink = uplinks.nextLong();
                BlockPos beacon = data.uplinks().beaconOf(uplink);
                if (beacon != null) {
                    wanted.computeIfAbsent(uplink, key -> new LongOpenHashSet())
                            .add(ChunkPos.pack(beacon.getX() >> 4, beacon.getZ() >> 4));
                }
            }
        }

        // §4.10 — the chunks around each Tool Link, owned by the Tool Link. Its own chunk is already held (it
        // is wiring), but the station it adopted is the block *next to* it and that can be over a chunk border.
        //
        // Held as "the neighbouring chunks" rather than as "the station's chunk", and that is not laziness: the
        // station is derived by reading the world, so an unloaded station reads as no station at all. Asking
        // which chunk to load in order to see the station we can only see once it is loaded would hold nothing,
        // for ever. Three chunks at worst, and they are added after the cap for the same reason a beacon is —
        // one chunk each, and losing it costs the whole feature the block exists for.
        for (Int2LongMap.Entry entry : ownerByNetwork.int2LongEntrySet()) {
            for (LongIterator links = wiring.stationsIn(entry.getIntKey()).iterator(); links.hasNext();) {
                long link = links.nextLong();
                BlockPos linkPos = BlockPos.of(link);
                LongSet chunks = wanted.computeIfAbsent(link, key -> new LongOpenHashSet());
                for (net.minecraft.core.Direction face : net.minecraft.core.Direction.values()) {
                    BlockPos neighbour = linkPos.relative(face);
                    chunks.add(ChunkPos.pack(neighbour.getX() >> 4, neighbour.getZ() >> 4));
                }
            }
        }

        if (overCap && !this.warnedOverCap) {
            this.warnedOverCap = true;
            VanillaStorage.LOGGER.warn(
                    "vstorage is holding its cap of {} chunks loaded in {}; the rest of the network will go"
                            + " offline as normal. Raise network.maxForcedChunks or turn forceLoadChunks off.",
                    cap,
                    level.dimension().identifier());
        } else if (!overCap) {
            this.warnedOverCap = false;
        }
        return wanted;
    }

    /**
     * Drops chunks until the set is down to {@code keep}, in a deterministic order.
     *
     * <p>Sorted, so the same network over the same cap keeps the same chunks every time rather than a different
     * arbitrary subset after each restart. Which corner of a base survives is not something this can be clever
     * about; being stable about it at least makes the result something a player can recognise and plan around.
     */
    private static void trimTo(LongSet chunks, int keep) {
        if (keep >= chunks.size()) {
            return;
        }
        LongArrayList ordered = new LongArrayList(chunks);
        ordered.sort(null);
        chunks.clear();
        for (int index = 0; index < Math.max(0, keep); index++) {
            chunks.add(ordered.getLong(index));
        }
    }

    // --------------------------------------------------------------- the tickets

    /** Adds what is newly wanted and gives back what is not, per owner. */
    private void apply(ServerLevel level, Long2ObjectMap<LongSet> wanted) {
        // Owners that have gone entirely: a hub that was mined, an uplink whose beacon came down.
        LongList gone = new LongArrayList();
        for (long owner : this.held.keySet()) {
            if (!wanted.containsKey(owner)) {
                gone.add(owner);
            }
        }
        for (int index = 0; index < gone.size(); index++) {
            long owner = gone.getLong(index);
            LongSet chunks = this.held.remove(owner);
            BlockPos ownerPos = BlockPos.of(owner);
            for (LongIterator it = chunks.iterator(); it.hasNext();) {
                this.ticket(level, ownerPos, it.nextLong(), false);
            }
        }

        for (Long2ObjectMap.Entry<LongSet> entry : wanted.long2ObjectEntrySet()) {
            long owner = entry.getLongKey();
            LongSet target = entry.getValue();
            LongSet current = this.held.get(owner);
            BlockPos ownerPos = BlockPos.of(owner);

            if (current == null) {
                for (LongIterator it = target.iterator(); it.hasNext();) {
                    this.ticket(level, ownerPos, it.nextLong(), true);
                }
                this.held.put(owner, new LongOpenHashSet(target));
                continue;
            }

            for (LongIterator it = target.iterator(); it.hasNext();) {
                long chunk = it.nextLong();
                if (!current.contains(chunk)) {
                    this.ticket(level, ownerPos, chunk, true);
                }
            }
            LongList release = new LongArrayList();
            for (LongIterator it = current.iterator(); it.hasNext();) {
                long chunk = it.nextLong();
                if (!target.contains(chunk)) {
                    release.add(chunk);
                }
            }
            for (int index = 0; index < release.size(); index++) {
                this.ticket(level, ownerPos, release.getLong(index), false);
            }
            current.clear();
            current.addAll(target);
        }
    }

    private void ticket(ServerLevel level, BlockPos owner, long chunk, boolean add) {
        controller.forceChunk(level, owner, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), add, NATURAL_SPAWNING);
    }

    private static long chunkOf(long packedPos) {
        return ChunkPos.pack(PackedPos.x(packedPos) >> 4, PackedPos.z(packedPos) >> 4);
    }

}
