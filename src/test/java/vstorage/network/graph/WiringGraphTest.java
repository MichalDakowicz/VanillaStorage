package vstorage.network.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.longs.LongList;
import org.junit.jupiter.api.Test;

/**
 * The network layer of the graph: what counts as one network, the single-hub invariant (OVERVIEW §3.3),
 * and the per-tick coalescing that keeps a wall of broken trims from costing a rebuild each (§10).
 */
class WiringGraphTest {
    private final WiringGraph graph = new WiringGraph();

    private static long pos(int x, int y, int z) {
        return PackedPos.of(x, y, z);
    }

    // ------------------------------------------------------------ connectivity

    @Test
    void touchingNodesAreOneNetwork() {
        this.graph.place(pos(0, 0, 0), NodeKind.TRIM);
        this.graph.place(pos(1, 0, 0), NodeKind.TRIM);

        assertEquals(1, this.graph.networkCount());
        assertTrue(this.graph.sameNetwork(pos(0, 0, 0), pos(1, 0, 0)));
    }

    @Test
    void nodesWithAGapAreSeparateNetworks() {
        this.graph.place(pos(0, 0, 0), NodeKind.TRIM);
        this.graph.place(pos(2, 0, 0), NodeKind.TRIM);

        assertEquals(2, this.graph.networkCount());
        assertFalse(this.graph.sameNetwork(pos(0, 0, 0), pos(2, 0, 0)));
    }

    @Test
    void aTrimBridgesTwoRuns() {
        this.graph.place(pos(0, 0, 0), NodeKind.TRIM);
        this.graph.place(pos(2, 0, 0), NodeKind.TRIM);
        this.graph.place(pos(1, 0, 0), NodeKind.TRIM);

        assertEquals(1, this.graph.networkCount());
        assertTrue(this.graph.sameNetwork(pos(0, 0, 0), pos(2, 0, 0)));
    }

    @Test
    void breakingTheBridgeSplitsTheNetwork() {
        for (int x = 0; x < 5; x++) {
            this.graph.place(pos(x, 0, 0), NodeKind.TRIM);
        }
        assertEquals(1, this.graph.networkCount());

        this.graph.remove(pos(2, 0, 0));

        assertEquals(2, this.graph.networkCount());
        assertFalse(this.graph.sameNetwork(pos(1, 0, 0), pos(3, 0, 0)));
    }

    @Test
    void placingOnAnOccupiedPositionChangesNothing() {
        assertTrue(this.graph.place(pos(0, 0, 0), NodeKind.TRIM));
        assertFalse(this.graph.place(pos(0, 0, 0), NodeKind.HUB));

        assertEquals(NodeKind.TRIM, this.graph.kindAt(pos(0, 0, 0)));
        assertEquals(1, this.graph.nodeCount());
    }

    @Test
    void removingAnEmptyPositionChangesNothing() {
        assertFalse(this.graph.remove(pos(7, 7, 7)));
        assertEquals(0, this.graph.nodeCount());
        assertNull(this.graph.kindAt(pos(7, 7, 7)));
    }

    // -------------------------------------------------- the single-hub invariant

    @Test
    void aGraphWithNoHubIsInert() {
        this.graph.place(pos(0, 0, 0), NodeKind.TRIM);
        this.graph.place(pos(1, 0, 0), NodeKind.TERMINAL);

        int network = this.graph.networkAt(pos(0, 0, 0));
        assertEquals(NetworkStatus.INERT, this.graph.statusOf(network));
        assertTrue(this.graph.conflictingHubs(network).isEmpty());
    }

    @Test
    void oneHubMakesTheNetworkActive() {
        this.graph.place(pos(0, 0, 0), NodeKind.HUB);
        this.graph.place(pos(1, 0, 0), NodeKind.TRIM);

        int network = this.graph.networkAt(pos(1, 0, 0));
        assertEquals(NetworkStatus.ACTIVE, this.graph.statusOf(network));
        assertEquals(LongList.of(pos(0, 0, 0)), this.graph.hubsIn(network));
        assertTrue(this.graph.conflictingHubs(network).isEmpty());
    }

    @Test
    void twoHubsOnOneGraphConflictAndBothAreFlagged() {
        this.graph.place(pos(0, 0, 0), NodeKind.HUB);
        this.graph.place(pos(1, 0, 0), NodeKind.TRIM);
        this.graph.place(pos(2, 0, 0), NodeKind.HUB);

        int network = this.graph.networkAt(pos(1, 0, 0));
        assertEquals(NetworkStatus.HUB_CONFLICT, this.graph.statusOf(network));

        LongList flagged = this.graph.conflictingHubs(network);
        assertEquals(2, flagged.size());
        assertTrue(flagged.contains(pos(0, 0, 0)));
        assertTrue(flagged.contains(pos(2, 0, 0)));
    }

    @Test
    void breakingTheBridgeResolvesAHubConflictIntoTwoActiveNetworks() {
        this.graph.place(pos(0, 0, 0), NodeKind.HUB);
        this.graph.place(pos(1, 0, 0), NodeKind.TRIM);
        this.graph.place(pos(2, 0, 0), NodeKind.HUB);
        assertEquals(NetworkStatus.HUB_CONFLICT, this.graph.statusOf(this.graph.networkAt(pos(1, 0, 0))));

        this.graph.remove(pos(1, 0, 0));

        assertEquals(NetworkStatus.ACTIVE, this.graph.statusOf(this.graph.networkAt(pos(0, 0, 0))));
        assertEquals(NetworkStatus.ACTIVE, this.graph.statusOf(this.graph.networkAt(pos(2, 0, 0))));
        assertNotEquals(this.graph.networkAt(pos(0, 0, 0)), this.graph.networkAt(pos(2, 0, 0)));
    }

    @Test
    void twoHubsOnSeparateGraphsDoNotConflict() {
        this.graph.place(pos(0, 0, 0), NodeKind.HUB);
        this.graph.place(pos(9, 0, 0), NodeKind.HUB);

        assertEquals(NetworkStatus.ACTIVE, this.graph.statusOf(this.graph.networkAt(pos(0, 0, 0))));
        assertEquals(NetworkStatus.ACTIVE, this.graph.statusOf(this.graph.networkAt(pos(9, 0, 0))));
    }

    @Test
    void anAbsentNetworkIsInertRatherThanAnError() {
        assertEquals(NetworkStatus.INERT, this.graph.statusOf(WiringGraph.NO_NETWORK));
        assertTrue(this.graph.hubsIn(WiringGraph.NO_NETWORK).isEmpty());
        assertTrue(this.graph.linksIn(WiringGraph.NO_NETWORK).isEmpty());
        assertTrue(this.graph.nodesIn(WiringGraph.NO_NETWORK).isEmpty());
        assertEquals(0, this.graph.sizeOf(WiringGraph.NO_NETWORK));
    }

    // ------------------------------------------------------------ kind lookups

    @Test
    void linksAndTerminalsAreListedPerNetwork() {
        this.graph.place(pos(0, 0, 0), NodeKind.HUB);
        this.graph.place(pos(1, 0, 0), NodeKind.TRIM);
        this.graph.place(pos(2, 0, 0), NodeKind.LINK);
        this.graph.place(pos(3, 0, 0), NodeKind.TERMINAL);
        // A second, unconnected network that must not leak into the answers.
        this.graph.place(pos(20, 0, 0), NodeKind.LINK);

        int network = this.graph.networkAt(pos(0, 0, 0));
        assertEquals(LongList.of(pos(2, 0, 0)), this.graph.linksIn(network));
        assertEquals(LongList.of(pos(3, 0, 0)), this.graph.terminalsIn(network));
    }

    @Test
    void trimsAreDeliberatelyNotIndexedByKind() {
        this.graph.place(pos(0, 0, 0), NodeKind.TRIM);
        assertThrows(IllegalArgumentException.class, () -> this.graph.positionsOfKind(NodeKind.TRIM));
    }

    @Test
    void changingKindKeepsConnectivityAndMovesTheKindSet() {
        this.graph.place(pos(0, 0, 0), NodeKind.TRIM);
        this.graph.place(pos(1, 0, 0), NodeKind.TRIM);
        int before = this.graph.networkAt(pos(0, 0, 0));

        assertTrue(this.graph.setKind(pos(0, 0, 0), NodeKind.HUB));

        assertEquals(before, this.graph.networkAt(pos(0, 0, 0)));
        assertEquals(NetworkStatus.ACTIVE, this.graph.statusOf(before));
        assertFalse(this.graph.setKind(pos(0, 0, 0), NodeKind.HUB));
    }

    @Test
    void removingAHubTakesItOutOfTheKindSet() {
        this.graph.place(pos(0, 0, 0), NodeKind.HUB);
        this.graph.place(pos(1, 0, 0), NodeKind.TRIM);
        this.graph.remove(pos(0, 0, 0));

        assertEquals(NetworkStatus.INERT, this.graph.statusOf(this.graph.networkAt(pos(1, 0, 0))));
        assertTrue(this.graph.positionsOfKind(NodeKind.HUB).isEmpty());
    }

    // ------------------------------------------------- coalescing (OVERVIEW §10)

    @Test
    void manyPlacementsInOneTickCoalesceToOneNetwork() {
        for (int x = 0; x < 80; x++) {
            this.graph.place(pos(x, 0, 0), NodeKind.TRIM);
        }

        IntSet touched = this.graph.flush();

        assertEquals(1, touched.size());
        assertTrue(touched.contains(this.graph.networkAt(pos(0, 0, 0))));
    }

    @Test
    void breakingAWallInOneTickReportsEachSurvivingPieceOnce() {
        // A 1x1x9 run, then every other node removed: eight pieces, one flush.
        for (int x = 0; x < 9; x++) {
            this.graph.place(pos(x, 0, 0), NodeKind.TRIM);
        }
        this.graph.flush();

        for (int x = 1; x < 9; x += 2) {
            this.graph.remove(pos(x, 0, 0));
        }

        IntSet touched = this.graph.flush();
        assertEquals(5, touched.size(), "the five surviving single-node networks");
        assertEquals(5, this.graph.networkCount());
    }

    @Test
    void aSecondFlushWithNoChangesIsEmpty() {
        this.graph.place(pos(0, 0, 0), NodeKind.TRIM);
        assertFalse(this.graph.flush().isEmpty());

        assertTrue(this.graph.flush().isEmpty());
        assertFalse(this.graph.hasPendingUpdates());
    }

    @Test
    void placeThenBreakInTheSameTickCostsNoRebuild() {
        this.graph.place(pos(0, 0, 0), NodeKind.TRIM);
        this.graph.flush();

        this.graph.place(pos(5, 0, 0), NodeKind.TRIM);
        this.graph.remove(pos(5, 0, 0));

        assertTrue(this.graph.flush().isEmpty(), "the node is gone, so no network needs recomputing");
    }

    @Test
    void removalReportsTheNetworksThatSurvivedIt() {
        for (int x = 0; x < 5; x++) {
            this.graph.place(pos(x, 0, 0), NodeKind.TRIM);
        }
        this.graph.flush();

        this.graph.remove(pos(2, 0, 0));

        IntSet touched = this.graph.flush();
        assertEquals(2, touched.size());
        assertTrue(touched.contains(this.graph.networkAt(pos(1, 0, 0))));
        assertTrue(touched.contains(this.graph.networkAt(pos(3, 0, 0))));
    }

    @Test
    void clearEmptiesEverything() {
        this.graph.place(pos(0, 0, 0), NodeKind.HUB);
        this.graph.place(pos(1, 0, 0), NodeKind.LINK);
        this.graph.clear();

        assertEquals(0, this.graph.nodeCount());
        assertEquals(0, this.graph.networkCount());
        assertTrue(this.graph.positionsOfKind(NodeKind.HUB).isEmpty());
        assertTrue(this.graph.positionsOfKind(NodeKind.LINK).isEmpty());
        assertFalse(this.graph.hasPendingUpdates());
    }
}
