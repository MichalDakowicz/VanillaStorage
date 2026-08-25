package vstorage.cosmetic;

/**
 * Which edges of a set of blocks are on its outside (OVERVIEW §4.2, §4.12).
 *
 * <p>This is the arithmetic behind the Tuner's reveal: given a group of blocks, draw the edges that are on the
 * group's silhouette and skip the ones buried inside it, so that a row of six chests reads as one long box rather
 * than as six boxes and a wall of them reads as one rectangle.
 *
 * <p><b>Minecraft-free on purpose</b>, like {@link vstorage.automation.NodeMath} and
 * {@link vstorage.salvage.SalvageMath} and for the same reason: it is a rule about integers that decides whether
 * a picture is legible, the caller is a render pass that cannot be tested at all, and "does an L-shaped bank of
 * drawers draw as one shape" is a question a test can answer in a millisecond. Axes are plain {@code 0/1/2}
 * rather than {@code Direction.Axis} to keep it that way.
 *
 * <p>An edge is named by the axis it <b>runs along</b> plus which side of the block it sits on in each of the two
 * axes it is pinned to — so twelve edges are three axes times two times two.
 */
public final class OutlineMath {
    public static final int AXIS_X = 0;
    public static final int AXIS_Y = 1;
    public static final int AXIS_Z = 2;

    /** Whether a position belongs to the group being outlined. */
    public interface Membership {
        boolean contains(int x, int y, int z);
    }

    private OutlineMath() {}

    /**
     * The {@code index}-th axis that is not {@code along}, in X-Y-Z order.
     *
     * <p>Deterministic so that "the first pinned axis" means the same thing to the interior test and to the
     * coordinate that is derived from it. An edge whose two sides were interpreted in a different order by those
     * two would be tested for one edge and drawn at another.
     */
    public static int otherAxis(int along, int index) {
        int seen = 0;
        for (int axis = AXIS_X; axis <= AXIS_Z; axis++) {
            if (axis == along) {
                continue;
            }
            if (seen++ == index) {
                return axis;
            }
        }
        throw new IllegalArgumentException("no axis " + index + " other than " + along);
    }

    /**
     * Whether an edge is inside the group rather than on its silhouette.
     *
     * <p>An edge belongs to two of the block's faces. If the neighbour across <b>either</b> of them is also in
     * the group, that face is buried and the edge is not part of the outline. Two chests side by side therefore
     * lose the four edges of the face they share and read as one box; a flat wall keeps only its rectangle; a
     * lone chest keeps all twelve edges.
     *
     * <p>Deliberately not the stricter "and the diagonal neighbour too" test. The looser rule occasionally drops
     * an edge at a concave corner where a pedant would keep it, and it is the rule that makes an L-shaped bank
     * of drawers read as one shape rather than as two boxes meeting at a seam.
     *
     * @param along      the axis the edge runs along
     * @param firstSide  0 or 1: which side of the block, along {@code otherAxis(along, 0)}
     * @param secondSide 0 or 1: the same, along {@code otherAxis(along, 1)}
     */
    public static boolean interior(
            Membership group, int x, int y, int z, int along, int firstSide, int secondSide) {
        int first = otherAxis(along, 0);
        int second = otherAxis(along, 1);
        return neighbour(group, x, y, z, first, firstSide)
                || neighbour(group, x, y, z, second, secondSide);
    }

    private static boolean neighbour(Membership group, int x, int y, int z, int axis, int side) {
        int step = side == 0 ? -1 : 1;
        return group.contains(
                x + (axis == AXIS_X ? step : 0),
                y + (axis == AXIS_Y ? step : 0),
                z + (axis == AXIS_Z ? step : 0));
    }

    /**
     * One coordinate of a point on an edge, as an offset from the block's own corner.
     *
     * <p>Along the edge's own axis the point is wherever the caller asked for — a third and two thirds of the
     * way across make a dashed line. On the two axes the edge is pinned to it sits a hair <em>outside</em> the
     * surface, so the mark is in open air rather than inside the block it is describing. Getting that sign wrong
     * is not cosmetic: the previous version of the reveal placed every mark at the block's centre, where the
     * block is drawn over it, and was reported as revealing nothing at all.
     *
     * @param onto   which coordinate is wanted
     * @param offset how far outside the surface the pinned axes sit
     */
    public static double coordinate(
            int along, int onto, double point, int firstSide, int secondSide, double offset) {
        if (onto == along) {
            return point;
        }
        int side = onto == otherAxis(along, 0) ? firstSide : secondSide;
        return side == 0 ? -offset : 1.0 + offset;
    }
}
