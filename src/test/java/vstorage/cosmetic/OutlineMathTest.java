package vstorage.cosmetic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The Tuner reveal's silhouette rule (OVERVIEW §4.2, §4.12). */
class OutlineMathTest {

    /** A group as a set of coordinate triples, which is the shape the reveal's own sets have. */
    private static OutlineMath.Membership group(int[]... positions) {
        Set<String> members = new HashSet<>();
        for (int[] position : positions) {
            members.add(position[0] + "," + position[1] + "," + position[2]);
        }
        return (x, y, z) -> members.contains(x + "," + y + "," + z);
    }

    /** Every edge of one block that the rule would draw. */
    private static int drawn(OutlineMath.Membership group, int x, int y, int z) {
        int count = 0;
        for (int along = OutlineMath.AXIS_X; along <= OutlineMath.AXIS_Z; along++) {
            for (int first = 0; first < 2; first++) {
                for (int second = 0; second < 2; second++) {
                    if (!OutlineMath.interior(group, x, y, z, along, first, second)) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    @Test
    @DisplayName("a lone block is drawn as a whole box")
    void loneBlockKeepsTwelveEdges() {
        assertEquals(12, drawn(group(new int[] {0, 0, 0}), 0, 0, 0));
    }

    @Test
    @DisplayName("two blocks side by side lose the four edges of the face they share")
    void neighboursShareAFace() {
        OutlineMath.Membership pair = group(new int[] {0, 0, 0}, new int[] {1, 0, 0});
        // Twelve minus the four edges around the shared +X face. The pair reads as one long box.
        assertEquals(8, drawn(pair, 0, 0, 0));
        assertEquals(8, drawn(pair, 1, 0, 0));
    }

    @Test
    @DisplayName("the middle of a run of three contributes only its long edges")
    void middleOfARunIsMostlyInterior() {
        OutlineMath.Membership run =
                group(new int[] {0, 0, 0}, new int[] {1, 0, 0}, new int[] {2, 0, 0});
        // Both end faces buried, so all eight of their edges go and only the four along X survive.
        assertEquals(4, drawn(run, 1, 0, 0));
    }

    @Test
    @DisplayName("a block surrounded on every side draws nothing at all")
    void fullyEnclosedDrawsNothing() {
        OutlineMath.Membership shell = group(
                new int[] {0, 0, 0},
                new int[] {1, 0, 0},
                new int[] {-1, 0, 0},
                new int[] {0, 1, 0},
                new int[] {0, -1, 0},
                new int[] {0, 0, 1},
                new int[] {0, 0, -1});
        assertEquals(0, drawn(shell, 0, 0, 0));
    }

    @Test
    @DisplayName("the interior test asks about faces, not diagonals")
    void interiorLooksAtBothPinnedAxes() {
        // A neighbour on only one of an edge's two faces is enough to bury it, which is what makes an L-shaped
        // bank of drawers one shape rather than two boxes meeting at a seam.
        OutlineMath.Membership pair = group(new int[] {0, 0, 0}, new int[] {0, 1, 0});
        // An edge running along X, pinned in Y and Z. Y-side 1 is the neighbour above, so it is interior.
        int yIndex = OutlineMath.otherAxis(OutlineMath.AXIS_X, 0) == OutlineMath.AXIS_Y ? 0 : 1;
        assertTrue(yIndex == 0
                ? OutlineMath.interior(pair, 0, 0, 0, OutlineMath.AXIS_X, 1, 0)
                : OutlineMath.interior(pair, 0, 0, 0, OutlineMath.AXIS_X, 0, 1));
        // And the edge on the far side, away from the neighbour, survives.
        assertFalse(yIndex == 0
                ? OutlineMath.interior(pair, 0, 0, 0, OutlineMath.AXIS_X, 0, 0)
                : OutlineMath.interior(pair, 0, 0, 0, OutlineMath.AXIS_X, 0, 0));
    }

    @Test
    @DisplayName("the pinned axes of an edge are the two it does not run along, in order")
    void axisPairingIsDeterministic() {
        assertEquals(OutlineMath.AXIS_Y, OutlineMath.otherAxis(OutlineMath.AXIS_X, 0));
        assertEquals(OutlineMath.AXIS_Z, OutlineMath.otherAxis(OutlineMath.AXIS_X, 1));
        assertEquals(OutlineMath.AXIS_X, OutlineMath.otherAxis(OutlineMath.AXIS_Y, 0));
        assertEquals(OutlineMath.AXIS_Z, OutlineMath.otherAxis(OutlineMath.AXIS_Y, 1));
        assertEquals(OutlineMath.AXIS_X, OutlineMath.otherAxis(OutlineMath.AXIS_Z, 0));
        assertEquals(OutlineMath.AXIS_Y, OutlineMath.otherAxis(OutlineMath.AXIS_Z, 1));
    }

    @Test
    @DisplayName("a mark on a pinned axis sits outside the block, never inside it")
    void pinnedCoordinatesLeaveTheBlock() {
        double offset = 0.03;
        // Along X, pinned in Y and Z. Side 0 is below/behind the block, side 1 above/in front.
        assertEquals(1.0 / 3.0, OutlineMath.coordinate(
                OutlineMath.AXIS_X, OutlineMath.AXIS_X, 1.0 / 3.0, 0, 0, offset));
        assertEquals(-offset, OutlineMath.coordinate(
                OutlineMath.AXIS_X, OutlineMath.AXIS_Y, 1.0 / 3.0, 0, 0, offset));
        assertEquals(1.0 + offset, OutlineMath.coordinate(
                OutlineMath.AXIS_X, OutlineMath.AXIS_Y, 1.0 / 3.0, 1, 0, offset));
        assertEquals(1.0 + offset, OutlineMath.coordinate(
                OutlineMath.AXIS_X, OutlineMath.AXIS_Z, 1.0 / 3.0, 0, 1, offset));
    }
}
