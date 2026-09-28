package vstorage.cosmetic;

/**
 * What a cable draws on each of its six sides (OVERVIEW §4.16), packed into one int.
 *
 * <p>A side of a cable is one of three things, and which one is a fact about the <em>neighbourhood</em>, not about
 * the blockstate:
 *
 * <ul>
 *   <li><b>A plain arm</b> into another cable. The two arms meet at the block boundary and the pipe runs on through
 *       it, so there is no frame line and no end face there — a run of cables reads as one line.</li>
 *   <li><b>An arm with a collar</b> into anything else it reaches: a chest, a trim, a terminal, or a cable wearing a
 *       facade (which looks like a full block, so it is treated like one). This is the user's {@code pipe_arm}: the
 *       raised rim where the neighbour's block border would be, a dark mouth on its open face, and — on a cable
 *       with a role — a band of the role's colour on the arm's last two pixels before the rim.</li>
 *   <li><b>Nothing</b>: the core's own plain face.</li>
 * </ul>
 *
 * <p><b>There used to be a fourth, a dark "port" on the core</b> wherever the pipe ran into a side and stopped. It
 * was a reading of "on the empty side make a dark entrance point", and the wrong one: the empty side meant the
 * collar's open face, the side of {@code pipe_arm} with nothing modelled against it. The core is plain on every side
 * now, and the mouth is part of the collar.
 *
 * <p><b>Game-free on purpose</b>, like {@link FaceMask}: the arithmetic here is exactly the kind a test round finds
 * wrong, and it tests in milliseconds.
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

    /** The lone cable: no neighbours, so the plain core and nothing else. */
    public static int lone() {
        return of(FaceMask.NONE, FaceMask.NONE);
    }

    public static int arms(int look) {
        return FaceMask.clamp(look);
    }

    public static int collars(int look) {
        return FaceMask.clamp(look >>> WIDTH);
    }

    /**
     * Whether the core's own face on {@code face} is drawn: only where there is no arm, which would otherwise leave
     * a quad buried inside the arm for the mesher to draw for nothing.
     */
    public static boolean coreFace(int look, int face) {
        return !FaceMask.shows(arms(look), face);
    }
}
