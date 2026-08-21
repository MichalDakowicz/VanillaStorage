package vstorage.wireless;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import vstorage.config.VSConfig;
import vstorage.network.graph.NodeKind;
import vstorage.network.graph.PackedPos;
import vstorage.network.graph.WiringGraph;

/**
 * Whether each Beacon Uplink currently has a beacon (OVERVIEW §4.11).
 *
 * <p><b>The answer is cached, and that is the whole reason this class exists.</b> An uplink is valid when an
 * active full-pyramid beacon stands within sixteen blocks of it, and "full pyramid" is 164 block reads. The
 * question is asked by {@code WirelessReach}, which an <em>open</em> wireless terminal asks every tick — so
 * asking the world each time would put a hundred and sixty block reads per tick behind a screen somebody left
 * open, which is exactly the failure mode §10 is written against. So the check runs on a slow timer from the
 * level's existing once-per-tick pass, and every reader gets a boolean out of a map.
 *
 * <p><b>A timer rather than a listener, and that is a deviation worth naming.</b> §4.11 says the uplink "listens
 * for beacon block updates and re-checks on a slow timer". Vanilla block updates travel one block, so a beacon
 * sixteen blocks away losing its pyramid — or the sky above it being built over — reaches an uplink through no
 * event at all; the only hook that would see it is a global block-change listener, which costs every block
 * placement in the world to save a handful of reads every five seconds. The timer is the mechanism, its period
 * is config, and the cost of a level with no uplinks is one {@code isEmpty}.
 *
 * <p>Not persisted. It is a cache of what the world says, and a saved copy of it would be a lie the first time
 * somebody dismantled a beacon while the chunk was unloaded.
 */
public final class UplinkTracker {
    /** No entry means "never checked", which the tick pass treats as due immediately. */
    private final Long2LongMap nextCheck = new Long2LongOpenHashMap();

    /** The uplinks that had a beacon at their last check. */
    private final LongSet active = new LongOpenHashSet();

    /** The beacon each active uplink found, so the Tuner overlay and diagnostics can point at it. */
    private final Long2LongMap beacons = new Long2LongOpenHashMap();

    public UplinkTracker() {
        this.nextCheck.defaultReturnValue(Long.MIN_VALUE);
        this.beacons.defaultReturnValue(Long.MIN_VALUE);
    }

    /**
     * Rechecks whichever uplinks are due.
     *
     * <p>An uplink in an unloaded chunk is not checked and is not active — the same rule as everywhere else in
     * the mod (§3.3): nothing here loads a chunk, and a beacon nobody is near is not a beacon this needs an
     * opinion about. It does <em>not</em> forget the uplink, so the answer is right again one check after the
     * chunk comes back rather than needing a placement to notice it.
     *
     * @return whether any uplink's answer changed, so the chunk keeper can recompute what to hold loaded
     *         without walking the network on a tick where nothing moved
     */
    public boolean tick(ServerLevel level, WiringGraph wiring, long gameTime) {
        LongSet uplinks = wiring.positionsOfKind(NodeKind.UPLINK);
        if (uplinks.isEmpty()) {
            // The common case, and the reason this is cheap: a world with no uplink pays one isEmpty per tick.
            if (!this.active.isEmpty()) {
                this.active.clear();
                this.beacons.clear();
                this.nextCheck.clear();
                return true;
            }
            return false;
        }

        int interval = VSConfig.SERVER.uplinkCheckInterval.get();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean changed = false;
        for (LongIterator it = uplinks.iterator(); it.hasNext();) {
            long packed = it.nextLong();
            cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            if (!level.isLoaded(cursor)) {
                changed |= this.setActive(packed, false, Long.MIN_VALUE);
                continue;
            }
            if (gameTime < this.nextCheck.get(packed)) {
                continue;
            }

            BlockPos beacon = findBeacon(level, cursor.immutable());
            changed |= this.setActive(packed, beacon != null, beacon == null ? Long.MIN_VALUE : beacon.asLong());
            // Staggered by position, so twelve uplinks placed in one build do not all walk their pyramids on
            // the same tick forever after. The offset is deterministic rather than random because a saved
            // world that reloads should settle into the same rhythm it had.
            this.nextCheck.put(packed, gameTime + interval + Math.floorMod(packed, 16L));
        }
        return changed;
    }

    /** Whether any of these uplinks had a beacon at its last check. */
    public boolean anyActive(LongList uplinks) {
        for (int index = 0; index < uplinks.size(); index++) {
            if (this.active.contains(uplinks.getLong(index))) {
                return true;
            }
        }
        return false;
    }

    /** Whether one uplink had a beacon at its last check. */
    public boolean isActive(long pos) {
        return this.active.contains(pos);
    }

    /** The beacon an uplink is using, or {@code null} if it has none. For diagnostics and the reveal overlay. */
    public @Nullable BlockPos beaconOf(long pos) {
        long beacon = this.beacons.get(pos);
        return beacon == Long.MIN_VALUE ? null : BlockPos.of(beacon);
    }

    /** Drops an uplink's cached answer, on removal. Keeps the map from growing with every block ever placed. */
    public void forget(long pos) {
        this.active.remove(pos);
        this.beacons.remove(pos);
        this.nextCheck.remove(pos);
    }

    /**
     * Makes the next check of {@code pos} due immediately.
     *
     * <p>Called when an uplink is placed and when the player asks the block itself. A placement that waited out
     * the timer would look broken for five seconds, and "it started working on its own a moment later" is a
     * worse first impression than any error message.
     */
    public void recheckSoon(long pos) {
        this.nextCheck.remove(pos);
    }

    /** @return whether this actually changed anything, which is what the chunk keeper is waiting to hear */
    private boolean setActive(long pos, boolean isActive, long beacon) {
        if (isActive) {
            boolean changed = this.active.add(pos);
            return this.beacons.put(pos, beacon) != beacon || changed;
        }
        boolean changed = this.active.remove(pos);
        this.beacons.remove(pos);
        return changed;
    }

    // ------------------------------------------------------------- the world half

    /**
     * The nearest active full-pyramid beacon within range, or {@code null}.
     *
     * <p><b>Chunks' block-entity maps rather than a box of block reads.</b> A sixteen-block cube is 35,937
     * positions; the beacons inside it are held in the two or three chunks it touches, as a map this can read
     * directly. {@code getChunkNow} is the loaded-only lookup, so this cannot force-load anything (§3.3).
     */
    private static @Nullable BlockPos findBeacon(ServerLevel level, BlockPos uplink) {
        int radius = VSConfig.SERVER.uplinkRadius.get();
        double radiusSquared = (double) radius * radius;
        int minChunkX = (uplink.getX() - radius) >> 4;
        int maxChunkX = (uplink.getX() + radius) >> 4;
        int minChunkZ = (uplink.getZ() - radius) >> 4;
        int maxChunkZ = (uplink.getZ() + radius) >> 4;

        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof BeaconBlockEntity beacon)) {
                        continue;
                    }
                    BlockPos pos = beacon.getBlockPos();
                    double distance = pos.distSqr(uplink);
                    if (distance > radiusSquared || distance >= bestDistance) {
                        continue;
                    }
                    if (isFullAndLit(level, beacon)) {
                        best = pos;
                        bestDistance = distance;
                    }
                }
            }
        }
        return best;
    }

    /**
     * Whether a beacon is the thing §4.11 asks for: four layers, and a beam that reaches the sky.
     *
     * <p>The beam half is the beacon's own answer — {@code getBeamSections} is empty both when the pyramid is
     * incomplete and when something is built over it, which is exactly "beacon obstructed". The layer count has
     * to be re-derived, because {@code BeaconBlockEntity.levels} is private and there is no getter: the
     * alternative was an access transformer, and 164 block reads on a five-second timer is a smaller price than
     * a coremod-shaped dependency on a private field. The walk is vanilla's own {@code updateBase}, kept
     * deliberately identical — including stopping at the first layer that is not solid — so that "the game
     * thinks this beacon is level 4" and "we think so" cannot disagree.
     */
    private static boolean isFullAndLit(ServerLevel level, BeaconBlockEntity beacon) {
        if (beacon.getBeamSections().isEmpty()) {
            return false;
        }

        BlockPos pos = beacon.getBlockPos();
        int levels = 0;
        for (int step = 1; step <= 4; levels = step++) {
            int y = pos.getY() - step;
            if (y < level.getMinY()) {
                break;
            }
            boolean complete = true;
            for (int x = pos.getX() - step; x <= pos.getX() + step && complete; x++) {
                for (int z = pos.getZ() - step; z <= pos.getZ() + step; z++) {
                    if (!level.getBlockState(new BlockPos(x, y, z)).is(BlockTags.BEACON_BASE_BLOCKS)) {
                        complete = false;
                        break;
                    }
                }
            }
            if (!complete) {
                break;
            }
        }
        return levels >= 4;
    }
}
