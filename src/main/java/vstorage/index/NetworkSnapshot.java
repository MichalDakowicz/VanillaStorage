package vstorage.index;

import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.network.NetworkGraphData;
import vstorage.network.sync.NetworkItemEntry;
import vstorage.routing.NetworkRouter;

/**
 * "What does this network hold", as a list a screen can be sent (OVERVIEW §7, §3.3).
 *
 * <p>Summed from the per-link snapshots the index already keeps, never by reading containers: a snapshot is what
 * the staggered diff scan maintains (§10), and asking the world instead would make opening a screen cost a walk
 * of every chest in the base.
 *
 * <p><b>Offline clusters are counted, not skipped.</b> §3.3 says they stay listed with their last-known contents,
 * greyed — so the offline share of each item is tracked separately, which is what lets a row grey exactly the
 * part that cannot be withdrawn instead of hiding the item or pretending all of it is available.
 *
 * <p>Extracted from {@code TerminalMenu} when the backpack strip (§9.1) needed the same answer. One
 * implementation rather than two, because "how much of this is offline" is the kind of detail that quietly
 * diverges between copies and then only disagrees in the case nobody tests.
 */
public final class NetworkSnapshot {
    private NetworkSnapshot() {}

    /** Sums a network's per-link snapshots, splitting out what is currently unreachable. */
    public static void collect(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            Object2LongOpenHashMap<ItemResource> total,
            Object2LongOpenHashMap<ItemResource> offline) {
        LongList links = data.wiring().linksIn(network);
        for (int i = 0; i < links.size(); i++) {
            long linkPos = links.getLong(i);
            LongSet members = data.clusters().membersOf(linkPos);
            boolean online = !members.isEmpty() && ClusterAccess.onlineCount(level, members) > 0;
            for (Object2LongMap.Entry<ItemResource> entry :
                    data.index().snapshotOf(linkPos).counts().object2LongEntrySet()) {
                total.addTo(entry.getKey(), entry.getLongValue());
                if (!online) {
                    offline.addTo(entry.getKey(), entry.getLongValue());
                }
            }
        }
    }

    /** The whole list, as rows. Unordered and unfiltered: sorting and search are the client's job (§10). */
    public static List<NetworkItemEntry> rows(
            NetworkGraphData data,
            int network,
            Object2LongMap<ItemResource> current,
            Object2LongMap<ItemResource> offline) {
        List<NetworkItemEntry> entries = new ArrayList<>(current.size());
        for (Object2LongMap.Entry<ItemResource> entry : current.object2LongEntrySet()) {
            entries.add(row(data, network, entry.getKey(), entry.getLongValue(), offline));
        }
        return entries;
    }

    /** One row, with its reserve (§5.3) and its offline share attached. */
    public static NetworkItemEntry row(
            NetworkGraphData data,
            int network,
            ItemResource resource,
            long count,
            Object2LongMap<ItemResource> offline) {
        return new NetworkItemEntry(
                resource, count, NetworkRouter.reserveOf(data, network, resource), offline.getLong(resource));
    }

    /** Collect and flatten in one call, for a caller that only ever wants the whole list. */
    public static List<NetworkItemEntry> of(ServerLevel level, NetworkGraphData data, int network) {
        Object2LongOpenHashMap<ItemResource> current = new Object2LongOpenHashMap<>();
        Object2LongOpenHashMap<ItemResource> offline = new Object2LongOpenHashMap<>();
        collect(level, data, network, current, offline);
        return rows(data, network, current, offline);
    }
}
