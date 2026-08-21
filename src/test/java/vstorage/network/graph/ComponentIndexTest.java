package vstorage.network.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Connectivity behaviour of {@link ComponentIndex} — the structure clusters and networks rest on. */
class ComponentIndexTest {
    private final ComponentIndex index = new ComponentIndex();

    private static long at(int x, int y, int z) {
        return PackedPos.of(x, y, z);
    }

    @Test
    void emptyIndexHasNothing() {
        assertEquals(0, this.index.nodeCount());
        assertEquals(0, this.index.componentCount());
        assertEquals(ComponentIndex.NO_COMPONENT, this.index.componentOf(at(0, 0, 0)));
        assertFalse(this.index.contains(at(0, 0, 0)));
    }

    @Test
    void addingIsIdempotent() {
        assertTrue(this.index.add(at(0, 0, 0)));
        assertFalse(this.index.add(at(0, 0, 0)));
        assertEquals(1, this.index.nodeCount());
        assertEquals(1, this.index.componentCount());
    }

    @Test
    void removingAbsentPositionChangesNothing() {
        this.index.add(at(0, 0, 0));
        assertFalse(this.index.remove(at(5, 5, 5)));
        assertEquals(1, this.index.nodeCount());
    }

    @Test
    void faceSharingPositionsFormOneComponent() {
        this.index.add(at(0, 0, 0));
        this.index.add(at(1, 0, 0));
        assertEquals(1, this.index.componentCount());
        assertTrue(this.index.connected(at(0, 0, 0), at(1, 0, 0)));
    }

    @Test
    void diagonalPositionsStaySeparate() {
        this.index.add(at(0, 0, 0));
        this.index.add(at(1, 1, 0));
        assertEquals(2, this.index.componentCount());
        assertFalse(this.index.connected(at(0, 0, 0), at(1, 1, 0)));
    }

    @Test
    void aBridgeMergesTwoComponents() {
        this.index.add(at(0, 0, 0));
        this.index.add(at(2, 0, 0));
        assertEquals(2, this.index.componentCount());

        this.index.add(at(1, 0, 0));
        assertEquals(1, this.index.componentCount());
        assertEquals(3, this.index.nodeCount());
        assertTrue(this.index.connected(at(0, 0, 0), at(2, 0, 0)));
        assertEquals(1, this.index.merges());
    }

    @Test
    void oneBlockCanMergeSixComponentsAtOnce() {
        long centre = at(0, 0, 0);
        long[] arms = new long[PackedPos.FACE_COUNT];
        PackedPos.neighbors(centre, arms);
        for (long arm : arms) {
            this.index.add(arm);
        }
        assertEquals(6, this.index.componentCount());

        this.index.add(centre);
        assertEquals(1, this.index.componentCount());
        assertEquals(7, this.index.nodeCount());
        assertEquals(5, this.index.merges(), "five of the six arms get folded into the largest");
    }

    @Test
    void removingALeafDoesNotSplit() {
        for (int x = 0; x < 5; x++) {
            this.index.add(at(x, 0, 0));
        }
        int before = this.index.componentOf(at(0, 0, 0));

        assertTrue(this.index.remove(at(4, 0, 0)));
        assertEquals(1, this.index.componentCount());
        assertEquals(4, this.index.nodeCount());
        assertEquals(before, this.index.componentOf(at(0, 0, 0)), "the surviving side keeps its id");
        assertEquals(0, this.index.splits());
        assertEquals(0, this.index.lastWalkNodes(), "a leaf removal needs no reachability walk");
    }

    @Test
    void removingTheMiddleOfALineSplitsIt() {
        for (int x = 0; x < 5; x++) {
            this.index.add(at(x, 0, 0));
        }

        this.index.remove(at(2, 0, 0));
        assertEquals(2, this.index.componentCount());
        assertEquals(4, this.index.nodeCount());
        assertFalse(this.index.connected(at(1, 0, 0), at(3, 0, 0)));
        assertTrue(this.index.connected(at(0, 0, 0), at(1, 0, 0)));
        assertTrue(this.index.connected(at(3, 0, 0), at(4, 0, 0)));
        assertEquals(1, this.index.splits());
    }

    @Test
    void removingFromARingKeepsItConnected() {
        // A 4x4 ring in the y=0 plane: every node has two neighbours, so removing one leaves the rest
        // reachable the long way round. This is the early-out path.
        for (int x = 0; x < 4; x++) {
            this.index.add(at(x, 0, 0));
            this.index.add(at(x, 0, 3));
        }
        for (int z = 1; z < 3; z++) {
            this.index.add(at(0, 0, z));
            this.index.add(at(3, 0, z));
        }
        assertEquals(1, this.index.componentCount());
        int nodes = this.index.nodeCount();

        this.index.remove(at(1, 0, 0));
        assertEquals(1, this.index.componentCount(), "the ring is still one component");
        assertEquals(nodes - 1, this.index.nodeCount());
        assertEquals(0, this.index.splits());
        assertTrue(this.index.lastWalkNodes() > 0, "proving connectivity required a walk");
    }

    @Test
    void removingAJunctionSplitsIntoThree() {
        long centre = at(0, 0, 0);
        this.index.add(centre);
        this.index.add(at(1, 0, 0));
        this.index.add(at(2, 0, 0));
        this.index.add(at(-1, 0, 0));
        this.index.add(at(-2, 0, 0));
        this.index.add(at(0, 0, 1));
        this.index.add(at(0, 0, 2));
        assertEquals(1, this.index.componentCount());

        this.index.remove(centre);
        assertEquals(3, this.index.componentCount());
        assertEquals(6, this.index.nodeCount());
        assertEquals(2, this.index.splits(), "the largest arm keeps the old id, two get fresh ones");
        assertFalse(this.index.connected(at(1, 0, 0), at(-1, 0, 0)));
        assertFalse(this.index.connected(at(1, 0, 0), at(0, 0, 1)));
    }

    @Test
    void splitThenRebridgeRestoresOneComponent() {
        for (int x = 0; x < 5; x++) {
            this.index.add(at(x, 0, 0));
        }
        this.index.remove(at(2, 0, 0));
        assertEquals(2, this.index.componentCount());

        this.index.add(at(2, 0, 0));
        assertEquals(1, this.index.componentCount());
        assertTrue(this.index.connected(at(0, 0, 0), at(4, 0, 0)));
    }

    @Test
    void theLargestSideKeepsItsComponentIdOnSplit() {
        // A long arm and a short stub off one block: chipping the joint should renumber the stub.
        for (int x = 0; x <= 20; x++) {
            this.index.add(at(x, 0, 0));
        }
        this.index.add(at(21, 0, 0));
        this.index.add(at(22, 0, 0));
        int original = this.index.componentOf(at(0, 0, 0));

        this.index.remove(at(21, 0, 0));
        assertEquals(original, this.index.componentOf(at(0, 0, 0)), "the big side is untouched");
        assertNotEquals(original, this.index.componentOf(at(22, 0, 0)));
        assertEquals(1, this.index.splits());
    }

    @Test
    void nodesInReportsMembership() {
        this.index.add(at(0, 0, 0));
        this.index.add(at(1, 0, 0));
        this.index.add(at(9, 9, 9));

        int component = this.index.componentOf(at(0, 0, 0));
        assertEquals(2, this.index.sizeOfComponent(component));
        assertTrue(this.index.nodesIn(component).contains(at(1, 0, 0)));
        assertFalse(this.index.nodesIn(component).contains(at(9, 9, 9)));
        assertTrue(this.index.nodesIn(ComponentIndex.NO_COMPONENT).isEmpty());
    }

    @Test
    void clearResetsEverything() {
        this.index.add(at(0, 0, 0));
        this.index.add(at(1, 0, 0));
        this.index.clear();
        assertEquals(0, this.index.nodeCount());
        assertEquals(0, this.index.componentCount());
        assertEquals(0, this.index.merges());
    }

    @Test
    void aSolidSlabIsOneComponentAndDissolvesCleanly() {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                for (int y = 0; y < 2; y++) {
                    this.index.add(at(x, y, z));
                }
            }
        }
        assertEquals(1, this.index.componentCount());
        assertEquals(128, this.index.nodeCount());

        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                for (int y = 0; y < 2; y++) {
                    this.index.remove(at(x, y, z));
                }
            }
        }
        assertEquals(0, this.index.nodeCount());
        assertEquals(0, this.index.componentCount());
    }
}
