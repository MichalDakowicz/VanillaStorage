package vstorage.network.graph;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import org.jspecify.annotations.Nullable;

/**
 * Cluster membership, cached per Storage Link with a dirty flag (OVERVIEW §10).
 *
 * <p>Container clusters are <em>not</em> kept in a persistent graph the way the wiring is, and that is a
 * deliberate asymmetry. Wiring blocks are ours, so their placement and removal are hooks we own exactly;
 * containers are vanilla and third-party blocks that pistons, other mods and world edits move around
 * without telling us. Mirroring all of that eagerly would be a correctness problem forever. So a cluster is
 * instead <em>derived on demand</em> by a bounded flood fill from its link, cached, and thrown away when
 * something near it changes. A chest placed against a wall costs one cluster rescan, not a network walk,
 * which is exactly the budget §10 asks for.
 *
 * <p>A cluster is keyed by its link's position, not by a component id: link positions survive the cluster
 * growing and shrinking, which is what lets per-cluster settings stay put while you build (§5.4).
 *
 * <p>Invalidation has to be cheap, because the game-facing hook for "some block changed" fires on ordinary
 * redstone traffic as well as on building. So cached clusters are indexed by the chunk sections they occupy
 * <em>dilated by one block</em> — every section a member touches, plus every section a member's face
 * neighbour touches. That dilation is what makes the hot path a single map lookup: a block change tests only
 * its own section, and if no cluster is registered there, no cluster can possibly be adjacent to it. Only
 * when the lookup hits does it pay for the exact test. A chunk load looks up one column.
 *
 * <p><b>Unloaded members are remembered, not dropped.</b> The scan may not force-load a chunk (§3.3), so it
 * stops at the loaded edge and is handed the previous membership to carry the rest forward. That is what
 * makes "offline — chunk not loaded, last-known contents" possible: walking away from half a chest room
 * must not make half the cluster cease to exist. {@link #invalidateInChunk} then re-derives it for real once
 * the chunk comes back.
 *
 * <p>Minecraft-free: the actual "what counts as a cluster member" rule arrives as a {@link MemberScanner},
 * so the tag lookups, capability checks and Tuner exclusions (§3.1) live on the game-facing side and this
 * class stays testable without a world.
 */
public final class ClusterCache {
    /** How many bits of a coordinate a chunk section spans. */
    private static final int SECTION_SHIFT = 4;

    /**
     * Enumerates the containers reachable from a link by face adjacency, applying whatever the current
     * rules say a cluster member is: the membership tag, the container capability, the blacklist, and the
     * per-container Tuner exclusions (OVERVIEW §3.1).
     */
    @FunctionalInterface
    public interface MemberScanner {
        /**
         * Writes the cluster adopted by the link at {@code linkPos} into {@code out}, which is empty on
         * entry. Writing nothing means the link touches no container and adopts no cluster.
         *
         * @param previousMembers the last known membership, empty on a first scan. A scan must not
         *                        force-load chunks, so members it cannot see are expected to be carried
         *                        over from here rather than forgotten.
         */
        void scan(long linkPos, LongSet previousMembers, LongSet out);
    }

    private final MemberScanner scanner;

    private final Long2ObjectMap<LongOpenHashSet> membersByLink = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<LongOpenHashSet> sectionsByLink = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<LongOpenHashSet> linksBySection = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<LongOpenHashSet> linksByChunk = new Long2ObjectOpenHashMap<>();

    private final LongSet dirtyLinks = new LongOpenHashSet();

    private final long[] neighborScratch = new long[PackedPos.FACE_COUNT];
    private final long[] dilationScratch = new long[PackedPos.FACE_COUNT];
    private final LongOpenHashSet currentSectionScratch = new LongOpenHashSet();
    private final LongOpenHashSet scanScratch = new LongOpenHashSet();

    /** Handed to the scanner as "no previous membership"; never mutated. */
    private static final LongOpenHashSet NO_MEMBERS = new LongOpenHashSet(0);

    // Diagnostics for the Hub screen's Diagnostics tab (OVERVIEW §6, tab 6).
    /**
     * Whether any cluster's membership has actually changed since somebody last asked.
     *
     * <p>Not "since a rescan happened": a rescan that finds the same chests is not a change, and a chunk that
     * loads and unloads repeatedly would otherwise report one every few seconds. The one reader is the chunk
     * keeper (§3.3), which walks every cluster to decide what to hold loaded and must not do that on a tick
     * where nothing moved.
     */
    private boolean membershipChanged;

    private long rescans;
    private long invalidations;
    private long membersScanned;

    public ClusterCache(MemberScanner scanner) {
        this.scanner = scanner;
    }

    // ---------------------------------------------------------------- queries

    /**
     * The containers in the cluster adopted by the link at {@code linkPos}, rescanning first if the entry
     * is missing or dirty.
     *
     * @return a live view of the cached set; empty when the link adopts nothing. Do not mutate, and do not
     *         hold across a rescan — the set is reused
     */
    public LongSet membersOf(long linkPos) {
        LongOpenHashSet cached = this.membersByLink.get(linkPos);
        if (cached != null && !this.dirtyLinks.contains(linkPos)) {
            return cached;
        }
        return this.rescan(linkPos, cached);
    }

    /** The cluster's container count, rescanning if needed. */
    public int sizeOf(long linkPos) {
        return this.membersOf(linkPos).size();
    }

    /** True when the link has a cached cluster that is still believed current. */
    public boolean isFresh(long linkPos) {
        return this.membersByLink.containsKey(linkPos) && !this.dirtyLinks.contains(linkPos);
    }

    public boolean isDirty(long linkPos) {
        return this.dirtyLinks.contains(linkPos);
    }

    public int cachedClusterCount() {
        return this.membersByLink.size();
    }

    public int dirtyCount() {
        return this.dirtyLinks.size();
    }

    // ----------------------------------------------------------- invalidation

    /** Marks one cluster for rescan on next use. */
    public void invalidate(long linkPos) {
        if (this.membersByLink.containsKey(linkPos) && this.dirtyLinks.add(linkPos)) {
            this.invalidations++;
        }
    }

    /**
     * Marks every cached cluster that {@code blockPos} could belong to, or could have just joined, for
     * rescan.
     *
     * <p>The test covers {@code blockPos} itself and its six face neighbours, which is what makes one call
     * correct for both directions: a container being <em>removed</em> is in some cluster's member set,
     * while a container being <em>placed</em> is not yet in any, but is adjacent to a member of the cluster
     * it just joined.
     *
     * <p><b>The link's own position counts as much as its members do.</b> A cluster whose containers were all
     * broken has an empty member set and therefore touches nothing, so a member test alone could never bring it
     * back — the chest you put back where you took one from would be invisible forever, and a link placed
     * before its containers would never see them arrive. Testing the link position as well is what makes an
     * empty cluster recoverable, and it costs one comparison on a path that has already missed for every block
     * change that is not near a link.
     */
    public void invalidateAt(long blockPos) {
        if (this.linksBySection.isEmpty()) {
            return;
        }

        // One lookup, and for the overwhelming majority of block changes on a server it misses and we are
        // done. The index is dilated by a block precisely so that this single section is enough.
        LongOpenHashSet candidates = this.linksBySection.get(sectionOf(blockPos));
        if (candidates == null) {
            return;
        }

        PackedPos.neighbors(blockPos, this.neighborScratch);
        for (LongIterator it = candidates.iterator(); it.hasNext();) {
            long linkPos = it.nextLong();
            if (this.dirtyLinks.contains(linkPos)) {
                continue;
            }
            LongOpenHashSet members = this.membersByLink.get(linkPos);
            if (this.touchesScratchNeighborhood(linkPos, members, blockPos)) {
                this.dirtyLinks.add(linkPos);
                this.invalidations++;
            }
        }
    }

    /**
     * Marks every cached cluster reaching into the given chunk column for rescan (OVERVIEW §3.3, §1.7).
     *
     * <p>A scan stops at unloaded chunks and carries their members over unverified, so the moment a chunk
     * is back the clusters that reach into it have to be re-derived — otherwise a chest broken before the
     * chunk unloaded, or one added by another mod's world generation, would stay in the network forever.
     */
    public void invalidateInChunk(int chunkX, int chunkZ) {
        LongOpenHashSet inChunk = this.linksByChunk.get(chunkKey(chunkX, chunkZ));
        if (inChunk == null) {
            return;
        }
        for (LongIterator it = inChunk.iterator(); it.hasNext();) {
            if (this.dirtyLinks.add(it.nextLong())) {
                this.invalidations++;
            }
        }
    }

    /** Marks every cached cluster for rescan. For an explicit rescan command, not for ordinary edits. */
    public void invalidateAll() {
        for (LongIterator it = this.membersByLink.keySet().iterator(); it.hasNext();) {
            if (this.dirtyLinks.add(it.nextLong())) {
                this.invalidations++;
            }
        }
    }

    /** Drops the cluster entirely, for when its link is gone. */
    /**
     * Whether membership changed since the last call, clearing the flag.
     *
     * <p>Consuming rather than peeking, so the caller cannot forget to reset it and there is exactly one
     * reader. A second reader would need its own flag rather than a share of this one.
     */
    public boolean consumeMembershipChanged() {
        boolean changed = this.membershipChanged;
        this.membershipChanged = false;
        return changed;
    }

    public void forget(long linkPos) {
        this.membershipChanged = true;
        if (this.membersByLink.remove(linkPos) == null) {
            return;
        }
        this.dirtyLinks.remove(linkPos);
        this.unregisterLocations(linkPos);
    }

    public void clear() {
        this.membersByLink.clear();
        this.sectionsByLink.clear();
        this.linksBySection.clear();
        this.linksByChunk.clear();
        this.dirtyLinks.clear();
    }

    // -------------------------------------------------------------- internals

    private LongSet rescan(long linkPos, LongOpenHashSet existing) {
        LongOpenHashSet previous = existing == null ? NO_MEMBERS : existing;

        LongOpenHashSet scanned = this.scanScratch;
        scanned.clear();
        this.scanner.scan(linkPos, previous, scanned);

        LongOpenHashSet members = existing;
        if (members == null) {
            members = new LongOpenHashSet(scanned);
            this.membersByLink.put(linkPos, members);
            this.membershipChanged = true;
        } else {
            // Compared before it is overwritten, because "these are the same chests as last time" is the common
            // case and the whole value of the flag is that it stays false through it.
            this.membershipChanged |= !members.equals(scanned);
            members.clear();
            members.addAll(scanned);
        }

        this.dirtyLinks.remove(linkPos);
        this.rescans++;
        this.membersScanned += members.size();

        this.registerLocations(linkPos, members);
        return members;
    }

    private void registerLocations(long linkPos, LongSet members) {
        LongOpenHashSet sections = this.sectionsByLink.get(linkPos);
        if (sections == null) {
            sections = new LongOpenHashSet(1);
            this.sectionsByLink.put(linkPos, sections);
        }

        // Dilate by one block: every section the cluster occupies, plus every section a face neighbour of a
        // member falls in. A container placed against the cluster is then always found by its own section.
        LongOpenHashSet current = this.currentSectionScratch;
        current.clear();
        this.addDilatedSections(current, linkPos);
        for (LongIterator it = members.iterator(); it.hasNext();) {
            this.addDilatedSections(current, it.nextLong());
        }

        // Diffing rather than rebuilding keeps a rescan of an unchanged cluster free of map churn, which
        // matters because an unchanged rescan is the common case.
        for (LongIterator it = sections.iterator(); it.hasNext();) {
            long section = it.nextLong();
            if (!current.contains(section)) {
                remove(this.linksBySection, section, linkPos);
                remove(this.linksByChunk, chunkOfSection(section), linkPos);
            }
        }
        for (LongIterator it = current.iterator(); it.hasNext();) {
            long section = it.nextLong();
            if (!sections.contains(section)) {
                add(this.linksBySection, section, linkPos);
                add(this.linksByChunk, chunkOfSection(section), linkPos);
            }
        }

        sections.clear();
        sections.addAll(current);
    }

    private void unregisterLocations(long linkPos) {
        LongOpenHashSet sections = this.sectionsByLink.remove(linkPos);
        if (sections == null) {
            return;
        }
        for (LongIterator it = sections.iterator(); it.hasNext();) {
            long section = it.nextLong();
            remove(this.linksBySection, section, linkPos);
            remove(this.linksByChunk, chunkOfSection(section), linkPos);
        }
    }

    /** Adds the section holding {@code pos} and the sections holding each of its face neighbours. */
    private void addDilatedSections(LongSet out, long pos) {
        out.add(sectionOf(pos));
        PackedPos.neighbors(pos, this.dilationScratch);
        for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
            out.add(sectionOf(this.dilationScratch[i]));
        }
    }

    private static void add(Long2ObjectMap<LongOpenHashSet> map, long key, long value) {
        map.computeIfAbsent(key, ignored -> new LongOpenHashSet(1)).add(value);
    }

    private static void remove(Long2ObjectMap<LongOpenHashSet> map, long key, long value) {
        LongOpenHashSet bucket = map.get(key);
        if (bucket == null) {
            return;
        }
        bucket.remove(value);
        if (bucket.isEmpty()) {
            map.remove(key);
        }
    }

    /**
     * True when the cluster — its link or any member — holds {@code blockPos} or one of its face neighbours.
     *
     * <p>Reads {@link #neighborScratch}, so it is only valid straight after the {@code neighbors} call in
     * {@link #invalidateAt}.
     */
    private boolean touchesScratchNeighborhood(long linkPos, @Nullable LongSet members, long blockPos) {
        if (linkPos == blockPos) {
            return true;
        }
        for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
            if (linkPos == this.neighborScratch[i]) {
                return true;
            }
        }
        if (members == null) {
            return false;
        }
        if (members.contains(blockPos)) {
            return true;
        }
        for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
            if (members.contains(this.neighborScratch[i])) {
                return true;
            }
        }
        return false;
    }

    /** The chunk-section key a position falls in, packed the same way positions are. */
    static long sectionOf(long pos) {
        return PackedPos.of(
                PackedPos.x(pos) >> SECTION_SHIFT,
                PackedPos.y(pos) >> SECTION_SHIFT,
                PackedPos.z(pos) >> SECTION_SHIFT);
    }

    /** The chunk-column key for a section key: the same coordinates with the vertical dropped. */
    static long chunkOfSection(long section) {
        return PackedPos.of(PackedPos.x(section), 0, PackedPos.z(section));
    }

    static long chunkKey(int chunkX, int chunkZ) {
        return PackedPos.of(chunkX, 0, chunkZ);
    }

    // ------------------------------------------------------------ diagnostics

    /** How many times a cluster has been flood-filled. The number §10's budget is really about. */
    public long rescans() {
        return this.rescans;
    }

    public long invalidations() {
        return this.invalidations;
    }

    /** Total containers visited across all rescans, for an average cluster size. */
    public long membersScanned() {
        return this.membersScanned;
    }

    /** Sections currently holding at least one cached cluster. */
    public int indexedSectionCount() {
        return this.linksBySection.size();
    }
}
