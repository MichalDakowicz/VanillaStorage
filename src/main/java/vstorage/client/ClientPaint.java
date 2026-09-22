package vstorage.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import vstorage.network.PaintView;
import vstorage.network.payload.CosmeticSyncPayload;

/**
 * Applies paint packets and re-meshes what they changed (OVERVIEW §8).
 *
 * <p>The map itself is {@link PaintView}, in the common package, because a cable's collision shape reads it from
 * code that runs on both sides — see that class for why the split is not tidiness. This half is the client's: it is
 * the only place that knows a chunk has to be rebuilt.
 */
public final class ClientPaint {
    private ClientPaint() {}

    /** Applies a sync packet, and re-meshes the blocks it touched. */
    public static void apply(CosmeticSyncPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        for (CosmeticSyncPayload.Entry entry : payload.entries()) {
            PaintView.put(entry.pos(), entry.state());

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
}
