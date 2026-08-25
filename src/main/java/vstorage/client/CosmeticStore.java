package vstorage.client;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.cosmetic.CosmeticState;
import vstorage.network.payload.CosmeticSyncPayload;

/**
 * What the client knows about paint (OVERVIEW §8) — facades and hidden faces.
 *
 * <p>Read from the chunk meshing threads and written from the network thread, so it is synchronised — the
 * model asks "what is painted here" while a worker builds a chunk mesh, and a packet may land at the same
 * moment. The map is small (one entry per painted block in view) and the reads are one lookup per model part,
 * so a synchronised map is the right trade against the correctness of a lock-free one.
 *
 * <p>Applying a change also marks the block dirty, which is what makes paint appear the instant you apply it
 * rather than the next time something else forced a re-mesh nearby.
 */
public final class CosmeticStore {
    private static final Long2ObjectMap<CosmeticState> PAINT =
            Long2ObjectMaps.synchronize(new Long2ObjectOpenHashMap<>());

    private CosmeticStore() {}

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
        return painted == null
                ? vstorage.cosmetic.FaceOverlay.defaultMask(state)
                : painted.effectiveMask(state);
    }

    public static boolean isEmpty() {
        return PAINT.isEmpty();
    }

    /** Applies a sync packet, and re-meshes the blocks it touched. */
    public static void apply(CosmeticSyncPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        for (CosmeticSyncPayload.Entry entry : payload.entries()) {
            if (entry.state().isBlank()) {
                PAINT.remove(entry.pos());
            } else {
                PAINT.put(entry.pos(), entry.state());
            }

            if (minecraft.level != null) {
                BlockPos pos = BlockPos.of(entry.pos());
                // The section, not the block, and the difference is round 4's row 7: "block fed update after a
                // block update not instant, same with taking out a block".
                //
                // This used to call setBlocksDirty(pos, state, state) — the same state twice, because the
                // block's own state genuinely has not changed; only our out-of-band paint map has. That call
                // ends in ModelManager.requiresRender, whose first line is `if (oldState == newState) return
                // false`, so it re-meshed nothing at all. The facade then appeared whenever something else
                // happened to dirty the section, which from the player's side is "it needs a block update".
                //
                // With neighbours, because a facade changes what the blocks around it cull against: without it
                // the newly-solid face is drawn and the neighbour's touching face stays hidden.
                minecraft.level.setSectionDirtyWithNeighbors(
                        pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
            }
        }
    }

    /** Dropped on disconnect: paint belongs to a world, and the next one is a different world. */
    public static void clear() {
        PAINT.clear();
    }
}
