package vstorage.index;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * The item index (OVERVIEW §10) — "index, not polling", one {@link ClusterSnapshot} per cluster and an
 * aggregate summed from them on demand.
 *
 * <p>Per level rather than per network, keyed by link position, because network ids renumber whenever the
 * wiring changes and a snapshot must not be thrown away because somebody extended a trim run. Aggregation
 * walks a network's links, which is a few hundred map merges at worst and only happens when something actually
 * changed.
 *
 * <p><b>Two ways in, and the asymmetry is the whole design:</b>
 *
 * <ul>
 *   <li>Our own operations call {@link #refresh} on exactly the cluster they touched, synchronously. That is
 *       free and always correct — the index cannot be stale about a move we made ourselves.</li>
 *   <li>Everything else — a player emptying a chest by hand, a hopper, another mod — is caught by
 *       {@link IndexScanner}'s staggered diff scan on a budget. Late, never lost.</li>
 * </ul>
 *
 * <p>{@link #version()} is what open terminals watch. It counts <em>changes</em>, not scans, so a network where
 * nothing is happening produces no packets at all however often it is scanned (§10: "no work at all happens for
 * a network with no open terminal and no active automation node" — this is the other half, no traffic for a
 * network where nothing moved).
 */
public final class NetworkItemIndex {
    private final Long2ObjectMap<ClusterSnapshot> byLink = new Long2ObjectOpenHashMap<>();

    private long version;

    // Diagnostics for the Hub screen's Diagnostics tab (§6, tab 6).
    private long refreshes;
    private long changes;

    /** What a cluster last held. Never null: a cluster nobody has scanned yet is empty, not absent. */
    public ClusterSnapshot snapshotOf(long linkPos) {
        ClusterSnapshot snapshot = this.byLink.get(linkPos);
        return snapshot == null ? ClusterSnapshot.EMPTY : snapshot;
    }

    public boolean hasSnapshot(long linkPos) {
        return this.byLink.containsKey(linkPos);
    }

    /**
     * Re-reads one cluster's containers.
     *
     * <p>Called synchronously after any move this mod makes, and by the diff scan for everyone else's moves.
     *
     * @return {@code true} when the contents differ from the last snapshot, which is the only case that costs
     *         anything downstream
     */
    public boolean refresh(ServerLevel level, long linkPos, LongSet members) {
        this.refreshes++;

        List<ResourceHandler<ItemResource>> handlers = ClusterAccess.handlers(level, members, false);
        if (handlers.isEmpty() && !members.isEmpty()) {
            // Every member is in an unloaded chunk. The cluster is offline, not empty, so the last snapshot
            // stands (§3.3) — overwriting it here is exactly how walking away from a chest room would make the
            // terminal claim it had emptied itself.
            return false;
        }

        ClusterSnapshot fresh = ClusterSnapshot.of(handlers);
        ClusterSnapshot previous = this.byLink.get(linkPos);
        if (previous != null && previous.sameContentsAs(fresh)) {
            return false;
        }

        this.byLink.put(linkPos, fresh);
        this.version++;
        this.changes++;
        return true;
    }

    /** Drops a cluster's snapshot, for when its link is gone. */
    public void forget(long linkPos) {
        if (this.byLink.remove(linkPos) != null) {
            this.version++;
        }
    }

    public void clear() {
        this.byLink.clear();
        this.version++;
    }

    /**
     * The network-wide item totals across {@code links} (§10, "each network keeps an aggregate item map").
     *
     * <p>Includes offline clusters with their last-known contents, because the terminal lists them greyed
     * rather than hiding them (§3.3). Routing asks per cluster instead, so it never acts on those figures.
     */
    public Object2LongMap<ItemResource> aggregate(LongList links) {
        Object2LongOpenHashMap<ItemResource> total = new Object2LongOpenHashMap<>();
        for (int i = 0; i < links.size(); i++) {
            ClusterSnapshot snapshot = this.byLink.get(links.getLong(i));
            if (snapshot == null) {
                continue;
            }
            for (Object2LongMap.Entry<ItemResource> entry : snapshot.counts().object2LongEntrySet()) {
                total.addTo(entry.getKey(), entry.getLongValue());
            }
        }
        return total;
    }

    /** How much of one item a network holds, without building the whole aggregate. */
    public long totalOf(LongList links, ItemResource resource) {
        long total = 0;
        for (int i = 0; i < links.size(); i++) {
            ClusterSnapshot snapshot = this.byLink.get(links.getLong(i));
            if (snapshot != null) {
                total += snapshot.countOf(resource);
            }
        }
        return total;
    }

    /**
     * Bumped whenever any snapshot changed. An open terminal keeps the value it last synced at and does nothing
     * until this moves.
     */
    public long version() {
        return this.version;
    }

    /** Marks the index changed without a rescan, for edits whose effect is not in a container's contents. */
    public void bumpVersion() {
        this.version++;
    }

    public int trackedClusterCount() {
        return this.byLink.size();
    }

    // ------------------------------------------------------------ diagnostics

    /** How many times a cluster has been read. The number the scan budget is about. */
    public long refreshes() {
        return this.refreshes;
    }

    /** How many of those reads found anything different. The number that costs network traffic. */
    public long changes() {
        return this.changes;
    }
}
