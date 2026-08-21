package vstorage.network.graph;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

/**
 * The network's wiring: every trim, link, hub and access block in one level, and which of them are
 * connected to which.
 *
 * <p>Connectivity is structural and comes straight from {@link ComponentIndex}, so a network is exactly
 * one connected component of this graph (OVERVIEW §3.3). Two properties are worth being explicit about:
 *
 * <ul>
 *   <li><b>Chunk load state is not part of connectivity.</b> The graph is persisted, so a network stays
 *       one network while you walk away from it; being loaded gates whether a node can take part in item
 *       movement, not whether it is on the network. This is what lets offline clusters still be listed,
 *       greyed, with last-known contents (§3.3) instead of the network fragmenting behind you.</li>
 *   <li><b>Network ids are ephemeral.</b> They are {@link ComponentIndex} component ids, so a merge or a
 *       split renumbers them. Anything that has to survive — settings, reserves, a terminal's idea of
 *       which network it is looking at — keys off a <em>position</em>: the hub's for a network, the
 *       link's for a cluster.</li>
 * </ul>
 *
 * <p>Per-kind position sets are kept alongside the index because the interesting kinds are rare. A large
 * network is thousands of trims but a handful of hubs and at most a few hundred links, so "which hubs are
 * on this network" is a scan of a small set rather than a walk of a big component.
 *
 * <p>Not thread-safe; every caller is on the server thread.
 */
public final class WiringGraph {
    public static final int NO_NETWORK = ComponentIndex.NO_COMPONENT;

    private final ComponentIndex index = new ComponentIndex();
    private final Long2ObjectMap<NodeKind> kinds = new Long2ObjectOpenHashMap<>();

    /** Positions by kind, for the kinds small enough that scanning them beats walking a component. */
    private final LongSet hubs = new LongOpenHashSet();
    private final LongSet links = new LongOpenHashSet();
    private final LongSet terminals = new LongOpenHashSet();

    /** §4.11 — the wireless emitters, kept apart from the access blocks: a radius is not a place to stand. */
    private final LongSet resonators = new LongOpenHashSet();

    /** §4.11 — Beacon Uplinks. Separate from the Resonators because validating one costs a look at the world. */
    private final LongSet uplinks = new LongOpenHashSet();

    /** §4.11 — Echo Anchors. A set rather than a count because the Tuner overlay wants to point at them. */
    private final LongSet anchors = new LongOpenHashSet();

    /** §4.10 — Tool Links, so "what can this network open" is a set to read rather than a walk to make. */
    private final LongSet stations = new LongOpenHashSet();

    /**
     * OVERVIEW §10 — neighbour-update coalescing. Mutations record <em>positions</em> rather than network
     * ids, because ids renumber as further mutations land in the same tick; the ids are resolved once, at
     * {@link #flush()}. An explosion that breaks eighty trims therefore produces one rebuild.
     */
    private final LongSet dirtyPositions = new LongOpenHashSet();

    private final long[] neighborScratch = new long[PackedPos.FACE_COUNT];

    // Diagnostics for the Hub screen's Diagnostics tab (OVERVIEW §6, tab 6).
    private long placements;
    private long removals;
    private long flushes;

    // ---------------------------------------------------------------- queries

    public boolean contains(long pos) {
        return this.kinds.containsKey(pos);
    }

    /** The kind at {@code pos}, or {@code null} if no wiring node is there. */
    public NodeKind kindAt(long pos) {
        return this.kinds.get(pos);
    }

    /** The network containing {@code pos}, or {@link #NO_NETWORK} if it holds no wiring node. */
    public int networkAt(long pos) {
        return this.index.componentOf(pos);
    }

    /** True when both positions are wiring nodes on the same network. */
    public boolean sameNetwork(long a, long b) {
        return this.index.connected(a, b);
    }

    public LongSet nodesIn(int network) {
        return this.index.nodesIn(network);
    }

    public int sizeOf(int network) {
        return this.index.sizeOfComponent(network);
    }

    public int networkCount() {
        return this.index.componentCount();
    }

    public int nodeCount() {
        return this.index.nodeCount();
    }

    public int[] networkIds() {
        return this.index.componentIds();
    }

    /** Every wiring position in the level, whatever its kind. Live view; do not mutate. */
    public LongSet positions() {
        return this.kinds.keySet();
    }

    /** Positions of the given kind, level-wide. Live view; do not mutate. */
    public LongSet positionsOfKind(NodeKind kind) {
        return switch (kind) {
            case HUB -> this.hubs;
            case LINK -> this.links;
            case TERMINAL -> this.terminals;
            case RESONATOR -> this.resonators;
            case UPLINK -> this.uplinks;
            case ANCHOR -> this.anchors;
            case STATION -> this.stations;
            // Trims are the bulk of the graph and nothing needs them as a set, so they are not indexed
            // separately; ask the component instead.
            case TRIM -> throw new IllegalArgumentException("Trims are not indexed by kind");
        };
    }

    /** The hubs on {@code network} (OVERVIEW §3.3). Usually zero or one; more than one is a conflict. */
    public LongList hubsIn(int network) {
        return this.ofKindIn(this.hubs, network);
    }

    /** The Storage Links on {@code network} — one per adopted cluster (OVERVIEW §4.2). */
    public LongList linksIn(int network) {
        return this.ofKindIn(this.links, network);
    }

    /** The access blocks on {@code network} (OVERVIEW §4.4). */
    public LongList terminalsIn(int network) {
        return this.ofKindIn(this.terminals, network);
    }

    /** The wireless emitters on {@code network} (OVERVIEW §4.11). */
    public LongList resonatorsIn(int network) {
        return this.ofKindIn(this.resonators, network);
    }

    /** The Beacon Uplinks on {@code network} (OVERVIEW §4.11). Usually one; nothing forbids more. */
    public LongList uplinksIn(int network) {
        return this.ofKindIn(this.uplinks, network);
    }

    /** The Tool Links on {@code network} (OVERVIEW §4.10). One per adopted workstation, strictly 1:1. */
    public LongList stationsIn(int network) {
        return this.ofKindIn(this.stations, network);
    }

    /** Whether {@code network} carries an Echo Anchor (OVERVIEW §4.11). One is as good as ten. */
    public boolean hasAnchor(int network) {
        return this.countOfKindIn(this.anchors, network) > 0;
    }

    /** OVERVIEW §3.3 — the single-hub invariant, expressed as a status rather than a boolean. */
    public NetworkStatus statusOf(int network) {
        if (network == NO_NETWORK) {
            return NetworkStatus.INERT;
        }
        return NetworkStatus.forHubCount(this.countOfKindIn(this.hubs, network));
    }

    /**
     * The hubs to flag when {@code network} is in {@link NetworkStatus#HUB_CONFLICT}, or an empty list
     * when it is not. Every hub in the conflict is flagged, because there is no basis for picking one of
     * them as the legitimate owner.
     */
    public LongList conflictingHubs(int network) {
        LongList found = this.hubsIn(network);
        return found.size() > 1 ? found : LongList.of();
    }

    // ------------------------------------------------------------- mutations

    /**
     * Records a wiring block at {@code pos}, merging whatever networks it now bridges.
     *
     * @return {@code false} if a node was already recorded there, in which case nothing changed
     */
    public boolean place(long pos, NodeKind kind) {
        if (this.kinds.containsKey(pos)) {
            return false;
        }

        this.kinds.put(pos, kind);
        this.trackKind(pos, kind, true);
        this.index.add(pos);

        // The merged network is reachable from pos, so one dirty position covers every network that just
        // became part of it.
        this.dirtyPositions.add(pos);
        this.placements++;
        return true;
    }

    /**
     * Removes the wiring block at {@code pos}, splitting its network if that disconnected it.
     *
     * @return {@code false} if no node was recorded there, in which case nothing changed
     */
    public boolean remove(long pos) {
        NodeKind kind = this.kinds.remove(pos);
        if (kind == null) {
            return false;
        }

        this.trackKind(pos, kind, false);

        // Record the surviving neighbours before the removal: pos itself is about to stop resolving to a
        // network, and after a split the neighbours are what identify the pieces.
        PackedPos.neighbors(pos, this.neighborScratch);
        for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
            long neighbor = this.neighborScratch[i];
            if (this.kinds.containsKey(neighbor)) {
                this.dirtyPositions.add(neighbor);
            }
        }
        this.dirtyPositions.remove(pos);

        this.index.remove(pos);
        this.removals++;
        return true;
    }

    /** Changes the kind at {@code pos} without touching connectivity. */
    public boolean setKind(long pos, NodeKind kind) {
        NodeKind previous = this.kinds.get(pos);
        if (previous == null || previous == kind) {
            return false;
        }
        this.trackKind(pos, previous, false);
        this.kinds.put(pos, kind);
        this.trackKind(pos, kind, true);
        this.dirtyPositions.add(pos);
        return true;
    }

    /**
     * Resolves everything that changed since the last call into the set of networks that need derived
     * state recomputed, and clears the queue.
     *
     * <p>This is the coalescing point (OVERVIEW §10): call it once per tick. Positions whose node has
     * since been removed contribute nothing, so a place-then-break in the same tick costs one flush and
     * no rebuild.
     *
     * @return the current ids of the affected networks; never {@code null}, often empty
     */
    public IntSet flush() {
        this.flushes++;
        if (this.dirtyPositions.isEmpty()) {
            return IntSet.of();
        }

        IntSet networks = new IntOpenHashSet(4);
        for (LongIterator it = this.dirtyPositions.iterator(); it.hasNext();) {
            int network = this.index.componentOf(it.nextLong());
            if (network != NO_NETWORK) {
                networks.add(network);
            }
        }
        this.dirtyPositions.clear();
        return networks;
    }

    /** True when {@link #flush()} would report anything. */
    public boolean hasPendingUpdates() {
        return !this.dirtyPositions.isEmpty();
    }

    public void clear() {
        this.index.clear();
        this.kinds.clear();
        this.hubs.clear();
        this.links.clear();
        this.terminals.clear();
        this.resonators.clear();
        this.uplinks.clear();
        this.anchors.clear();
        this.stations.clear();
        this.dirtyPositions.clear();
    }

    // -------------------------------------------------------------- internals

    /**
     * Adds or removes {@code pos} from the per-kind set, if the kind has one. Trims deliberately do not:
     * they are the bulk of the graph and nothing needs them as a level-wide set, so indexing them would
     * be a second copy of the graph for no reader.
     */
    private void trackKind(long pos, NodeKind kind, boolean present) {
        LongSet set = switch (kind) {
            case HUB -> this.hubs;
            case LINK -> this.links;
            case TERMINAL -> this.terminals;
            case RESONATOR -> this.resonators;
            case UPLINK -> this.uplinks;
            case ANCHOR -> this.anchors;
            case STATION -> this.stations;
            case TRIM -> null;
        };
        if (set == null) {
            return;
        }
        if (present) {
            set.add(pos);
        } else {
            set.remove(pos);
        }
    }

    private LongList ofKindIn(LongSet candidates, int network) {
        if (network == NO_NETWORK || candidates.isEmpty()) {
            return LongList.of();
        }
        LongArrayList found = new LongArrayList(1);
        for (LongIterator it = candidates.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (this.index.componentOf(pos) == network) {
                found.add(pos);
            }
        }
        return found;
    }

    private int countOfKindIn(LongSet candidates, int network) {
        int count = 0;
        for (LongIterator it = candidates.iterator(); it.hasNext();) {
            if (this.index.componentOf(it.nextLong()) == network) {
                count++;
            }
        }
        return count;
    }

    // ------------------------------------------------------------ diagnostics

    public long placements() {
        return this.placements;
    }

    public long removals() {
        return this.removals;
    }

    public long flushes() {
        return this.flushes;
    }

    /** The underlying component index, exposed for its own diagnostics counters. */
    public ComponentIndex index() {
        return this.index;
    }
}
