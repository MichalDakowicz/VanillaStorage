package vstorage.block;

/**
 * The Backpack Dock's boxes, in sixteenths, facing north (OVERVIEW §4.9).
 *
 * <p><b>These are the model's solid elements, one for one</b> — {@code models/block/vs_dock.json}, written by
 * {@code tools/generate_dock.py} from the user's Blockbench file, which prints this list. {@code DockGeometryTest}
 * reads the model back and fails if the two disagree. That test is the point of the class: the dock's shape used to
 * be written by hand for the first bracket model (a full sixteen-pixel plate three pixels deep, two arms and a shelf)
 * and was never rewritten when the model was, so the outline stood on the wrong side, was the wrong size, and the
 * real back wall could be walked through.
 *
 * <p>The model also carries flat skins in front of the leather, which hold the lining's copper border; they have no
 * volume, the test skips them, and they are not here.
 *
 * <p>Model space is {@code FACING=NORTH}: the opening, with its low ledge, is at −Z towards the player who placed it,
 * and the tall back wall is at +Z against the wall behind. The blockstate turns it for the other facings.
 *
 * <p>No Minecraft imports, so the test runs without a game; {@link BackpackDockBlock} turns these into shapes.
 */
public final class DockGeometry {
    /** {@code {x0, y0, z0, x1, y1, z1}}, in the model file's element order. */
    static final double[][] BOXES = {
        // The floor: a plate with a square hole, and the iron connector standing in it.
        {0.5, 0, 10, 15.5, 1, 15.5},
        {0.5, 0, 0.5, 15.5, 1, 6},
        {0.5, 0, 6, 6, 1, 10},
        {10, 0, 6, 15.5, 1, 10},
        {6, 0, 6, 10, 1.15, 10},
        // The east wall: its raised back part, its length, and — below — the west wall's two.
        {13.5, 9, 10, 15.5, 11, 15.5},
        {13.5, 1, 2.5, 15.5, 9, 15.5},
        {0.5, 1, 2.5, 2.5, 9, 15.5},
        {0.5, 9, 10, 2.5, 11, 15.5},
        // The two front posts and the ledge between them.
        {0.5, 1, 0.5, 2.5, 7, 2.5},
        {13.5, 1, 0.5, 15.5, 7, 2.5},
        {2.5, 1, 0.5, 13.5, 2, 2.5},
        // The back wall.
        {2.5, 1, 13.5, 13.5, 13, 15.5},
    };

    private DockGeometry() {}
}
