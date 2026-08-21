package vstorage.index;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.network.graph.PackedPos;
import vstorage.settings.ContainerDefaults;

/**
 * Turns a cluster's member positions into the item handlers behind them.
 *
 * <p>The one place the mod asks the world for a container capability, so the two rules that govern it live
 * together:
 *
 * <ul>
 *   <li><b>Never force-load</b> (OVERVIEW §3.3). An unloaded member contributes nothing; it does not become
 *       empty, it simply is not in this list, and the last-known snapshot keeps standing in for it.</li>
 *   <li><b>Furnace-likes are listed but never auto-touched</b> (§4.2). {@code automationOnly} is what separates
 *       "show me everything this cluster holds" from "show me what routing may move", so a furnace's coal
 *       appears in the terminal and is still there when the smelt finishes.</li>
 * </ul>
 *
 * <p><b>Members come back best-block-first.</b> Priorities are per-cluster (§5.5) and stay that way, but within
 * one cluster the containers are ordered by what they are: an Armory Rack in a chest wall is offered a deposited
 * sword before the chests are. Without it a rack on the end of a wall raised the whole wall's priority and then
 * the sword could still land in a chest, which is what S6 reported. The order costs a sort only when a cluster
 * really is mixed.
 *
 * <p><b>A double chest is one inventory behind two blocks.</b> Vanilla exposes the combined handler on
 * <em>both</em> halves, so a cluster containing both would read the same 54 slots twice — every item counted
 * double, every free slot counted double, and both routing tiebreaks fed a number that is not true. One half is
 * therefore skipped, and which half is a fixed choice rather than iteration order so the answer never depends
 * on which end of the chest the scan reached first.
 *
 * <p>Capabilities are resolved per call rather than cached in a {@code BlockCapabilityCache}. That is a
 * deliberate simplicity choice for now: the callers are the staggered diff scan (a handful of clusters per
 * tick, by construction) and routing (a player action), so the resolution cost is bounded either way, and a
 * cache of capability handles has an invalidation problem of its own. If the Diagnostics tab ever shows this
 * as the cost, the cache goes here and nothing else changes.
 */
public final class ClusterAccess {
    private ClusterAccess() {}

    /**
     * The item handlers of a cluster's reachable containers.
     *
     * @param automationOnly when true, containers routing must never touch are left out (§4.2)
     */
    public static List<ResourceHandler<ItemResource>> handlers(
            ServerLevel level, LongSet members, boolean automationOnly) {
        if (members.isEmpty()) {
            return List.of();
        }

        List<Member> found = new ArrayList<>(members.size());
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean mixed = false;
        int firstPriority = 0;
        for (LongIterator it = members.iterator(); it.hasNext();) {
            long packed = it.nextLong();
            cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            if (!level.isLoaded(cursor)) {
                continue;
            }

            BlockState state = level.getBlockState(cursor);
            if (automationOnly && !ContainerDefaults.isAutomationSafe(state)) {
                continue;
            }
            if (isSecondaryChestHalf(state)) {
                continue;
            }

            ResourceHandler<ItemResource> handler =
                    level.getCapability(Capabilities.Item.BLOCK, cursor.immutable(), null);
            if (handler == null) {
                continue;
            }
            int priority = ContainerDefaults.blockPriority(state);
            if (found.isEmpty()) {
                firstPriority = priority;
            } else if (priority != firstPriority) {
                mixed = true;
            }
            found.add(new Member(priority, handler));
        }

        // Best block first, but only when the cluster actually holds more than one kind of container. A chest
        // wall is every member at the same priority and pays nothing for this; a chest wall with one rack in it
        // is the case S6 is about, and there the sort is the whole fix (see ContainerDefaults#blockPriority).
        if (mixed) {
            found.sort(java.util.Comparator.comparingInt(Member::priority).reversed());
        }

        List<ResourceHandler<ItemResource>> handlers = new ArrayList<>(found.size());
        for (Member member : found) {
            handlers.add(member.handler());
        }
        return handlers;
    }

    /** One reachable container and how it ranks against its neighbours in the same cluster. */
    private record Member(int priority, ResourceHandler<ItemResource> handler) {}

    /**
     * Whether this block is the half of a double chest whose handler another half already provides.
     *
     * <p>{@link ChestType#LEFT} is the one skipped, arbitrarily but consistently: what matters is that exactly
     * one of the pair answers, not which. A half whose partner is excluded by the Tuner or outside the cluster
     * still reports the whole double chest — the alternative is pretending half a chest exists, and a container
     * the player can see the inside of is the more honest reading of "what this cluster holds".
     */
    private static boolean isSecondaryChestHalf(BlockState state) {
        return state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) == ChestType.LEFT;
    }

    /** How many of a cluster's containers can currently be reached. Zero means the cluster is offline. */
    public static int onlineCount(ServerLevel level, LongSet members) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int online = 0;
        for (LongIterator it = members.iterator(); it.hasNext();) {
            long packed = it.nextLong();
            cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            if (level.isLoaded(cursor)) {
                online++;
            }
        }
        return online;
    }

    /**
     * Trim-block distance between two network positions, for {@link vstorage.routing.ExtractStrategy#NEAREST}.
     *
     * <p>Manhattan rather than a walk of the graph: a walk would be the honest measure of "trim distance", but
     * it costs a traversal per candidate per withdrawal, which is exactly the per-operation network walk §10
     * forbids. Manhattan distance orders candidates the same way in every build that is not deliberately
     * pathological, and NEAREST is a tiebreak inside a priority group rather than a promise about routing.
     */
    public static int distance(long from, long to) {
        return Math.abs(PackedPos.x(from) - PackedPos.x(to))
                + Math.abs(PackedPos.y(from) - PackedPos.y(to))
                + Math.abs(PackedPos.z(from) - PackedPos.z(to));
    }
}
