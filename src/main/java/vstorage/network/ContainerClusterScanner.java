package vstorage.network;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import vstorage.config.VSConfig;
import vstorage.network.graph.ClusterCache;
import vstorage.network.graph.PackedPos;
import vstorage.registry.VSTags;

/**
 * The game-facing half of cluster discovery: the flood fill that turns "a Storage Link is here" into "these
 * containers are its cluster" (OVERVIEW §3.1, §4.2).
 *
 * <p>Membership, in order of precedence:
 *
 * <ol>
 *   <li>Tuner-excluded containers are never members, and never propagate adjacency either — an excluded
 *       chest is a wall, not a bridge (§3.1).</li>
 *   <li>{@link VSTags.Blocks#BLACKLISTED_CONTAINERS} is an absolute refusal, whatever else is true (§4.2).</li>
 *   <li>{@link VSTags.Blocks#CLUSTER_MEMBERS} makes a block a member outright, which is the datapack seam
 *       §3.1 asks for.</li>
 *   <li>Otherwise, anything exposing an item handler is a member. This is what makes modded containers work
 *       with no compatibility patch, per §4.2.</li>
 * </ol>
 *
 * <p><b>Never force-loads.</b> The fill stops at the edge of loaded chunks, and members it could not look at
 * are carried over from the previous membership instead of being dropped, so walking away from a chest room
 * leaves the cluster intact and merely offline (§3.3). {@code ClusterCache#invalidateInChunk} is what makes
 * the guess honest again once the chunk is back.
 *
 * <p>Scratch buffers are instance state and every caller is on the server thread.
 */
public final class ContainerClusterScanner implements ClusterCache.MemberScanner {
    private final ServerLevel level;
    private final LongSet excluded;

    private final long[] neighborScratch = new long[PackedPos.FACE_COUNT];
    private final LongArrayList queue = new LongArrayList();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    /**
     * @param excluded the live set of Tuner-excluded container positions, owned by {@link NetworkGraphData}
     *                 rather than copied, so a toggle takes effect on the next rescan
     */
    public ContainerClusterScanner(ServerLevel level, LongSet excluded) {
        this.level = level;
        this.excluded = excluded;
    }

    @Override
    public void scan(long linkPos, LongSet previousMembers, LongSet out) {
        this.queue.clear();

        // A link is not itself a container; the cluster starts at whatever it was placed against.
        PackedPos.neighbors(linkPos, this.neighborScratch);
        for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
            long candidate = this.neighborScratch[i];
            if (this.isMember(candidate) && out.add(candidate)) {
                this.queue.add(candidate);
            }
        }

        // §13.6 strict.noAutoClustering — touching containers no longer fuse, so the link adopts exactly what
        // it is placed against and nothing propagates further. The seed above is already that answer, so the
        // toggle is the absence of the flood fill rather than a second algorithm.
        if (VSConfig.SERVER.noAutoClustering.get()) {
            this.carryOverUnseen(previousMembers, out);
            return;
        }

        while (!this.queue.isEmpty()) {
            long current = this.queue.removeLong(this.queue.size() - 1);
            PackedPos.neighbors(current, this.neighborScratch);
            for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
                long candidate = this.neighborScratch[i];
                if (this.isMember(candidate) && out.add(candidate)) {
                    this.queue.add(candidate);
                }
            }
        }

        this.carryOverUnseen(previousMembers, out);
    }

    /** Anything previously known that we are not allowed to look at stays a member until we can (§3.3). */
    private void carryOverUnseen(LongSet previousMembers, LongSet out) {
        for (LongIterator it = previousMembers.iterator(); it.hasNext();) {
            long known = it.nextLong();
            if (!this.isVisible(known)) {
                out.add(known);
            }
        }
    }

    /** True when the position may be read without loading a chunk. */
    private boolean isVisible(long packed) {
        return this.level.isLoaded(this.at(packed));
    }

    private boolean isMember(long packed) {
        if (this.excluded.contains(packed)) {
            return false;
        }

        BlockPos pos = this.at(packed);
        if (!this.level.isLoaded(pos)) {
            return false;
        }

        BlockState state = this.level.getBlockState(pos);
        if (state.isAir() || state.is(VSTags.Blocks.BLACKLISTED_CONTAINERS)) {
            return false;
        }
        if (state.is(VSTags.Blocks.CLUSTER_MEMBERS)) {
            return true;
        }
        return this.level.getCapability(Capabilities.Item.BLOCK, pos, null) != null;
    }

    private BlockPos at(long packed) {
        return this.cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
    }
}
