package vstorage.client;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.network.payload.FacadeSyncPayload;

/**
 * What the client knows about facades (OVERVIEW §8).
 *
 * <p>Read from the chunk meshing threads and written from the network thread, so it is synchronised — the
 * model asks "is there a facade here" while a worker builds a chunk mesh, and a packet may land at the same
 * moment. The map is small (one entry per facaded block in view) and the reads are one lookup per model part,
 * so a synchronised map is the right trade against the correctness of a lock-free one.
 *
 * <p>Applying a change also marks the block dirty, which is what makes a facade appear the instant you place
 * it rather than the next time something else forced a re-mesh nearby.
 */
public final class FacadeStore {
    private static final Long2ObjectMap<BlockState> FACADES =
            Long2ObjectMaps.synchronize(new Long2ObjectOpenHashMap<>());

    private FacadeStore() {}

    public static @Nullable BlockState get(long pos) {
        return FACADES.get(pos);
    }

    public static boolean isEmpty() {
        return FACADES.isEmpty();
    }

    /** Applies a sync packet, and re-meshes the blocks it touched. */
    public static void apply(FacadeSyncPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        for (FacadeSyncPayload.Entry entry : payload.entries()) {
            if (entry.state() == null) {
                FACADES.remove(entry.pos());
            } else {
                FACADES.put(entry.pos(), entry.state());
            }

            if (minecraft.level != null) {
                BlockPos pos = BlockPos.of(entry.pos());
                // The section, not the block, and the difference is round 4's row 7: "block fed update after a
                // block update not instant, same with taking out a block".
                //
                // This used to call setBlocksDirty(pos, state, state) — the same state twice, because the
                // block's own state genuinely has not changed; only our out-of-band facade map has. That call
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

    /** Dropped on disconnect: facades belong to a world, and the next one is a different world. */
    public static void clear() {
        FACADES.clear();
    }
}
