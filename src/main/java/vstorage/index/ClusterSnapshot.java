package vstorage.index;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongMaps;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.List;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * What one cluster holds, as of the last time anything looked (OVERVIEW §10).
 *
 * <p>This is the "per-cluster slot snapshot" half of the index. It is deliberately <em>not</em> a copy of every
 * slot: three aggregates per item is everything routing and the terminal actually ask for, and keeping it that
 * small is what lets 512 clusters be re-diffed on a budget instead of allocating a slot array per scan.
 *
 * <ul>
 *   <li><b>counts</b> — the totals the terminal lists and the extract planner spends.</li>
 *   <li><b>mergeSpace</b> — how much more of an item fits into slots that <em>already hold it</em>. This is the
 *       whole of the insert top-up pass (§5.1), and it is why a drawer is found before a chest with no tag, no
 *       priority and no player decision involved.</li>
 *   <li><b>partialAmount</b> — how much sits in stacks that are not full, which is what
 *       {@code CONSOLIDATE} extraction prefers (§5.2) so a network slowly tidies itself.</li>
 * </ul>
 *
 * <p>Immutable. A rescan builds a new one and the old is compared against it to produce the terminal's delta,
 * so nothing has to reason about a snapshot changing while it is being read.
 *
 * <p><b>Offline clusters keep their last snapshot</b> (§3.3). Being unable to look is not the same as being
 * empty: the terminal lists the contents greyed and refuses to route through them, which is only possible
 * because the last-known figures are still here.
 */
public final class ClusterSnapshot {
    /** What a cluster with no reachable containers looks like. Shared, since it carries nothing. */
    public static final ClusterSnapshot EMPTY = new ClusterSnapshot(
            Object2LongMaps.emptyMap(),
            new Object2IntOpenHashMap<>(0),
            new Object2IntOpenHashMap<>(0),
            0,
            0,
            0);

    private final Object2LongMap<ItemResource> counts;
    private final Object2IntMap<ItemResource> mergeSpace;
    private final Object2IntMap<ItemResource> partialAmount;
    private final int freeSlots;
    private final int totalSlots;
    private final int containers;

    private ClusterSnapshot(
            Object2LongMap<ItemResource> counts,
            Object2IntMap<ItemResource> mergeSpace,
            Object2IntMap<ItemResource> partialAmount,
            int freeSlots,
            int totalSlots,
            int containers) {
        this.counts = counts;
        this.mergeSpace = mergeSpace;
        this.partialAmount = partialAmount;
        this.freeSlots = freeSlots;
        this.totalSlots = totalSlots;
        this.containers = containers;
    }

    /**
     * Reads a cluster's handlers into a snapshot.
     *
     * <p>One pass over every slot of every container, and the only place in the mod that walks a container's
     * contents. Everything downstream — routing, the terminal list, the Map tab's fill colour — reads the
     * aggregates rather than the world.
     */
    public static ClusterSnapshot of(List<ResourceHandler<ItemResource>> handlers) {
        if (handlers.isEmpty()) {
            return EMPTY;
        }

        Object2LongOpenHashMap<ItemResource> counts = new Object2LongOpenHashMap<>();
        Object2IntOpenHashMap<ItemResource> mergeSpace = new Object2IntOpenHashMap<>();
        Object2IntOpenHashMap<ItemResource> partialAmount = new Object2IntOpenHashMap<>();
        int freeSlots = 0;
        int totalSlots = 0;

        for (ResourceHandler<ItemResource> handler : handlers) {
            int size = handler.size();
            totalSlots += size;
            for (int index = 0; index < size; index++) {
                ItemResource resource = handler.getResource(index);
                if (resource.isEmpty()) {
                    freeSlots++;
                    continue;
                }

                int amount = handler.getAmountAsInt(index);
                counts.addTo(resource, amount);

                int capacity = handler.getCapacityAsInt(index, resource);
                if (amount < capacity) {
                    mergeSpace.addTo(resource, capacity - amount);
                    partialAmount.addTo(resource, amount);
                }
            }
        }

        return new ClusterSnapshot(counts, mergeSpace, partialAmount, freeSlots, totalSlots, handlers.size());
    }

    // ---------------------------------------------------------------- queries

    /** Every item this cluster holds, with totals. Live view; do not mutate. */
    public Object2LongMap<ItemResource> counts() {
        return this.counts;
    }

    public long countOf(ItemResource resource) {
        return this.counts.getLong(resource);
    }

    /** How much more of {@code resource} fits into slots that already hold it — the top-up pass's capacity. */
    public int mergeSpaceFor(ItemResource resource) {
        return this.mergeSpace.getInt(resource);
    }

    /** How much of {@code resource} sits in stacks that are not full. */
    public int partialAmountOf(ItemResource resource) {
        return this.partialAmount.getInt(resource);
    }

    public int freeSlots() {
        return this.freeSlots;
    }

    public int totalSlots() {
        return this.totalSlots;
    }

    /** How many containers were reachable when this was taken. */
    public int containers() {
        return this.containers;
    }

    public int usedSlots() {
        return this.totalSlots - this.freeSlots;
    }

    /** 0 to 1, for the Map tab's green-amber-red fill colouring (§6, tab 1). */
    public float fillFraction() {
        return this.totalSlots == 0 ? 0.0F : (float) this.usedSlots() / this.totalSlots;
    }

    public boolean isEmpty() {
        return this.counts.isEmpty();
    }

    /**
     * Whether two snapshots describe the same contents.
     *
     * <p>The diff scan calls this on every cluster it visits, so it compares the count map first: a container
     * whose contents did not change is the overwhelmingly common case, and it should cost one map comparison.
     */
    public boolean sameContentsAs(ClusterSnapshot other) {
        return this.freeSlots == other.freeSlots
                && this.totalSlots == other.totalSlots
                && this.counts.equals(other.counts)
                && this.mergeSpace.equals(other.mergeSpace)
                && this.partialAmount.equals(other.partialAmount);
    }
}
