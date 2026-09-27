package vstorage.cosmetic;

import java.util.Arrays;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import vstorage.block.CableBlock;
import vstorage.block.NetworkNodeBlock;
import vstorage.network.PaintView;
import vstorage.registry.VSBlocks;

/**
 * Which of a block's eighteen neighbours its base coat joins (OVERVIEW §8.6).
 *
 * <p>§8.6 draws the shared base coat as five tiles so a frame continues across a join, and this is the half that
 * reads the world: eighteen positions, one bit each, packed into an int that {@code ConnectedBasePart} turns into
 * pictures and {@code PaintedBlockModel} puts in its geometry key. Eighteen rather than twenty-six because a face
 * quadrant's diagonal neighbour is a cube <em>edge</em> neighbour: the six faces and the twelve edges are read,
 * the eight corners never are.
 *
 * <p><b>For functional blocks, the join test is dye equality.</b> §8.6 asks for a frame that continues only
 * between blocks on one network, and for those neighbours this class looks at that reduces to the dye.
 * Decorative full blocks and double slabs have no dye or network state; they join only the same building material.
 *
 * <ul>
 *   <li>{@code NetworkGraphData.connects} joins two <em>face-adjacent</em> positions unless a cable cut separates
 *       them or {@code colorSegregation} says their colours may not meet. There is no traversal in it — a network
 *       is one connected component of exactly this relation (§3.3) — so for adjacent blocks "same network" has no
 *       input beyond cuts and colour.</li>
 *   <li>Cuts are a cable gesture (§4.16, the Tuner) and cables never join a base coat, so cuts drop out.</li>
 *   <li>With {@code colorSegregation} on, the graph joins colours that <em>may meet</em> — undyed to anything.
 *       This test is stricter: it wants them <em>equal</em>, because a frame line that vanishes across a colour
 *       change reads as a missing texture rather than as a join. Stricter means every join drawn is a join the
 *       graph also made. With the option off the graph joins everything adjacent, so that holds trivially.</li>
 *   <li>The twelve edge neighbours are not face-adjacent, so none of the above reaches them directly. It does not
 *       have to: {@link BaseCoatTile} only consults a diagonal when <em>both</em> of that quadrant's edges are
 *       already joined, and those two form an L of face-adjacent same-dye blocks that reaches the diagonal. So a
 *       diagonal that passes this test is on the same network whenever the answer could depend on it — pinned by
 *       {@code BaseCoatTileTest.diagonalOnlyMattersInsideACorner}.</li>
 * </ul>
 *
 * <p>So: no client copy of the graph, no sync packet, and no re-mesh when a network merges or splits. That last
 * one is why the argument was worth writing down rather than just syncing the network id — §10 — and it is also
 * why the id would have been the wrong thing to send anyway, since {@code WiringGraph} renumbers components on
 * every merge.
 *
 * <p><b>What this deliberately does not do is signal network health.</b> A wall of trims with no hub, or with two,
 * still draws as one wall. Being inert is said with a red outline and a chat line (§3.3, §8.4); a texture that
 * quietly changed shape when a hub broke would be a diagnostic nobody could read.
 *
 * <p>No client imports, so it can be read from anywhere. In the {@code cosmetic} package rather than
 * {@code client/render} for the same reason {@link PaintView} is in {@code network}: the question is about blocks.
 */
public final class BaseCoatJoin {
    /** Nothing joined — a block standing on its own, and the value a facaded or non-joining block reports. */
    public static final int NONE = 0;

    /** The twelve edges of a cube, indexed by the two perpendicular faces that meet along it. */
    private static final int[] EDGE_INDEX = new int[Direction.values().length * Direction.values().length];

    private static final int FACE_BITS = Direction.values().length;

    static {
        Arrays.fill(EDGE_INDEX, -1);
        Direction[] directions = Direction.values();
        int next = 0;
        for (int first = 0; first < directions.length; first++) {
            for (int second = first + 1; second < directions.length; second++) {
                if (directions[first].getAxis() == directions[second].getAxis()) {
                    continue;
                }
                int index = next++;
                EDGE_INDEX[key(directions[first], directions[second])] = index;
                EDGE_INDEX[key(directions[second], directions[first])] = index;
            }
        }
    }

    private BaseCoatJoin() {}

    private static int key(Direction first, Direction second) {
        return first.get3DDataValue() * Direction.values().length + second.get3DDataValue();
    }

    /**
     * Whether this block draws a base coat that can join at all (§8.6).
     *
     * <p>Three conditions, and each excludes a real block in the mod. It has to be one of ours carrying the dye,
     * which leaves out the Armory Rack and the Backpack Dock — they share the templates and so carry a tint index,
     * but they have no {@code color} property and are not on the wiring graph, so neither half of the join rule
     * has anything to say about them. It has to want to join, which is {@link NetworkNodeBlock#baseCoatConnects}
     * and leaves out the monitor. And it must not be a cable, tested through the {@link CableBlock} marker rather
     * than per class, because a cable is the thin form of a full block and inherits that block's answers.
     */
    public static boolean joinable(BlockState state) {
        Block block = state.getBlock();
        return block instanceof NetworkNodeBlock node
                && node.baseCoatConnects()
                && !(block instanceof CableBlock);
    }

    /**
     * The eighteen join bits for the block at {@code pos}.
     *
     * <p><b>The cost of §8.6, and it is paid once per block per re-mesh rather than per tick</b> — eighteen
     * {@code getBlockState} calls against a chunk snapshot the mesher is already holding. §10's rule is about
     * work that repeats every tick; this repeats when a chunk section is rebuilt, which is also the only moment
     * the answer can have changed, because every input is a blockstate and vanilla re-meshes a section when one
     * of those changes. A section on a chunk boundary re-meshes its neighbour too, which is what makes a wall
     * update on both sides of the seam without anything being told to invalidate.
     *
     * <p>The paint lookups are skipped entirely when nothing in the world is painted, which is the common case
     * and worth a branch because {@link PaintView} is a synchronised map and this would otherwise take eighteen
     * locks per block.
     */
    public static int neighbourhood(BlockGetter level, BlockPos pos, BlockState state) {
        if (!joinable(state)) {
            return NONE;
        }
        boolean anyPaint = !PaintView.isEmpty();
        if (anyPaint && PaintView.facade(pos.asLong()) != null) {
            // A facade replaces the base coat (§8.1), so there is no frame of ours to continue out of.
            return NONE;
        }
        TrimColor mine = state.getValue(NetworkNodeBlock.COLOR);
        return scan(pos, neighbour -> joins(level, neighbour, mine, anyPaint));
    }

    /** Decorative full blocks and double slabs join without joining a functional network or partial-height shape. */
    public static int buildingNeighbourhood(BlockGetter level, BlockPos pos) {
        return scan(pos, neighbour -> {
            BlockState other = level.getBlockState(neighbour);
            return other.is(VSBlocks.BASE_COAT_BLOCK.get())
                    || other.is(VSBlocks.BASE_COAT_SLAB.get()) && other.getValue(SlabBlock.TYPE) == SlabType.DOUBLE;
        });
    }

    private static int scan(BlockPos pos, Predicate<BlockPos> joins) {
        Direction[] directions = Direction.values();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int bits = NONE;

        for (Direction direction : directions) {
            cursor.setWithOffset(pos, direction);
            if (joins.test(cursor)) {
                bits |= 1 << direction.get3DDataValue();
            }
        }
        for (int first = 0; first < directions.length; first++) {
            for (int second = first + 1; second < directions.length; second++) {
                int index = EDGE_INDEX[key(directions[first], directions[second])];
                if (index < 0) {
                    continue;
                }
                cursor.setWithOffset(pos, directions[first]);
                cursor.move(directions[second]);
                if (joins.test(cursor)) {
                    bits |= 1 << (FACE_BITS + index);
                }
            }
        }
        return bits;
    }

    private static boolean joins(BlockGetter level, BlockPos pos, TrimColor mine, boolean anyPaint) {
        BlockState other = level.getBlockState(pos);
        if (!joinable(other) || other.getValue(NetworkNodeBlock.COLOR) != mine) {
            return false;
        }
        // A facaded neighbour is drawing somebody else's model, so our frame has to close against it rather than
        // run into a block that no longer has a frame to meet.
        return !anyPaint || PaintView.facade(pos.asLong()) == null;
    }

    /** Whether the face neighbour in {@code direction} joins. */
    public static boolean face(int neighbourhood, Direction direction) {
        return (neighbourhood & 1 << direction.get3DDataValue()) != 0;
    }

    /**
     * Whether the edge neighbour diagonally between two perpendicular faces joins.
     *
     * <p>Returns false for two directions on one axis, which is not a cube edge and never a question a quadrant
     * asks — but answering rather than throwing keeps a caller that derived its axes from a quad's UVs from
     * crashing a chunk build over a model somebody's resource pack rotated in a way we did not anticipate.
     */
    public static boolean edge(int neighbourhood, Direction first, Direction second) {
        int index = EDGE_INDEX[key(first, second)];
        return index >= 0 && (neighbourhood & 1 << (FACE_BITS + index)) != 0;
    }
}
