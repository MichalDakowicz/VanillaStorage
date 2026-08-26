package vstorage.cosmetic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Which base-coat tile a quadrant draws (OVERVIEW §8.6). */
class BaseCoatTileTest {
    @Test
    @DisplayName("a block on its own keeps all four edges of its frame")
    void isolatedKeepsItsFrame() {
        assertEquals(BaseCoatTile.ISOLATED, BaseCoatTile.wholeFaceTile(BaseCoatTile.NONE));
        for (boolean posU : new boolean[] {false, true}) {
            for (boolean posV : new boolean[] {false, true}) {
                assertEquals(BaseCoatTile.ISOLATED, BaseCoatTile.quadrantTile(BaseCoatTile.NONE, posU, posV));
            }
        }
    }

    @Test
    @DisplayName("a patch surrounded on every side draws no frame at all")
    void interiorDrawsNoFrame() {
        assertEquals(BaseCoatTile.INTERIOR, BaseCoatTile.wholeFaceTile(BaseCoatTile.ALL));
        for (boolean posU : new boolean[] {false, true}) {
            for (boolean posV : new boolean[] {false, true}) {
                assertEquals(BaseCoatTile.INTERIOR, BaseCoatTile.quadrantTile(BaseCoatTile.ALL, posU, posV));
            }
        }
    }

    @Test
    @DisplayName("a horizontal run keeps top and bottom; a vertical run keeps left and right")
    void runsKeepTheEdgesTheRunDoesNotCross() {
        int horizontal = BaseCoatTile.U_NEG | BaseCoatTile.U_POS;
        int vertical = BaseCoatTile.V_NEG | BaseCoatTile.V_POS;

        assertEquals(BaseCoatTile.ROW, BaseCoatTile.wholeFaceTile(horizontal));
        assertEquals(BaseCoatTile.COLUMN, BaseCoatTile.wholeFaceTile(vertical));
        // And the quadrants agree, which is what makes the whole-face shortcut a shortcut rather than a second
        // rule that could drift from the first.
        for (boolean posU : new boolean[] {false, true}) {
            for (boolean posV : new boolean[] {false, true}) {
                assertEquals(BaseCoatTile.ROW, BaseCoatTile.quadrantTile(horizontal, posU, posV));
                assertEquals(BaseCoatTile.COLUMN, BaseCoatTile.quadrantTile(vertical, posU, posV));
            }
        }
    }

    @Test
    @DisplayName("four edges with no diagonals is the inside corner, drawn as elbows")
    void insideCornerDrawsElbows() {
        assertEquals(BaseCoatTile.CORNER, BaseCoatTile.wholeFaceTile(BaseCoatTile.EDGES));
        for (boolean posU : new boolean[] {false, true}) {
            for (boolean posV : new boolean[] {false, true}) {
                assertEquals(BaseCoatTile.CORNER, BaseCoatTile.quadrantTile(BaseCoatTile.EDGES, posU, posV));
            }
        }
    }

    /**
     * The load-bearing property of §8.6: a diagonal that nothing else reaches cannot change the picture.
     *
     * <p>This is the test that lets §8.6 skip a network lookup entirely. If a diagonal could matter while one of
     * its two edges was disconnected, that diagonal might be a block on a different network and the frame would
     * have to ask the graph. Because it cannot, the diagonal is always reachable through an L of two connected
     * neighbours, so same-dye already implies same-network. Break this and the argument in §8.6 is void.
     */
    @Test
    @DisplayName("the diagonal only changes the answer when both of its edges are connected")
    void diagonalOnlyMattersInsideACorner() {
        for (boolean posU : new boolean[] {false, true}) {
            for (boolean posV : new boolean[] {false, true}) {
                int edgeU = posU ? BaseCoatTile.U_POS : BaseCoatTile.U_NEG;
                int edgeV = posV ? BaseCoatTile.V_POS : BaseCoatTile.V_NEG;
                int diagonal = diagonalBit(posU, posV);

                for (int ring = 0; ring <= BaseCoatTile.ALL; ring++) {
                    int without = ring & ~diagonal;
                    int with = ring | diagonal;
                    boolean bothEdges = (ring & edgeU) != 0 && (ring & edgeV) != 0;

                    int tileWithout = BaseCoatTile.quadrantTile(without, posU, posV);
                    int tileWith = BaseCoatTile.quadrantTile(with, posU, posV);

                    if (bothEdges) {
                        assertNotEquals(
                                tileWithout,
                                tileWith,
                                "inside a corner the diagonal has to decide elbow against interior");
                    } else {
                        assertEquals(
                                tileWithout,
                                tileWith,
                                "outside a corner the diagonal may not be consulted at all");
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("a quadrant reads only its own three neighbours, never the far side of the face")
    void quadrantIgnoresTheOppositeEdges() {
        // The top-left quadrant with its own two edges connected and its diagonal missing is a corner, and it
        // stays a corner however the other two edges and three diagonals are set. Anything else would mean one
        // quadrant's picture depended on a join it does not touch, and a wall would ripple when a block on the
        // far side of the face changed.
        int mine = BaseCoatTile.U_NEG | BaseCoatTile.V_NEG;
        int others = BaseCoatTile.U_POS
                | BaseCoatTile.V_POS
                | BaseCoatTile.UPOS_VNEG
                | BaseCoatTile.UNEG_VPOS
                | BaseCoatTile.UPOS_VPOS;

        for (int extra = 0; extra <= others; extra++) {
            if ((extra & ~others) != 0) {
                continue;
            }
            assertEquals(BaseCoatTile.CORNER, BaseCoatTile.quadrantTile(mine | extra, false, false));
        }
    }

    @Test
    @DisplayName("every whole-face answer is one the quadrants would have given anyway")
    void wholeFaceShortcutNeverDisagrees() {
        for (int ring = 0; ring <= BaseCoatTile.ALL; ring++) {
            int whole = BaseCoatTile.wholeFaceTile(ring);
            if (whole < 0) {
                continue;
            }
            for (boolean posU : new boolean[] {false, true}) {
                for (boolean posV : new boolean[] {false, true}) {
                    assertEquals(
                            whole,
                            BaseCoatTile.quadrantTile(ring, posU, posV),
                            "ring " + Integer.toBinaryString(ring) + " claimed one tile for the whole face");
                }
            }
        }
    }

    @Test
    @DisplayName("every ring resolves to a tile that exists")
    void everyRingIsDrawable() {
        for (int ring = 0; ring <= BaseCoatTile.ALL; ring++) {
            int whole = BaseCoatTile.wholeFaceTile(ring);
            assertTrue(whole == -1 || whole < BaseCoatTile.TILE_COUNT);
            for (boolean posU : new boolean[] {false, true}) {
                for (boolean posV : new boolean[] {false, true}) {
                    int tile = BaseCoatTile.quadrantTile(ring, posU, posV);
                    assertTrue(
                            tile >= 0 && tile < BaseCoatTile.TILE_COUNT,
                            "ring " + Integer.toBinaryString(ring) + " asked for tile " + tile);
                }
            }
        }
    }

    private static int diagonalBit(boolean posU, boolean posV) {
        if (posU) {
            return posV ? BaseCoatTile.UPOS_VPOS : BaseCoatTile.UPOS_VNEG;
        }
        return posV ? BaseCoatTile.UNEG_VPOS : BaseCoatTile.UNEG_VNEG;
    }
}
