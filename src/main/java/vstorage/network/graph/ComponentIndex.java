package vstorage.network.graph;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;

/**
 * Incrementally maintained connected components over a dynamic set of block positions, where two
 * positions are adjacent when they share a block face.
 *
 * <p>This is the structure both levels of the network rest on: once for containers (which yields
 * clusters, OVERVIEW §3.1) and once for the network-carrying blocks — trims, links, the hub, access
 * blocks (OVERVIEW §3.2). It is Minecraft-free on purpose so its behaviour and cost can be tested
 * without booting the game.
 *
 * <p>Cost model (OVERVIEW §10):
 * <ul>
 *   <li><b>Adding</b> a position is a weighted merge of the at most six neighbouring components:
 *       O(size of the smaller components moved), never a traversal of the whole graph.</li>
 *   <li><b>Removing</b> a position first tries to prove that nothing split, by walking outward from
 *       one former neighbour only until every other former neighbour has been reached. For the
 *       overwhelmingly common case — breaking a block off the side of a mass — that walk terminates
 *       after a handful of nodes. Only when the proof fails is the component repartitioned, and even
 *       then the work is bounded by that one component rather than by the network.</li>
 * </ul>
 *
 * <p>Not thread-safe, and deliberately so: scratch buffers are instance fields, and every caller is
 * on the server thread.
 *
 * <p>Component ids are internal and <em>ephemeral</em> — a split or merge can renumber them. Nothing
 * user-facing may key off them; per-cluster settings are anchored to the Storage Link's position
 * instead, which is what lets a cluster grow and shrink without losing its configuration.
 */
public final class ComponentIndex {
    /**
     * Whether two adjacent positions are actually joined (OVERVIEW §3.2, §13 Q4).
     *
     * <p>Touching is the default rule and the only one the graph cares about by itself. Colour segregation is
     * expressed here rather than as a special case inside the walks: every place adjacency is decided goes
     * through this, so "differently-coloured trims do not connect" is true for merging, for splitting, and for
     * the re-walk after a removal, without three implementations that could disagree.
     */
    @FunctionalInterface
    public interface ConnectionRule {
        ConnectionRule ALWAYS = (a, b) -> true;

        boolean connects(long a, long b);
    }

    private ConnectionRule rule = ConnectionRule.ALWAYS;

    /** Replaces the adjacency rule. Changing it does not re-partition anything by itself. */
    public void setConnectionRule(ConnectionRule rule) {
        this.rule = rule == null ? ConnectionRule.ALWAYS : rule;
    }
    /** Returned by {@link #componentOf(long)} for a position that is not in the index. */
    public static final int NO_COMPONENT = -1;

    private final Long2IntMap posToComponent = new Long2IntOpenHashMap();
    private final Int2ObjectMap<LongOpenHashSet> componentNodes = new Int2ObjectOpenHashMap<>();

    private int nextComponentId;

    // Scratch state, reused so that the hot paths do not allocate.
    private final long[] neighborScratch = new long[PackedPos.FACE_COUNT];
    private final long[] presentNeighbors = new long[PackedPos.FACE_COUNT];
    private final int[] neighborComponents = new int[PackedPos.FACE_COUNT];
    private final long[] walkScratch = new long[PackedPos.FACE_COUNT];
    private final LongArrayList walkQueue = new LongArrayList();
    private final LongOpenHashSet walkVisited = new LongOpenHashSet();

    // Diagnostics, surfaced by the Hub screen's Diagnostics tab (OVERVIEW §6, tab 6).
    private long merges;
    private long splits;
    private long nodesWalked;
    private int lastWalkNodes;

    public ComponentIndex() {
        this.posToComponent.defaultReturnValue(NO_COMPONENT);
    }

    // ---------------------------------------------------------------- queries

    public boolean contains(long pos) {
        return this.posToComponent.containsKey(pos);
    }

    /** The component containing {@code pos}, or {@link #NO_COMPONENT} if it is not indexed. */
    public int componentOf(long pos) {
        return this.posToComponent.get(pos);
    }

    /** True when both positions are indexed and reachable from one another. */
    public boolean connected(long a, long b) {
        int componentA = this.componentOf(a);
        return componentA != NO_COMPONENT && componentA == this.componentOf(b);
    }

    /** The positions in {@code component}, or an empty set if there is no such component. */
    public LongSet nodesIn(int component) {
        LongOpenHashSet nodes = this.componentNodes.get(component);
        return nodes == null ? LongSet.of() : nodes;
    }

    public int sizeOfComponent(int component) {
        LongOpenHashSet nodes = this.componentNodes.get(component);
        return nodes == null ? 0 : nodes.size();
    }

    public int nodeCount() {
        return this.posToComponent.size();
    }

    public int componentCount() {
        return this.componentNodes.size();
    }

    /** All live component ids. */
    public int[] componentIds() {
        return this.componentNodes.keySet().toIntArray();
    }

    public LongSet nodes() {
        return this.posToComponent.keySet();
    }

    // ------------------------------------------------------------- mutations

    /**
     * Adds a position, merging whatever components it now bridges.
     *
     * @return {@code false} if the position was already present, in which case nothing changed
     */
    public boolean add(long pos) {
        if (this.posToComponent.containsKey(pos)) {
            return false;
        }

        int distinctCount = this.collectNeighborComponents(pos);

        if (distinctCount == 0) {
            int component = this.nextComponentId++;
            LongOpenHashSet nodes = new LongOpenHashSet();
            nodes.add(pos);
            this.componentNodes.put(component, nodes);
            this.posToComponent.put(pos, component);
            return true;
        }

        // Merge into the largest neighbouring component so the total work stays amortised.
        int target = this.neighborComponents[0];
        int targetSize = this.sizeOfComponent(target);
        for (int i = 1; i < distinctCount; i++) {
            int candidate = this.neighborComponents[i];
            int candidateSize = this.sizeOfComponent(candidate);
            if (candidateSize > targetSize) {
                target = candidate;
                targetSize = candidateSize;
            }
        }

        LongOpenHashSet targetNodes = this.componentNodes.get(target);
        targetNodes.add(pos);
        this.posToComponent.put(pos, target);

        for (int i = 0; i < distinctCount; i++) {
            int source = this.neighborComponents[i];
            if (source == target) {
                continue;
            }
            LongOpenHashSet sourceNodes = this.componentNodes.remove(source);
            for (LongIterator it = sourceNodes.iterator(); it.hasNext();) {
                long moved = it.nextLong();
                targetNodes.add(moved);
                this.posToComponent.put(moved, target);
            }
            this.merges++;
        }

        return true;
    }

    /**
     * Removes a position, splitting its component if that removal disconnected it.
     *
     * @return {@code false} if the position was not present, in which case nothing changed
     */
    public boolean remove(long pos) {
        int component = this.posToComponent.remove(pos);
        if (component == NO_COMPONENT) {
            return false;
        }

        LongOpenHashSet nodes = this.componentNodes.get(component);
        nodes.remove(pos);
        if (nodes.isEmpty()) {
            this.componentNodes.remove(component);
            this.lastWalkNodes = 0;
            return true;
        }

        int neighborCount = this.collectPresentNeighbors(pos);
        if (neighborCount <= 1) {
            // A leaf cannot disconnect what is left behind.
            this.lastWalkNodes = 0;
            return true;
        }

        // Try to prove no split happened: walk from one former neighbour and see whether all the
        // others are still reachable. This is the early-out that keeps ordinary building cheap.
        boolean stillConnected = this.walkReachesAll(this.presentNeighbors[0], nodes, neighborCount);
        if (stillConnected) {
            return true;
        }

        this.repartition(component, nodes);
        return true;
    }

    // -------------------------------------------------------------- internals

    /** Fills {@link #neighborComponents} with the distinct components adjacent to {@code pos}. */
    private int collectNeighborComponents(long pos) {
        PackedPos.neighbors(pos, this.neighborScratch);
        int distinctCount = 0;
        for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
            long neighbor = this.neighborScratch[i];
            int component = this.posToComponent.get(neighbor);
            if (component == NO_COMPONENT || !this.rule.connects(pos, neighbor)) {
                continue;
            }
            boolean seen = false;
            for (int j = 0; j < distinctCount; j++) {
                if (this.neighborComponents[j] == component) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                this.neighborComponents[distinctCount++] = component;
            }
        }
        return distinctCount;
    }

    /** Fills {@link #presentNeighbors} with the indexed neighbours of {@code pos}. */
    private int collectPresentNeighbors(long pos) {
        PackedPos.neighbors(pos, this.neighborScratch);
        int count = 0;
        for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
            long neighbor = this.neighborScratch[i];
            if (this.posToComponent.containsKey(neighbor) && this.rule.connects(pos, neighbor)) {
                this.presentNeighbors[count++] = neighbor;
            }
        }
        return count;
    }

    /**
     * Walks {@code domain} outward from {@code start}, stopping as soon as every entry of
     * {@link #presentNeighbors} below {@code targetCount} has been reached.
     *
     * @return true when all targets were reached, i.e. the component did not split
     */
    private boolean walkReachesAll(long start, LongSet domain, int targetCount) {
        this.walkVisited.clear();
        this.walkQueue.clear();
        this.walkVisited.add(start);
        this.walkQueue.add(start);

        int remainingTargets = targetCount - 1; // presentNeighbors[0] == start
        int walked = 0;
        long[] scratch = this.walkScratch;

        while (!this.walkQueue.isEmpty()) {
            long current = this.walkQueue.removeLong(this.walkQueue.size() - 1);
            walked++;

            PackedPos.neighbors(current, scratch);
            for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
                long next = scratch[i];
                if (!domain.contains(next) || !this.rule.connects(current, next) || !this.walkVisited.add(next)) {
                    continue;
                }
                this.walkQueue.add(next);
                for (int t = 1; t < targetCount; t++) {
                    if (this.presentNeighbors[t] == next) {
                        remainingTargets--;
                        break;
                    }
                }
            }

            if (remainingTargets == 0) {
                this.nodesWalked += walked;
                this.lastWalkNodes = walked;
                return true;
            }
        }

        this.nodesWalked += walked;
        this.lastWalkNodes = walked;
        return false;
    }

    /**
     * Splits {@code nodes} into its actual connected groups. The largest group keeps
     * {@code component} so that the common "chip a corner off a big mass" case renumbers the small
     * side rather than the big one.
     */
    private void repartition(int component, LongOpenHashSet nodes) {
        List<LongOpenHashSet> groups = new ArrayList<>(2);
        LongOpenHashSet unassigned = new LongOpenHashSet(nodes);
        long[] scratch = this.walkScratch;

        while (!unassigned.isEmpty()) {
            long seed = unassigned.iterator().nextLong();
            LongOpenHashSet group = new LongOpenHashSet();
            this.walkQueue.clear();
            this.walkQueue.add(seed);
            group.add(seed);
            unassigned.remove(seed);

            while (!this.walkQueue.isEmpty()) {
                long current = this.walkQueue.removeLong(this.walkQueue.size() - 1);
                PackedPos.neighbors(current, scratch);
                for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
                    long next = scratch[i];
                    if (this.rule.connects(current, next) && unassigned.remove(next)) {
                        group.add(next);
                        this.walkQueue.add(next);
                    }
                }
            }

            groups.add(group);
        }

        int largest = 0;
        for (int i = 1; i < groups.size(); i++) {
            if (groups.get(i).size() > groups.get(largest).size()) {
                largest = i;
            }
        }

        this.componentNodes.put(component, groups.get(largest));
        for (int i = 0; i < groups.size(); i++) {
            if (i == largest) {
                continue;
            }
            int fresh = this.nextComponentId++;
            LongOpenHashSet group = groups.get(i);
            this.componentNodes.put(fresh, group);
            for (LongIterator it = group.iterator(); it.hasNext();) {
                this.posToComponent.put(it.nextLong(), fresh);
            }
            this.splits++;
        }

        this.nodesWalked += nodes.size();
    }

    // ------------------------------------------------------------ diagnostics

    public long merges() {
        return this.merges;
    }

    public long splits() {
        return this.splits;
    }

    /** Total nodes visited by all reachability walks so far. */
    public long nodesWalked() {
        return this.nodesWalked;
    }

    /** Nodes visited by the most recent removal's reachability walk. */
    public int lastWalkNodes() {
        return this.lastWalkNodes;
    }

    public void clear() {
        this.posToComponent.clear();
        this.componentNodes.clear();
        this.nextComponentId = 0;
        this.merges = 0;
        this.splits = 0;
        this.nodesWalked = 0;
        this.lastWalkNodes = 0;
    }
}
