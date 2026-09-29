package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import vstorage.cosmetic.CableLook;
import vstorage.cosmetic.FaceMask;
import vstorage.cosmetic.FaceOverlay;
import vstorage.network.CableCutView;
import vstorage.network.PaintView;
import vstorage.network.NetworkGraphData;
import vstorage.registry.VSTags;

/**
 * The slim form of a wiring block (OVERVIEW §4.16).
 *
 * <p>A marker interface with the shared geometry on it, because the six cable forms have nothing else in common:
 * each one <em>extends its own full-block class</em> — a Link Cable is a {@code StorageLinkBlock}, an Import Cable
 * is an {@code AutomationNodeBlock} — so that "same wiring, no new logic" is true by construction rather than by
 * two implementations agreeing. Everything a cable does differently from its block form is in this file.
 *
 * <p><b>A cable's arms are not on its blockstate.</b> They are worked out per position at mesh time and at
 * collision time, from the neighbours and from the cut mask. Six connection booleans would have been the
 * idiomatic answer and it costs too much here: our blocks already carry a dye, and the three automation cables a
 * six-way facing as well, so six booleans would take the mod from about 350 extra blockstates to about 23,000 —
 * close to doubling the whole game's blockstate count for something no rule ever reads. §10 is why that is a
 * price worth avoiding.
 *
 * <p>The cut mask is <em>not</em> derived: it is a player's decision, so it lives in the saved graph beside the
 * dyes, for the same reason the dyes are there — connectivity may not depend on a chunk being loaded.
 */
public interface CableBlock {
    /** How far in from each face the core box starts, in sixteenths. */
    int CORE_MIN = 5;

    int CORE_MAX = 11;

    /** Every arm shape by {@link FaceMask}, built once. 64 unions rather than one per collision check (§10). */
    VoxelShape[] SHAPES = shapes();

    /**
     * Which of a cable's six sides it reaches on.
     *
     * <p>Two things make a side connect: a neighbour worth connecting to, and neither side having been cut. Both
     * cuts are checked, not only this block's, because §4.16's gesture is stored on the cable that was clicked
     * and a cut is a fact about the <em>join</em> — a one-sided read would draw an arm into a neighbour that is
     * not drawing one back.
     */
    static int arms(BlockGetter level, BlockPos pos, BlockState state) {
        int cutsHere = cutsAt(level, pos);
        int mask = FaceMask.NONE;
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        for (Direction direction : Direction.values()) {
            int face = FaceOverlay.index(direction);
            if (FaceMask.shows(cutsHere, face)) {
                continue;
            }
            neighbor.setWithOffset(pos, direction);
            if (!joinable(level.getBlockState(neighbor))) {
                continue;
            }
            if (FaceMask.shows(cutsAt(level, neighbor), FaceOverlay.index(direction.getOpposite()))) {
                continue;
            }
            mask = FaceMask.with(mask, face);
        }
        return mask;
    }

    /**
     * What the cable at {@code pos} draws on each side: its arms, and which of them end in a collar (§4.16).
     *
     * <p>Drawing only, which is why it is a separate question from {@link #arms} rather than folded into it: the
     * collision shape asks for the arms alone, per collision check, and has no use for the second loop.
     *
     * <p>An arm into another cable is plain, so a run reads as one continuous line with no frame at the block
     * boundary. An arm into anything else gets the collar, which is the raised rim where that block's border would
     * be. <b>A facaded cable counts as anything else</b>, because it is drawn as the donor's full block (§4.16: "a
     * cable you hid is hidden") — a plain arm running into what looks like an oak plank would read as a pipe
     * pushed through the wood rather than as one fastened to it.
     */
    static int look(BlockGetter level, BlockPos pos, BlockState state) {
        int arms = arms(level, pos, state);
        int collars = FaceMask.NONE;
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        for (Direction direction : Direction.values()) {
            int face = FaceOverlay.index(direction);
            if (!FaceMask.shows(arms, face)) {
                continue;
            }
            neighbor.setWithOffset(pos, direction);
            if (!(level.getBlockState(neighbor).getBlock() instanceof CableBlock) || facaded(level, neighbor)) {
                collars = FaceMask.with(collars, face);
            }
        }
        return CableLook.of(arms, collars);
    }

    /**
     * Whether an arm should reach a neighbour.
     *
     * <p>Anything of ours, and anything in {@link VSTags.Blocks#CLUSTER_MEMBERS} — so a Link Cable visibly
     * touches the chest wall it adopted rather than pointing at nothing.
     *
     * <p><b>The arm is a hint, not the wiring.</b> Cluster membership in code is "anything exposing an item
     * handler, unless blacklisted" (§4.2), and a capability lookup is not available on the mesh thread, which
     * only ever gets a {@code BlockGetter}. So a modded container that advertises a handler without joining the
     * tag is networked and draws no arm. Getting that backwards — drawing the arm and not networking it — would
     * be the harmful direction; this way the cable understates what it reaches, and the Tuner's overlay (§8.4)
     * is what answers the question properly.
     */
    static boolean joinable(BlockState neighbor) {
        return neighbor.getBlock() instanceof NetworkNodeBlock
                || neighbor.getBlock() instanceof BackpackDockBlock
                || neighbor.getBlock() instanceof ArmoryRackBlock
                || neighbor.is(VSTags.Blocks.CLUSTER_MEMBERS);
    }

    /**
     * The faces of the cable at {@code pos} that a Tuner has cut (§4.16).
     *
     * <p>Two sources for one question, because the shape is asked for on both sides: the server's copy is the
     * saved one in {@link NetworkGraphData}, the client's is the synced mirror.
     */
    static int cutsAt(BlockGetter level, BlockPos pos) {
        if (level instanceof ServerLevel server) {
            NetworkGraphData data = server.getDataStorage().get(NetworkGraphData.TYPE);
            return data == null ? FaceMask.NONE : data.cutMaskAt(pos.asLong());
        }
        // Otherwise the client's mirror, which is why that map lives in the common package with no client
        // imports: this is reached with a bare chunk snapshot as well as with a ClientLevel, and on a server it
        // is simply always empty.
        return CableCutView.mask(pos.asLong());
    }

    /**
     * The cable's shape, or a full cube while it is wearing a facade (§4.16).
     *
     * <p>The full cube is not a detail. §4.16 says a facaded cable "draws the donor block whole — a cable you hid
     * is hidden", and a cable that looks like a solid oak block while a player walks through the gaps between its
     * arms is not hidden, it is a trap. So the shape follows the disguise, exactly as the model does.
     */
    static VoxelShape shape(BlockGetter level, BlockPos pos, BlockState state) {
        return facaded(level, pos) ? Shapes.block() : SHAPES[arms(level, pos, state)];
    }

    /** Whether the block at {@code pos} is wearing a facade. Resolved on both sides, like {@link #cutsAt}. */
    static boolean facaded(BlockGetter level, BlockPos pos) {
        if (level instanceof ServerLevel server) {
            NetworkGraphData data = server.getDataStorage().get(NetworkGraphData.TYPE);
            return data != null && data.facadeAt(pos.asLong()) != null;
        }
        return PaintView.facade(pos.asLong()) != null;
    }

    private static VoxelShape[] shapes() {
        VoxelShape core = Block.box(CORE_MIN, CORE_MIN, CORE_MIN, CORE_MAX, CORE_MAX, CORE_MAX);
        VoxelShape[] arms = new VoxelShape[FaceMask.FACE_COUNT];
        for (Direction direction : Direction.values()) {
            arms[FaceOverlay.index(direction)] = armShape(direction);
        }

        VoxelShape[] byMask = new VoxelShape[FaceMask.ALL + 1];
        for (int mask = 0; mask <= FaceMask.ALL; mask++) {
            VoxelShape shape = core;
            for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
                if (FaceMask.shows(mask, face)) {
                    shape = Shapes.or(shape, arms[face]);
                }
            }
            byMask[mask] = shape;
        }
        return byMask;
    }

    private static VoxelShape armShape(Direction direction) {
        double lo = CORE_MIN;
        double hi = CORE_MAX;
        return switch (direction) {
            case DOWN -> Block.box(lo, 0, lo, hi, CORE_MIN, hi);
            case UP -> Block.box(lo, CORE_MAX, lo, hi, 16, hi);
            case NORTH -> Block.box(lo, lo, 0, hi, hi, CORE_MIN);
            case SOUTH -> Block.box(lo, lo, CORE_MAX, hi, hi, 16);
            case WEST -> Block.box(0, lo, lo, CORE_MIN, hi, hi);
            case EAST -> Block.box(CORE_MAX, lo, lo, 16, hi, hi);
        };
    }
}
