package vstorage.cosmetic;

/**
 * What a cable draws on each of its six sides (OVERVIEW §4.16), packed into one int.
 *
 * <p>A side of a cable is one of four things, and which one is a fact about the <em>neighbourhood</em>, not about
 * the blockstate:
 *
 * <ul>
 *   <li><b>A plain arm</b> into another cable. The two arms meet at the block boundary and the pipe runs on through
 *       it, so there is no frame line and no end face there — a run of cables reads as one line.</li>
 *   <li><b>An arm with a collar</b> into anything else it reaches: a chest, a trim, a terminal, or a cable wearing a
 *       facade (which looks like a full block, so it is treated like one). The collar is the raised rim that sits
 *       where the neighbour's block border would be.</li>
 *   <li><b>A port</b>: no arm, but the pipe runs straight into this side and stops here, so the side is its open
 *       end — a dark mouth.</li>
 *   <li><b>Nothing</b>: no arm and no pipe running at it. The side of a straight run, or the outside of a bend.</li>
 * </ul>
 *
 * <p><b>A port is derived from the arms and is not stored.</b> The rule is "no arm here, and an arm opposite" —
 * the pipe's own line ends at this face. A lone cable, with no arms at all, has a port on every side, because
 * every direction is equally the way it could be continued. The rule that lost was "every side without an arm",
 * which puts four holes in every block of a straight run and makes the side of a pipe look like the front of a
 * junction box. Deriving it is also what keeps it out of the mesher's cache key twice: the key holds the arms and
 * the collars, and the ports follow from them.
 *
 * <p><b>Game-free on purpose</b>, like {@link FaceMask}: the arithmetic here is exactly the kind a test round finds
 * wrong, and it tests in milliseconds. It relies on one fact about the face indices, which is that they are
 * {@code Direction#get3DDataValue} (see {@link FaceOverlay#index}) and so come in opposite pairs: down/up, north/
 * south, west/east are 0/1, 2/3, 4/5. The opposite of a face is therefore its index with the low bit flipped.
 */
public final class CableLook {
    /** What a block that is not a cable answers: nothing to classify, draw the model as baked. */
    public static final int NOT_CABLE = -1;

    private static final int WIDTH = FaceMask.FACE_COUNT;

    private CableLook() {}

    /**
     * The look of a cable reaching on {@code arms}, of which {@code collars} end at something that is not a cable.
     *
     * <p>A collar with no arm under it would be a rim floating in the air, so the collar set is clipped to the arm
     * set rather than trusted.
     */
    public static int of(int arms, int collars) {
        int reach = FaceMask.clamp(arms);
        return reach | (FaceMask.clamp(collars) & reach) << WIDTH;
    }

    /** The lone cable: no neighbours, so no arms, and a port on all six sides. */
    public static int lone() {
        return of(FaceMask.NONE, FaceMask.NONE);
    }

    public static int arms(int look) {
        return FaceMask.clamp(look);
    }

    public static int collars(int look) {
        return FaceMask.clamp(look >>> WIDTH);
    }

    /** The sides that show an open end — see the class comment for the rule and the one it replaced. */
    public static int ports(int look) {
        int arms = arms(look);
        if (arms == FaceMask.NONE) {
            return FaceMask.ALL;
        }
        int ports = FaceMask.NONE;
        for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
            if (!FaceMask.shows(arms, face) && FaceMask.shows(arms, opposite(face))) {
                ports = FaceMask.with(ports, face);
            }
        }
        return ports;
    }

    /**
     * Whether the core's own face on {@code face} is drawn.
     *
     * <p>Only when nothing else is there: an arm covers it (and would otherwise leave a quad buried inside the arm
     * for the mesher to draw for nothing), and a port replaces it, since the two are the same square and drawing
     * both would z-fight.
     */
    public static boolean coreFace(int look, int face) {
        return !FaceMask.shows(arms(look), face) && !FaceMask.shows(ports(look), face);
    }

    /** The face index opposite {@code face}. Relies on the pairing described in the class comment. */
    public static int opposite(int face) {
        if (face < 0 || face >= FaceMask.FACE_COUNT) {
            throw new IllegalArgumentException("face index out of range: " + face);
        }
        return face ^ 1;
    }
}
