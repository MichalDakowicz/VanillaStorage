package vstorage.network.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import org.junit.jupiter.api.Test;

/**
 * Cluster membership caching (OVERVIEW §10) against a stand-in world, so the interesting behaviour —
 * when a rescan happens and when it does not — is tested without booting the game.
 *
 * <p>The properties under test are the ones the performance budget depends on: a repeat query costs
 * nothing, a block change near a cluster costs exactly one rescan, a block change nowhere near one costs
 * nothing at all, and an unloaded part of a cluster is remembered rather than quietly deleted.
 */
class ClusterCacheTest {
    private static long pos(int x, int y, int z) {
        return PackedPos.of(x, y, z);
    }

    /**
     * A stand-in for the game-facing scanner: a set of container positions, a set of positions whose chunk
     * is pretending to be unloaded, and the same flood fill the real one does.
     */
    private static final class FakeWorld implements ClusterCache.MemberScanner {
        final LongSet containers = new LongOpenHashSet();
        final LongSet unloaded = new LongOpenHashSet();
        int scans;

        void putContainers(long... positions) {
            for (long position : positions) {
                this.containers.add(position);
            }
        }

        @Override
        public void scan(long linkPos, LongSet previousMembers, LongSet out) {
            this.scans++;

            long[] neighbors = new long[PackedPos.FACE_COUNT];
            LongArrayList queue = new LongArrayList();

            PackedPos.neighbors(linkPos, neighbors);
            for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
                long candidate = neighbors[i];
                if (this.isVisibleMember(candidate) && out.add(candidate)) {
                    queue.add(candidate);
                }
            }
            while (!queue.isEmpty()) {
                long current = queue.removeLong(queue.size() - 1);
                PackedPos.neighbors(current, neighbors);
                for (int i = 0; i < PackedPos.FACE_COUNT; i++) {
                    long candidate = neighbors[i];
                    if (this.isVisibleMember(candidate) && out.add(candidate)) {
                        queue.add(candidate);
                    }
                }
            }

            // Never force-load: whatever was known to be a member but cannot be seen right now is carried
            // forward rather than dropped (OVERVIEW §3.3).
            for (LongIterator it = previousMembers.iterator(); it.hasNext();) {
                long known = it.nextLong();
                if (this.unloaded.contains(known)) {
                    out.add(known);
                }
            }
        }

        private boolean isVisibleMember(long position) {
            return this.containers.contains(position) && !this.unloaded.contains(position);
        }
    }

    private final FakeWorld world = new FakeWorld();
    private final ClusterCache cache = new ClusterCache(this.world);

    // -------------------------------------------------------------- caching

    @Test
    void aClusterIsScannedOnceAndThenCached() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0), pos(2, 0, 0), pos(3, 0, 0));

        assertEquals(3, this.cache.sizeOf(link));
        assertEquals(1, this.world.scans);

        assertEquals(3, this.cache.sizeOf(link));
        assertEquals(1, this.world.scans, "a repeat query must not touch the world");
        assertTrue(this.cache.isFresh(link));
    }

    // ------------------------------------------------- the membership-changed flag

    @Test
    void theFlagReportsARealChangeAndClearsItself() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0));

        assertEquals(1, this.cache.sizeOf(link));
        assertTrue(this.cache.consumeMembershipChanged(), "a cluster appearing is a change");
        assertFalse(this.cache.consumeMembershipChanged(), "consuming it clears it");

        this.world.putContainers(pos(2, 0, 0));
        this.cache.invalidate(link);
        assertEquals(2, this.cache.sizeOf(link));
        assertTrue(this.cache.consumeMembershipChanged(), "a chest joining is a change");
    }

    @Test
    void aRescanThatFindsTheSameChestsIsNotAChange() {
        // The whole value of the flag. Its one reader walks every cluster in the level to decide which chunks
        // to hold loaded, and a chunk that loads and unloads repeatedly invalidates clusters without changing
        // any of them — if that counted, the walk would happen every few seconds for ever.
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0), pos(2, 0, 0));

        assertEquals(2, this.cache.sizeOf(link));
        assertTrue(this.cache.consumeMembershipChanged());

        this.cache.invalidate(link);
        assertEquals(2, this.cache.sizeOf(link));
        assertEquals(2, this.world.scans, "the invalidation really did cause a rescan");
        assertFalse(this.cache.consumeMembershipChanged(), "same chests, so nothing changed");
    }

    @Test
    void forgettingAClusterIsAChange() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0));
        assertEquals(1, this.cache.sizeOf(link));
        this.cache.consumeMembershipChanged();

        this.cache.forget(link);
        assertTrue(this.cache.consumeMembershipChanged(), "its containers stopped being anybody's");
    }

    @Test
    void aLinkTouchingNoContainerAdoptsNothing() {
        long link = pos(0, 0, 0);

        assertTrue(this.cache.membersOf(link).isEmpty());
        assertEquals(1, this.world.scans);
        assertTrue(this.cache.isFresh(link), "an empty answer is still a cached answer");
        assertEquals(1, this.world.scans);
    }

    @Test
    void theWholeTouchingMassIsOneCluster() {
        long link = pos(0, 0, 0);
        // A 2x2x2 block of containers hanging off the link, plus one that does not touch it.
        for (int x = 1; x <= 2; x++) {
            for (int y = 0; y <= 1; y++) {
                for (int z = 0; z <= 1; z++) {
                    this.world.putContainers(pos(x, y, z));
                }
            }
        }
        this.world.putContainers(pos(6, 0, 0));

        assertEquals(8, this.cache.sizeOf(link));
        assertFalse(this.cache.membersOf(link).contains(pos(6, 0, 0)));
    }

    // ---------------------------------------------------------- invalidation

    @Test
    void breakingAMemberInvalidatesTheCluster() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0), pos(2, 0, 0));
        assertEquals(2, this.cache.sizeOf(link));

        this.world.containers.remove(pos(2, 0, 0));
        this.cache.invalidateAt(pos(2, 0, 0));

        assertTrue(this.cache.isDirty(link));
        assertEquals(1, this.cache.sizeOf(link));
        assertEquals(2, this.world.scans);
    }

    @Test
    void placingAgainstAClusterInvalidatesIt() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0));
        assertEquals(1, this.cache.sizeOf(link));

        // The new container is not in the member set yet — its neighbour is, which is what has to be
        // enough for the invalidation to fire.
        this.world.putContainers(pos(2, 0, 0));
        this.cache.invalidateAt(pos(2, 0, 0));

        assertTrue(this.cache.isDirty(link));
        assertEquals(2, this.cache.sizeOf(link));
    }

    @Test
    void aChangeNowhereNearTheClusterCostsNothing() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0));
        assertEquals(1, this.cache.sizeOf(link));

        this.cache.invalidateAt(pos(400, 0, 400));
        this.cache.invalidateAt(pos(5, 0, 0));

        assertFalse(this.cache.isDirty(link));
        assertEquals(1, this.world.scans);
    }

    @Test
    void invalidationBeforeAnythingIsCachedIsANoOp() {
        this.cache.invalidateAt(pos(0, 0, 0));
        this.cache.invalidateInChunk(0, 0);

        assertEquals(0, this.cache.invalidations());
        assertEquals(0, this.world.scans);
    }

    @Test
    void invalidatingTwiceStillCostsOneRescan() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0), pos(2, 0, 0));
        this.cache.membersOf(link);

        this.cache.invalidateAt(pos(1, 0, 0));
        this.cache.invalidateAt(pos(2, 0, 0));
        this.cache.membersOf(link);

        assertEquals(2, this.world.scans);
        assertEquals(1, this.cache.invalidations(), "the second invalidation of a dirty cluster is free");
    }

    @Test
    void aGrowingClusterExtendsTheSectionIndex() {
        // The link sits in section 0 and the cluster initially does too; then it grows across the section
        // boundary at x=16, and a change out there still has to reach it.
        long link = pos(14, 0, 0);
        this.world.putContainers(pos(15, 0, 0));
        assertEquals(1, this.cache.sizeOf(link));

        this.world.putContainers(pos(16, 0, 0));
        this.cache.invalidateAt(pos(16, 0, 0));
        assertEquals(2, this.cache.sizeOf(link));

        this.world.putContainers(pos(17, 0, 0));
        this.cache.invalidateAt(pos(17, 0, 0));

        assertTrue(this.cache.isDirty(link), "the cluster now reaches into the next section, so it must be found there");
        assertEquals(3, this.cache.sizeOf(link));
    }

    @Test
    void aContainerPlacedAcrossASectionBoundaryStillFindsItsCluster() {
        // The crux of the dilated section index: the cluster lives entirely in section 0, the new container
        // lands in section 1, and the invalidation only ever looks up the new container's own section.
        long link = pos(14, 0, 0);
        this.world.putContainers(pos(15, 0, 0));
        assertEquals(1, this.cache.sizeOf(link));

        this.world.putContainers(pos(16, 0, 0));
        this.cache.invalidateAt(pos(16, 0, 0));

        assertTrue(this.cache.isDirty(link));
        assertEquals(2, this.cache.sizeOf(link));
    }

    @Test
    void aShrinkingClusterStopsBeingFoundInSectionsItLeft() {
        long link = pos(14, 0, 0);
        this.world.putContainers(pos(15, 0, 0), pos(16, 0, 0), pos(17, 0, 0));
        assertEquals(3, this.cache.sizeOf(link));

        this.world.containers.remove(pos(16, 0, 0));
        this.world.containers.remove(pos(17, 0, 0));
        this.cache.invalidateAt(pos(16, 0, 0));
        assertEquals(1, this.cache.sizeOf(link));

        long invalidationsBefore = this.cache.invalidations();
        this.cache.invalidateAt(pos(20, 0, 0));

        assertEquals(invalidationsBefore, this.cache.invalidations());
        assertFalse(this.cache.isDirty(link));
    }

    // -------------------------------------------- chunk loading (OVERVIEW §3.3)

    @Test
    void unloadedMembersAreRememberedRatherThanForgotten() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0), pos(2, 0, 0), pos(3, 0, 0));
        assertEquals(3, this.cache.sizeOf(link));

        // Pretend the far end of the cluster unloaded, then force a rescan for some unrelated reason.
        this.world.unloaded.add(pos(3, 0, 0));
        this.cache.invalidate(link);

        assertEquals(3, this.cache.sizeOf(link), "walking away must not delete half a chest room");
        assertTrue(this.cache.membersOf(link).contains(pos(3, 0, 0)));
    }

    @Test
    void aChunkComingBackRevalidatesTheClustersReachingIntoIt() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0), pos(2, 0, 0));
        assertEquals(2, this.cache.sizeOf(link));

        // While the chunk was away, the container at x=2 was removed by something we never saw.
        this.world.unloaded.add(pos(2, 0, 0));
        this.cache.invalidate(link);
        assertEquals(2, this.cache.sizeOf(link));

        this.world.unloaded.remove(pos(2, 0, 0));
        this.world.containers.remove(pos(2, 0, 0));
        this.cache.invalidateInChunk(0, 0);

        assertTrue(this.cache.isDirty(link));
        assertEquals(1, this.cache.sizeOf(link));
    }

    @Test
    void aChunkLoadElsewhereDoesNotTouchTheCluster() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0));
        this.cache.membersOf(link);

        this.cache.invalidateInChunk(40, 40);

        assertFalse(this.cache.isDirty(link));
        assertEquals(1, this.world.scans);
    }

    // ---------------------------------------------------------------- teardown

    @Test
    void forgettingALinkDropsItFromEverySpatialIndex() {
        long link = pos(0, 0, 0);
        this.world.putContainers(pos(1, 0, 0));
        this.cache.membersOf(link);
        assertEquals(1, this.cache.cachedClusterCount());

        this.cache.forget(link);

        assertEquals(0, this.cache.cachedClusterCount());
        assertEquals(0, this.cache.indexedSectionCount());

        long invalidationsBefore = this.cache.invalidations();
        this.cache.invalidateAt(pos(1, 0, 0));
        this.cache.invalidateInChunk(0, 0);
        assertEquals(invalidationsBefore, this.cache.invalidations());
    }

    @Test
    void invalidateAllMarksEveryCachedCluster() {
        this.world.putContainers(pos(1, 0, 0), pos(31, 0, 0));
        this.cache.membersOf(pos(0, 0, 0));
        this.cache.membersOf(pos(30, 0, 0));

        this.cache.invalidateAll();

        assertEquals(2, this.cache.dirtyCount());
    }

    @Test
    void clearEmptiesEverything() {
        this.world.putContainers(pos(1, 0, 0));
        this.cache.membersOf(pos(0, 0, 0));

        this.cache.clear();

        assertEquals(0, this.cache.cachedClusterCount());
        assertEquals(0, this.cache.indexedSectionCount());
        assertEquals(0, this.cache.dirtyCount());
    }

    // ------------------------------------------- an empty cluster can come back

    /**
     * The bug this pair of tests exists for: a cluster whose containers were all broken has an empty member
     * set, so a "does this block touch a member" test could never be true again, and the cluster stayed empty
     * forever. In game that read as "break the chest next to a link, put it back, and the network never sees
     * it" — and as "a link placed before its containers ignores them".
     */
    @Test
    void aContainerPlacedBackAgainstAnEmptyClusterIsFound() {
        this.world.putContainers(pos(1, 0, 0));
        assertEquals(1, this.cache.membersOf(pos(0, 0, 0)).size());

        this.world.containers.remove(pos(1, 0, 0));
        this.cache.invalidateAt(pos(1, 0, 0));
        assertTrue(this.cache.membersOf(pos(0, 0, 0)).isEmpty());

        this.world.putContainers(pos(1, 0, 0));
        this.cache.invalidateAt(pos(1, 0, 0));

        assertEquals(1, this.cache.membersOf(pos(0, 0, 0)).size());
    }

    @Test
    void aContainerPlacedAgainstALinkThatNeverHadOneIsFound() {
        assertTrue(this.cache.membersOf(pos(0, 0, 0)).isEmpty());

        this.world.putContainers(pos(0, 1, 0));
        this.cache.invalidateAt(pos(0, 1, 0));

        assertEquals(1, this.cache.membersOf(pos(0, 0, 0)).size());
    }

    @Test
    void aBlockChangeNowhereNearAnEmptyClusterStillCostsNothing() {
        this.cache.membersOf(pos(0, 0, 0));
        int before = this.world.scans;

        this.cache.invalidateAt(pos(40, 0, 40));
        this.cache.membersOf(pos(0, 0, 0));

        assertEquals(before, this.world.scans);
    }

    // -------------------------------------------------------- section packing

    @Test
    void sectionKeysGroupSixteenBlocksAndHandleNegatives() {
        assertEquals(ClusterCache.sectionOf(pos(0, 0, 0)), ClusterCache.sectionOf(pos(15, 15, 15)));
        assertFalse(ClusterCache.sectionOf(pos(15, 0, 0)) == ClusterCache.sectionOf(pos(16, 0, 0)));
        assertEquals(ClusterCache.sectionOf(pos(-1, -1, -1)), ClusterCache.sectionOf(pos(-16, -16, -16)));
        assertFalse(ClusterCache.sectionOf(pos(-1, 0, 0)) == ClusterCache.sectionOf(pos(0, 0, 0)));
    }

    @Test
    void chunkKeysIgnoreTheVertical() {
        assertEquals(
                ClusterCache.chunkKey(0, 0),
                ClusterCache.chunkOfSection(ClusterCache.sectionOf(pos(3, 200, 3))));
        assertEquals(
                ClusterCache.chunkKey(-1, 2),
                ClusterCache.chunkOfSection(ClusterCache.sectionOf(pos(-3, -50, 40))));
    }
}
