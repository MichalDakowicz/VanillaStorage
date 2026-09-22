package vstorage.network;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.cosmetic.CosmeticState;
import vstorage.cosmetic.FaceOverlay;

/**
 * The client's copy of what is painted where (OVERVIEW §8).
 *
 * <p>In the common package with <b>no client imports at all</b>, for the same reason {@link CableCutView} is: a
 * cable's collision shape has to know whether it is wearing a facade, because §4.16 says a facaded cable draws the
 * donor block whole and a cable you can walk through is not hidden. That question is asked from
 * {@code CableBlock.getShape}, which runs on both sides and is often handed a bare {@code BlockGetter} — a chunk
 * snapshot with no level behind it. A class that touched {@code Minecraft} would be a
 * {@code NoClassDefFoundError} waiting for the first collision check that arrived through one of those.
 *
 * <p>On a server this map is simply always empty, which is the right answer there: the server reads the saved copy
 * in {@link NetworkGraphData} instead.
 *
 * <p>Read from the chunk meshing threads and written from the network thread, so it is synchronised — the model
 * asks "what is painted here" while a worker builds a chunk mesh, and a packet may land at the same moment. The
 * map is small (one entry per painted block in view) and the reads are one lookup per model part, so a
 * synchronised map is the right trade against the correctness of a lock-free one.
 */
public final class PaintView {
    private static final Long2ObjectMap<CosmeticState> PAINT =
            Long2ObjectMaps.synchronize(new Long2ObjectOpenHashMap<>());

    private PaintView() {}

    /** Everything painted at a position, or {@code null} if it is wearing what its block was designed as. */
    public static @Nullable CosmeticState get(long pos) {
        return PAINT.get(pos);
    }

    public static @Nullable BlockState facade(long pos) {
        CosmeticState state = PAINT.get(pos);
        return state == null ? null : state.donor();
    }

    /** The faces drawing their overlay at {@code pos}, falling back to what {@code state} was designed as. */
    public static int faceMask(long pos, BlockState state) {
        CosmeticState painted = PAINT.get(pos);
        return painted == null ? FaceOverlay.defaultMask(state) : painted.effectiveMask(state);
    }

    public static boolean isEmpty() {
        return PAINT.isEmpty();
    }

    /** Records one position's paint. A blank record removes the entry rather than storing an empty one. */
    public static void put(long pos, CosmeticState state) {
        if (state.isBlank()) {
            PAINT.remove(pos);
        } else {
            PAINT.put(pos, state);
        }
    }

    /** Dropped on disconnect: paint belongs to a world, and the next one is a different world. */
    public static void clear() {
        PAINT.clear();
    }
}
