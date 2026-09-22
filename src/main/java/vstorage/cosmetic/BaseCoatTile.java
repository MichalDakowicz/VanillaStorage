package vstorage.cosmetic;

/**
 * Which of the five base-coat tiles a patch of a face should draw (OVERVIEW §8.6).
 *
 * <p>The base coat is one frame drawn on every block in the mod (§8.1). A frame that continues across a join is
 * the whole point of §8.6: a wall of trims should read as a wall, not as a stack of boxes. That needs five
 * pictures rather than one — the frame with all four edges, with none, with two, and with only the corner
 * elbows — and a rule saying which one goes where.
 *
 * <p><b>A face is drawn as four independent quadrants, not as one of forty-seven whole tiles.</b> The
 * alternative was the classic 47-case atlas, and it loses on both axes that matter here: it is 47 pictures to
 * draw against 5, and the 47 have to be kept mutually consistent by hand for ever. Splitting the face means each
 * quadrant asks three questions — is the neighbour along u connected, along v, and diagonally between them — and
 * the same five pictures answer every combination. This is the layout SuperMartijn642's Fusion calls
 * {@code pieced}; the table below is the same table, arrived at independently because there are only five
 * sensible answers to three booleans.
 *
 * <p><b>Game-free on purpose</b> (CLAUDE.md: anything that is really an algorithm gets no {@code net.minecraft}
 * imports so it can be unit-tested instantly). Everything here is in <em>texture</em> space — u and v, not north
 * and east — because the caller is the only thing that knows how a baked quad's u axis ended up pointing after a
 * blockstate rotation, and a class that guessed would be wrong on the top face of every rotated block.
 *
 * <p><b>v increases downward</b>, as it does everywhere in Minecraft's UVs: {@link #V_NEG} is the neighbour
 * <em>above</em> a face's texture, not below it. Getting this backwards mirrors the frame's bevel — the base coat
 * is lit from the top-left (§8.5) — and the symptom is a wall whose highlights run the wrong way, which is subtle
 * enough to survive a test round.
 */
public final class BaseCoatTile {
    /** How many tiles the base coat is drawn as. The atlas cost of §8.6, and the whole art budget. */
    public static final int TILE_COUNT = 5;

    /** All four edges framed: a block with no neighbour of its own kind. Also every item icon and particle. */
    public static final int ISOLATED = 0;

    /** No edges: a patch surrounded on all three relevant sides, in the middle of a wall. */
    public static final int INTERIOR = 1;

    /** Framed left and right, open top and bottom: a vertical run. */
    public static final int COLUMN = 2;

    /** Framed top and bottom, open left and right: a horizontal run. */
    public static final int ROW = 3;

    /** Only the corner elbows: both edges continue but the diagonal does not, so the inside corner is drawn. */
    public static final int CORNER = 4;

    // The eight neighbours of a face, in texture space. Four edges and four diagonals; the four cube corners
    // never appear because a face quadrant's diagonal neighbour is a cube *edge* neighbour, not a corner one.

    /** The neighbour at lower u — to the left of the texture. */
    public static final int U_NEG = 1 << 0;

    /** The neighbour at higher u — to the right of the texture. */
    public static final int U_POS = 1 << 1;

    /** The neighbour at lower v — <em>above</em> the texture. */
    public static final int V_NEG = 1 << 2;

    /** The neighbour at higher v — <em>below</em> the texture. */
    public static final int V_POS = 1 << 3;

    public static final int UNEG_VNEG = 1 << 4;
    public static final int UPOS_VNEG = 1 << 5;
    public static final int UNEG_VPOS = 1 << 6;
    public static final int UPOS_VPOS = 1 << 7;

    /** Nothing connected: the ring of a block standing on its own. */
    public static final int NONE = 0;

    /** Everything connected: the ring of a patch buried in a wall. */
    public static final int ALL = 0xFF;

    /** The four edges, for the tests that do not care which diagonals are set. */
    public static final int EDGES = U_NEG | U_POS | V_NEG | V_POS;

    /**
     * Tile per (u-neighbour, v-neighbour, diagonal), indexed {@code alongU | alongV << 1 | diagonal << 2}.
     *
     * <p><b>The diagonal only ever changes the answer when both edges are already connected</b> — compare index
     * 3 with index 7, and then every other pair differing only in bit 2. That is not an accident of the table, it
     * is the whole reason §8.6 needs no network lookup: the case where the diagonal matters is exactly the case
     * where an L-shaped path of two connected neighbours already reaches it, so a diagonal that passes the
     * connection test is on the same network as this block by construction. See §8.6 for the argument written
     * out.
     */
    private static final int[] QUADRANT_TILE = {
        ISOLATED, // 0: nothing               -> keep both edges
        ROW,      // 1: along u               -> the run is horizontal, frame stays top and bottom
        COLUMN,   // 2: along v               -> the run is vertical, frame stays left and right
        CORNER,   // 3: both edges, no corner -> an inside corner, so draw the elbow
        ISOLATED, // 4: diagonal only         -> nothing touches this quadrant's edges
        ROW,      // 5: along u  + diagonal
        COLUMN,   // 6: along v  + diagonal
        INTERIOR  // 7: everything            -> nothing to frame
    };

    private BaseCoatTile() {}

    /**
     * The tile one quadrant of a face draws.
     *
     * @param ring the face's eight neighbours, as {@link #U_NEG} and friends
     * @param posU whether this quadrant is the half of the face at higher u
     * @param posV whether this quadrant is the half of the face at higher v (the <em>lower</em> half on screen)
     */
    public static int quadrantTile(int ring, boolean posU, boolean posV) {
        boolean alongU = (ring & (posU ? U_POS : U_NEG)) != 0;
        boolean alongV = (ring & (posV ? V_POS : V_NEG)) != 0;
        int diagonalBit = posU ? (posV ? UPOS_VPOS : UPOS_VNEG) : (posV ? UNEG_VPOS : UNEG_VNEG);
        boolean diagonal = (ring & diagonalBit) != 0;
        return QUADRANT_TILE[(alongU ? 1 : 0) | (alongV ? 1 : 0) << 1 | (diagonal ? 1 : 0) << 2];
    }

    /**
     * The single tile that draws this whole face, or {@code -1} when it takes four quadrants.
     *
     * <p>Not an optimisation of the maths — it is an optimisation of the <em>geometry</em>. Five of the possible
     * rings are exactly one of the five pictures, and between them they are almost every block in a real base:
     * the lone block, the four-way interior, and the three run shapes. Answering those with the one quad the
     * model already baked, instead of four quarter-quads, keeps a wall of trims at six quads a block rather than
     * twenty-four — and §10 is the reason to care about a factor of four in a chunk mesh.
     */
    public static int wholeFaceTile(int ring) {
        int edges = ring & EDGES;
        if (edges == NONE) {
            // No edge connects, so no quadrant can lose an edge, whatever the diagonals say.
            return ISOLATED;
        }
        if (ring == ALL) {
            return INTERIOR;
        }
        if (edges == (V_NEG | V_POS)) {
            return COLUMN;
        }
        if (edges == (U_NEG | U_POS)) {
            return ROW;
        }
        if (edges == EDGES && (ring & ~EDGES) == 0) {
            return CORNER;
        }
        return -1;
    }
}
