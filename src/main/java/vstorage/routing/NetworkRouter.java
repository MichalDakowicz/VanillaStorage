package vstorage.routing;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import vstorage.config.VSConfig;
import vstorage.index.ClusterAccess;
import vstorage.index.ClusterSnapshot;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.registry.VSDataComponents;
import vstorage.settings.ClusterSettings;
import vstorage.settings.NetworkSettings;

/**
 * Where routing meets the world: builds candidates from the index, asks the planners for an order, and moves
 * the items (OVERVIEW §5).
 *
 * <p>The planners are deliberately ignorant of Minecraft; this class is deliberately ignorant of <em>order</em>.
 * Everything here is eligibility, execution and the three safety rules of §5.6:
 *
 * <ul>
 *   <li><b>Reject, never void.</b> Every method returns how much it actually moved. A caller that asked to
 *       insert 64 and got 40 keeps the other 24 — on the cursor, in the hopper, wherever it came from. The one
 *       exception is a cluster the player explicitly marked Void Overflow, which is opt-in, double-confirmed in
 *       the UI, and the only code path in the mod that destroys an item.</li>
 *   <li><b>Plans are caps, not promises.</b> A container may refuse more than its reported capacity suggested,
 *       so the shortfall from one step is carried into the next rather than assumed away.</li>
 *   <li><b>Simulation is a rolled-back transaction</b>, not a second implementation. The preview a player sees
 *       and the move that follows run the same code, so they cannot disagree.</li>
 * </ul>
 *
 * <p>Every operation refreshes the clusters it touched synchronously (§10). That is what makes our own moves
 * free and always correct, and it leaves the staggered diff scan to cover only other people's moves.
 */
public final class NetworkRouter {
    /**
     * How many times an insert may re-plan around a cluster that refused what it was given.
     *
     * <p>Three is generous: each round drops at least one cluster from the pool, so this only matters on a
     * network where several clusters in a row accept nothing, and a network like that has a build problem rather
     * than a routing one. The bound is here so that a container whose handler lies about its capacity cannot
     * turn one deposit into a walk of every cluster on the network.
     */
    private static final int MAX_INSERT_ROUNDS = 3;

    private NetworkRouter() {}

    /** What one execution round managed, and which clusters took nothing at all. */
    private record Attempt(int moved, LongSet refused) {}

    /** The candidate list without the clusters that just declined everything. */
    private static List<InsertCandidate> without(List<InsertCandidate> candidates, LongSet refused) {
        List<InsertCandidate> kept = new ArrayList<>(candidates.size());
        for (InsertCandidate candidate : candidates) {
            if (!refused.contains(candidate.clusterKey())) {
                kept.add(candidate);
            }
        }
        return kept;
    }

    /** The outcome of a routing operation, with enough detail for the terminal to explain itself (§5.6). */
    public record Result(int moved, List<RoutingStep> plan, int voided) {
        public static final Result NOTHING = new Result(0, List.of(), 0);

        public boolean isEmpty() {
            return this.moved == 0 && this.voided == 0;
        }
    }

    // ----------------------------------------------------------------- insert

    /**
     * Places up to {@code amount} of {@code resource} into the network (§5.1).
     *
     * @param simulate when true nothing is committed, so the answer is "how much would fit"
     * @return what was moved, plus the plan that moved it
     */
    public static Result insert(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            ItemResource resource,
            int amount,
            boolean simulate) {
        return insert(level, data, network, resource, amount, simulate, true);
    }

    /** Returns/rollback must reject even at a configured void sink; only intentional deposits may discard (§5.6). */
    public static Result insert(ServerLevel level, NetworkGraphData data, int network, ItemResource resource,
            int amount, boolean simulate, boolean allowVoid) {
        if (amount <= 0 || resource.isEmpty() || data.statusOf(network) != NetworkStatus.ACTIVE) {
            return Result.NOTHING;
        }
        // §7 — the network never stores a keep mark. A mark means "this stack, in this inventory slot", and a
        // stack going into storage has left it; kept, it would be a second row beside every unmarked copy and
        // would not merge with them in a chest. Here rather than at each caller because the terminal's deposit
        // gestures take the cursor straight in, the cursor is not a slot, and no slot listener sees it — see
        // KeepMarks. Every caller removes what `moved` says from the stack it holds, so the count still balances.
        resource = resource.without(VSDataComponents.KEPT);

        LongList links = data.wiring().linksIn(network);
        List<InsertCandidate> candidates = new ArrayList<>(links.size());
        LongList voidSinks = new LongArrayList();

        for (int i = 0; i < links.size(); i++) {
            long linkPos = links.getLong(i);
            LongSet members = data.clusters().membersOf(linkPos);
            if (members.isEmpty() || ClusterAccess.onlineCount(level, members) == 0) {
                // Offline clusters are listed, greyed, and excluded from movement (§3.3).
                continue;
            }

            ClusterSettings settings = data.settings().effectiveFor(level, linkPos, members);
            if (!settings.mode().allowsInsert() || !settings.filter().accepts(resource)) {
                continue;
            }
            ClusterSnapshot snapshot = data.index().snapshotOf(linkPos);
            boolean holdsItem = snapshot.countOf(resource) > 0;
            if (settings.sticky() && !holdsItem) {
                // "Accept only items already present" — the arrows chest stays the arrows chest (§5.4).
                continue;
            }

            // Checked *after* every refusal, deliberately: a void sink with a cobblestone filter must void
            // cobblestone and nothing else. Testing it first would make the one item-destroying path in the
            // mod ignore the very settings that were supposed to bound it.
            //
            // Sticky is part of that list, and it was on the wrong side of this until the August audit found it:
            // a cluster that is both sticky and a void sink, and does not already hold the item, was recorded as
            // a sink and *then* dropped from the candidate list — so it refused the item and destroyed the
            // leftover anyway. A refusal that voids is the exact opposite of §5.6, and "the setting that bounds
            // the void must be read before the void" is the rule that keeps it from happening again.
            if (settings.voidOverflow()) {
                voidSinks.add(linkPos);
            }

            int freeSlots = Math.max(0, snapshot.freeSlots() - settings.capacityGuard());
            int freeSpace = Math.multiplyFull(freeSlots, resource.getMaxStackSize()) > Integer.MAX_VALUE
                    ? Integer.MAX_VALUE
                    : freeSlots * resource.getMaxStackSize();
            candidates.add(new InsertCandidate(
                    linkPos, settings.insertPriority(), snapshot.mergeSpaceFor(resource), freeSlots, freeSpace));
        }

        // §5.6, "plans are caps, not promises" — and the first test round found the case where that was only
        // half true. A cluster can refuse *everything* it was allocated: an Armory Rack outranks the chests
        // beside it and then declines cobblestone, and because the planner had already met the whole request
        // from that one cluster no other cluster was given a share. The items came back rejected while a chest
        // two blocks away had room. So: plan, move, and if a cluster took nothing, plan again without it.
        List<RoutingStep> plan = new ArrayList<>();
        List<InsertCandidate> pool = candidates;
        int moved = 0;

        for (int round = 0; round < MAX_INSERT_ROUNDS && moved < amount && !pool.isEmpty(); round++) {
            List<RoutingStep> attempt = InsertPlanner.plan(
                    pool,
                    amount - moved,
                    !VSConfig.SERVER.noTopUpPass.get(),
                    VSConfig.SERVER.spreadInserts.get());
            if (attempt.isEmpty()) {
                break;
            }
            plan.addAll(attempt);

            Attempt result = executeInsert(level, data, attempt, resource, amount - moved, simulate);
            moved += result.moved();
            if (result.refused().isEmpty()) {
                // Nothing declined outright, so another round would re-plan against the same answers.
                break;
            }
            pool = without(pool, result.refused());
        }

        int voided = 0;
        int leftover = amount - moved;
        if (allowVoid && leftover > 0 && !voidSinks.isEmpty()) {
            // The only place in the mod that destroys an item, and only because a player ticked a box that
            // asked twice (§5.4). Everything else rejects.
            voided = leftover;
            if (!simulate) {
                data.index().bumpVersion();
            }
        }

        return new Result(moved, plan, voided);
    }

    // ---------------------------------------------------------------- extract

    /**
     * Takes up to {@code amount} of {@code resource} out of the network (§5.2).
     *
     * @param from           the access block the request came from, for {@link ExtractStrategy#NEAREST}
     * @param respectReserve whether the network's item reserve is a hard floor. Automation always passes true;
     *                       a player who confirmed the warning passes false (§5.3)
     */
    public static Result extract(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            ItemResource resource,
            int amount,
            long from,
            boolean respectReserve,
            boolean simulate) {
        if (amount <= 0 || resource.isEmpty() || data.statusOf(network) != NetworkStatus.ACTIVE) {
            return Result.NOTHING;
        }

        LongList links = data.wiring().linksIn(network);

        int requested = amount;
        if (respectReserve) {
            int reserve = reserveOf(data, network, resource);
            if (reserve > 0) {
                int available = (int) Math.min(Integer.MAX_VALUE, data.index().totalOf(links, resource));
                requested = NetworkSettings.allowedByReserve(available, reserve, amount);
                if (requested <= 0) {
                    return Result.NOTHING;
                }
            }
        }

        List<ExtractCandidate> candidates = new ArrayList<>(links.size());
        ExtractStrategy strategy = ExtractStrategy.CONSOLIDATE;
        // The best extract priority seen so far, carried rather than recomputed. It used to be a walk of the
        // candidate list per candidate, which is O(n²) in cluster count — 131k comparisons per withdrawal at
        // §10's stated target of 512 clusters, inside the 0.5 ms/tick budget that target is about.
        int topPriority = Integer.MIN_VALUE;

        for (int i = 0; i < links.size(); i++) {
            long linkPos = links.getLong(i);
            LongSet members = data.clusters().membersOf(linkPos);
            if (members.isEmpty() || ClusterAccess.onlineCount(level, members) == 0) {
                continue;
            }

            ClusterSettings settings = data.settings().effectiveFor(level, linkPos, members);
            if (!settings.mode().allowsExtract() || !settings.filter().accepts(resource)) {
                continue;
            }

            ClusterSnapshot snapshot = data.index().snapshotOf(linkPos);
            int available = (int) Math.min(Integer.MAX_VALUE, snapshot.countOf(resource));
            if (available <= 0) {
                continue;
            }

            // The strategy is a per-cluster setting, but a single withdrawal has to sort one list. The highest
            // extract priority in the running wins the tiebreak rule, which keeps "the drawers decide" true for
            // the common setup instead of the answer depending on iteration order.
            if (settings.extractPriority() > topPriority) {
                topPriority = settings.extractPriority();
                strategy = settings.extractStrategy();
            }

            candidates.add(new ExtractCandidate(
                    linkPos,
                    settings.extractPriority(),
                    available,
                    snapshot.partialAmountOf(resource),
                    ClusterAccess.distance(linkPos, from)));
        }

        List<RoutingStep> plan = ExtractPlanner.plan(candidates, requested, strategy);
        int moved = executeExtract(level, data, plan, resource, requested, simulate);
        return new Result(moved, plan, 0);
    }

    // --------------------------------------------------------------- reserves

    /** The network's reserve for one item, or zero. Keyed by the hub, which is the network's identity (§5.3). */
    public static int reserveOf(NetworkGraphData data, int network, ItemResource resource) {
        LongList hubs = data.wiring().hubsIn(network);
        return hubs.size() == 1 ? data.settings().reserveOf(hubs.getLong(0), resource) : 0;
    }

    /**
     * How far past the reserve a withdrawal of {@code amount} would go, or zero when it stays clear of it.
     * The terminal asks this to decide whether to raise the confirmation of §5.3.
     */
    public static int reserveBreach(
            ServerLevel level, NetworkGraphData data, int network, ItemResource resource, int amount) {
        int reserve = reserveOf(data, network, resource);
        if (reserve <= 0) {
            return 0;
        }
        long available = data.index().totalOf(data.wiring().linksIn(network), resource);
        long remainder = available - amount;
        return remainder >= reserve ? 0 : (int) Math.min(Integer.MAX_VALUE, reserve - Math.max(0, remainder));
    }

    // -------------------------------------------------------------- execution
    // Both executors run a plan in order, carrying each step's shortfall into the next, inside one transaction
    // for the whole operation: a withdrawal that spans three chests either happens or does not, rather than
    // leaving two of them changed because the third refused.

    /**
     * The top-up pass, one level down: inside a cluster, containers that already hold the item go first.
     *
     * <p>§5.1 picks the cluster this way and a player reads the result at the level of the container they can
     * see — "the deposit went into the chest that already had the iron in it" is the promise, and picking the
     * right chest wall and then the wrong chest inside it does not keep it. The second pass then takes anything
     * with room, so nothing is refused that would have fitted.
     */
    private static int insertIntoCluster(
            List<ResourceHandler<ItemResource>> handlers,
            ItemResource resource,
            int wanted,
            Transaction transaction) {
        int moved = 0;
        for (ResourceHandler<ItemResource> handler : handlers) {
            if (moved >= wanted) {
                return moved;
            }
            if (holds(handler, resource)) {
                moved += handler.insert(resource, wanted - moved, transaction);
            }
        }
        for (ResourceHandler<ItemResource> handler : handlers) {
            if (moved >= wanted) {
                break;
            }
            moved += handler.insert(resource, wanted - moved, transaction);
        }
        return moved;
    }

    private static int extractFromCluster(
            List<ResourceHandler<ItemResource>> handlers,
            ItemResource resource,
            int wanted,
            Transaction transaction) {
        int moved = 0;
        for (ResourceHandler<ItemResource> handler : handlers) {
            if (moved >= wanted) {
                break;
            }
            moved += handler.extract(resource, wanted - moved, transaction);
        }
        return moved;
    }

    /** Whether a container already holds the item, which is what makes it a top-up target. */
    private static boolean holds(ResourceHandler<ItemResource> handler, ItemResource resource) {
        for (int index = 0; index < handler.size(); index++) {
            if (resource.equals(handler.getResource(index))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Runs an insert plan and says which clusters took nothing.
     *
     * <p>Separate from {@link #execute} only because the caller needs the refusal set to re-plan around it;
     * the movement itself is the same one transaction for the whole round.
     */
    private static Attempt executeInsert(
            ServerLevel level,
            NetworkGraphData data,
            List<RoutingStep> plan,
            ItemResource resource,
            int amount,
            boolean simulate) {
        if (plan.isEmpty()) {
            return new Attempt(0, LongSet.of());
        }

        int moved = 0;
        LongList touched = new LongArrayList();
        LongSet refused = new LongOpenHashSet();

        try (Transaction transaction = Transaction.openRoot()) {
            for (RoutingStep step : plan) {
                if (moved >= amount) {
                    break;
                }
                int wanted = Math.min(step.amount(), amount - moved);
                LongSet members = data.clusters().membersOf(step.clusterKey());
                List<ResourceHandler<ItemResource>> handlers = ClusterAccess.handlers(level, members, true);
                int stepMoved = insertIntoCluster(handlers, resource, wanted, transaction);

                if (stepMoved > 0) {
                    moved += stepMoved;
                    touched.add(step.clusterKey());
                }
                if (stepMoved < wanted) {
                    // Full or filtered — either way this cluster cannot take the rest, so the next round must
                    // not offer it the remainder again.
                    refused.add(step.clusterKey());
                }
            }

            if (simulate || moved == 0) {
                return new Attempt(moved, refused);
            }
            transaction.commit();
        }

        for (int i = 0; i < touched.size(); i++) {
            long linkPos = touched.getLong(i);
            data.index().refresh(level, linkPos, data.clusters().membersOf(linkPos));
        }
        return new Attempt(moved, refused);
    }

    /**
     * Runs an extract plan, in order, carrying each step's shortfall into the next.
     *
     * <p>Named for the one direction it serves. It used to take an {@code inserting} flag and switch between
     * {@link #insertIntoCluster} and {@link #extractFromCluster}, but every caller passed {@code false} — the
     * insert side has needed its own {@link #executeInsert} since it grew the refusal set the re-planning loop
     * reads. A branch that only one value ever reaches is a second implementation nobody is testing.
     */
    private static int executeExtract(
            ServerLevel level,
            NetworkGraphData data,
            List<RoutingStep> plan,
            ItemResource resource,
            int amount,
            boolean simulate) {
        if (plan.isEmpty()) {
            return 0;
        }

        int moved = 0;
        LongList touched = new LongArrayList();

        try (Transaction transaction = Transaction.openRoot()) {
            for (RoutingStep step : plan) {
                if (moved >= amount) {
                    break;
                }
                int wanted = Math.min(step.amount(), amount - moved);
                LongSet members = data.clusters().membersOf(step.clusterKey());
                List<ResourceHandler<ItemResource>> handlers = ClusterAccess.handlers(level, members, true);

                int stepMoved = extractFromCluster(handlers, resource, wanted, transaction);

                if (stepMoved > 0) {
                    moved += stepMoved;
                    touched.add(step.clusterKey());
                }
            }

            if (simulate || moved == 0) {
                return moved;
            }
            transaction.commit();
        }

        // §10 — our own operations update the index synchronously, so the terminal is correct before the next
        // tick and the diff scan has nothing to catch up on.
        for (int i = 0; i < touched.size(); i++) {
            long linkPos = touched.getLong(i);
            data.index().refresh(level, linkPos, data.clusters().membersOf(linkPos));
        }
        return moved;
    }
}
