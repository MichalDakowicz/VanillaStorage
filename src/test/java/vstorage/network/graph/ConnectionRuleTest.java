package vstorage.network.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import org.junit.jupiter.api.Test;

/**
 * Colour-aware connectivity (OVERVIEW §3.2, §13 Q4), tested without a world.
 *
 * <p>Colour segregation is the one Phase 2 feature that reaches into the graph core, and the core is where a
 * mistake is worst: adjacency is consulted when merging, when splitting and during the re-walk after a removal,
 * and a rule honoured by only two of the three would produce networks that are correct until somebody breaks a
 * block. These tests use a stand-in colouring rather than dyes, because what is under test is that the rule is
 * obeyed everywhere, not what the rule happens to say.
 */
class ConnectionRuleTest {
    private static final int NONE = 0;

    private final Long2IntMap colours = new Long2IntOpenHashMap();
    private final ComponentIndex index = new ComponentIndex();

    ConnectionRuleTest() {
        this.colours.defaultReturnValue(NONE);
        // The mod's own rule: an uncoloured node joins anything, two coloured ones only join if they match.
        this.index.setConnectionRule((a, b) -> {
            int first = this.colours.get(a);
            int second = this.colours.get(b);
            return first == NONE || second == NONE || first == second;
        });
    }

    private static long at(int x) {
        return PackedPos.of(x, 0, 0);
    }

    private void paint(int x, int colour) {
        this.colours.put(at(x), colour);
    }

    @Test
    void matchingColoursMerge() {
        this.paint(0, 1);
        this.paint(1, 1);

        this.index.add(at(0));
        this.index.add(at(1));

        assertEquals(this.index.componentOf(at(0)), this.index.componentOf(at(1)));
    }

    @Test
    void differentColoursDoNotMerge() {
        this.paint(0, 1);
        this.paint(1, 2);

        this.index.add(at(0));
        this.index.add(at(1));

        assertNotEquals(this.index.componentOf(at(0)), this.index.componentOf(at(1)));
        assertEquals(2, this.index.componentCount());
    }

    @Test
    void anUncolouredNodeJoinsBothSides() {
        // The rule that makes the toggle safe to switch on in a built world: everything already placed is
        // uncoloured, so nothing that was one network becomes two.
        this.paint(0, 1);
        this.paint(2, 2);

        this.index.add(at(0));
        this.index.add(at(1));
        this.index.add(at(2));

        assertEquals(1, this.index.componentCount());
    }

    @Test
    void removingTheUncolouredBridgeSplitsTheRun() {
        this.paint(0, 1);
        this.paint(2, 2);
        this.index.add(at(0));
        this.index.add(at(1));
        this.index.add(at(2));

        this.index.remove(at(1));

        // The re-walk after a removal has to obey the rule too, or the two halves would still look joined.
        assertNotEquals(this.index.componentOf(at(0)), this.index.componentOf(at(2)));
    }

    @Test
    void recolouringInThePlaceOfARemoveAndPlaceSplitsANetwork() {
        for (int x = 0; x < 5; x++) {
            this.index.add(at(x));
        }
        assertEquals(1, this.index.componentCount());

        // What NetworkGraphData.recolour does: a colour change is a connectivity change, expressed with the
        // two operations that already know how to split and merge.
        this.index.remove(at(2));
        this.paint(2, 7);
        this.paint(0, 1);
        this.paint(1, 1);
        this.index.add(at(2));

        assertNotEquals(this.index.componentOf(at(1)), this.index.componentOf(at(2)));
        assertNotEquals(this.index.componentOf(at(1)), this.index.componentOf(at(3)));
    }

    @Test
    void aRuleThatRefusesEverythingLeavesEveryNodeAlone() {
        this.index.setConnectionRule((a, b) -> false);
        for (int x = 0; x < 4; x++) {
            this.index.add(at(x));
        }

        assertEquals(4, this.index.componentCount());
    }

    @Test
    void theDefaultRuleIsPlainAdjacency() {
        ComponentIndex plain = new ComponentIndex();
        for (int x = 0; x < 4; x++) {
            plain.add(at(x));
        }

        assertEquals(1, plain.componentCount());
    }
}
