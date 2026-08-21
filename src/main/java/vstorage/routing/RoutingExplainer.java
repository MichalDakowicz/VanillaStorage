package vstorage.routing;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.index.ClusterAccess;
import vstorage.index.ClusterSnapshot;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.sync.FlowEntry;
import vstorage.settings.ClusterSettings;

/**
 * "Where does this go?" — the answer behind the Flow tab (OVERVIEW §6, tab 3).
 *
 * <p>The point of the tab is that priority tuning becomes a thing you can <em>see</em> rather than guess at, so
 * the explanation has to be the real decision and not a second implementation of it that agrees most of the
 * time. That is why the winners come from {@link NetworkRouter} run in simulate mode: the chosen clusters and
 * their amounts are literally what a deposit would have done, down to the pass that claimed each one.
 *
 * <p>What this class adds on top is the half the router throws away — <em>why not</em> for every cluster that
 * did not win. A router only has to know which clusters qualify; a player asking "why is my drawer being
 * skipped" needs to hear "its filter rejects it", and that reason exists nowhere else.
 *
 * <p>Simulation means nothing here moves an item. Called on a click, never on a tick (§10).
 */
public final class RoutingExplainer {
    private RoutingExplainer() {}

    /** How much the explanation reasons about when nobody said: one stack. */
    public static int defaultAmount(ItemResource resource) {
        return Math.max(1, resource.getMaxStackSize());
    }

    /**
     * The amount to simulate, from what the player asked about.
     *
     * <p>Clamped rather than trusted: the number arrives from a client packet, and simulating a routing run for
     * two billion items would be a denial of service written in one integer. A shulker box's worth is well past
     * anything a player can hold in one stack and still a bounded amount of arithmetic.
     */
    public static int clampAmount(ItemResource resource, int requested) {
        return Math.clamp(requested, 1, Math.max(defaultAmount(resource), 1_728));
    }

    /**
     * Explains where {@code resource} would be stored (§5.1).
     *
     * @return one entry per cluster on the network, winners first, then also-rans, then the ones that were
     *         never in the running with the rule that excluded them
     */
    public static List<FlowEntry> explainInsert(
            ServerLevel level, NetworkGraphData data, int network, ItemResource resource, int amount) {
        if (resource.isEmpty() || data.statusOf(network) != NetworkStatus.ACTIVE) {
            return List.of();
        }

        NetworkRouter.Result simulated = NetworkRouter.insert(level, data, network, resource, amount, true);
        Long2ObjectMap<RoutingStep> winners = byCluster(simulated.plan());

        List<FlowEntry> entries = new ArrayList<>();
        LongList links = data.wiring().linksIn(network);
        for (int i = 0; i < links.size(); i++) {
            long linkPos = links.getLong(i);
            LongSet members = data.clusters().membersOf(linkPos);
            ClusterSettings settings = data.settings().effectiveFor(level, linkPos, members);

            RoutingStep step = winners.get(linkPos);
            if (step != null) {
                // "New home" on a chest that plainly contains the item reads as a bug, and the first test round
                // reported it as one. It is not: the chest's stacks of it are full, so there was nothing to top
                // up and the free slot won on its own merits. Saying which of the two it is costs one verdict.
                FlowVerdict verdict;
                if (step.reason() == RoutingStep.Reason.TOP_UP) {
                    verdict = FlowVerdict.CHOSEN_TOP_UP;
                } else if (data.index().snapshotOf(linkPos).countOf(resource) > 0) {
                    verdict = FlowVerdict.CHOSEN_NEW_HOME_HELD;
                } else {
                    verdict = FlowVerdict.CHOSEN_NEW_HOME;
                }
                entries.add(new FlowEntry(linkPos, verdict, step.amount(), settings.insertPriority()));
                continue;
            }

            entries.add(new FlowEntry(
                    linkPos, insertVerdict(level, data, resource, linkPos, members, settings), 0,
                    settings.insertPriority()));
        }

        return sorted(entries);
    }

    /** Explains where {@code resource} would be taken from — the same panel run in reverse (§5.2, §6 tab 3). */
    public static List<FlowEntry> explainExtract(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            ItemResource resource,
            int amount,
            long from) {
        if (resource.isEmpty() || data.statusOf(network) != NetworkStatus.ACTIVE) {
            return List.of();
        }

        NetworkRouter.Result simulated =
                NetworkRouter.extract(level, data, network, resource, amount, from, true, true);
        Long2ObjectMap<RoutingStep> winners = byCluster(simulated.plan());

        List<FlowEntry> entries = new ArrayList<>();
        LongList links = data.wiring().linksIn(network);
        for (int i = 0; i < links.size(); i++) {
            long linkPos = links.getLong(i);
            LongSet members = data.clusters().membersOf(linkPos);
            ClusterSettings settings = data.settings().effectiveFor(level, linkPos, members);

            RoutingStep step = winners.get(linkPos);
            if (step != null) {
                entries.add(new FlowEntry(
                        linkPos, FlowVerdict.CHOSEN_EXTRACT, step.amount(), settings.extractPriority()));
                continue;
            }

            entries.add(new FlowEntry(
                    linkPos, extractVerdict(level, data, resource, linkPos, members, settings), 0,
                    settings.extractPriority()));
        }

        return sorted(entries);
    }

    /**
     * Why a cluster took none of a deposit.
     *
     * <p>Ordered the way the router tests things, so the reason a player is shown is the <em>first</em> rule
     * that stopped it rather than whichever check happened to be cheapest to run. Being told "no room" about a
     * cluster whose filter would have rejected the item anyway is a wrong answer even though the outcome
     * matches.
     */
    private static FlowVerdict insertVerdict(
            ServerLevel level,
            NetworkGraphData data,
            ItemResource resource,
            long linkPos,
            LongSet members,
            ClusterSettings settings) {
        if (members.isEmpty() || ClusterAccess.onlineCount(level, members) == 0) {
            return FlowVerdict.OFFLINE;
        }
        if (!settings.mode().allowsInsert()) {
            return FlowVerdict.MODE;
        }
        if (!settings.filter().accepts(resource)) {
            return FlowVerdict.FILTER;
        }
        if (settings.voidOverflow()) {
            return FlowVerdict.VOID_SINK;
        }

        ClusterSnapshot snapshot = data.index().snapshotOf(linkPos);
        if (settings.sticky() && snapshot.countOf(resource) <= 0) {
            return FlowVerdict.STICKY;
        }
        if (snapshot.mergeSpaceFor(resource) <= 0
                && snapshot.freeSlots() - settings.capacityGuard() <= 0) {
            return FlowVerdict.NO_ROOM;
        }
        // Everything qualified and the sort still put somebody else first — which is exactly the answer a
        // player tuning priorities came to the tab for.
        return FlowVerdict.ELIGIBLE;
    }

    /** The same for a withdrawal (§5.2). */
    private static FlowVerdict extractVerdict(
            ServerLevel level,
            NetworkGraphData data,
            ItemResource resource,
            long linkPos,
            LongSet members,
            ClusterSettings settings) {
        if (members.isEmpty() || ClusterAccess.onlineCount(level, members) == 0) {
            return FlowVerdict.OFFLINE;
        }
        if (!settings.mode().allowsExtract()) {
            return FlowVerdict.MODE;
        }
        if (!settings.filter().accepts(resource)) {
            return FlowVerdict.FILTER;
        }
        if (data.index().snapshotOf(linkPos).countOf(resource) <= 0) {
            return FlowVerdict.ABSENT;
        }
        return FlowVerdict.ELIGIBLE;
    }

    private static Long2ObjectMap<RoutingStep> byCluster(List<RoutingStep> plan) {
        Long2ObjectMap<RoutingStep> steps = new Long2ObjectOpenHashMap<>(plan.size());
        for (RoutingStep step : plan) {
            // A cluster can appear in both passes; the first one is the one that explains it, since that is the
            // rule that reached it first.
            steps.putIfAbsent(step.clusterKey(), step);
        }
        return steps;
    }

    /** Winners first, then by verdict, then by priority — the order the answer reads in. */
    private static List<FlowEntry> sorted(List<FlowEntry> entries) {
        entries.sort(Comparator.comparingInt((FlowEntry entry) -> entry.verdict().ordinal())
                .thenComparing(Comparator.comparingInt(FlowEntry::amount).reversed())
                .thenComparing(Comparator.comparingInt(FlowEntry::priority).reversed())
                .thenComparingLong(FlowEntry::clusterKey));
        return entries;
    }
}
