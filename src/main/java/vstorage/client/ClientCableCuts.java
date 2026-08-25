package vstorage.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import vstorage.network.CableCutView;
import vstorage.network.payload.CableCutPayload;

/**
 * Applies cut-cable packets and re-meshes what they changed (OVERVIEW §4.16).
 *
 * <p>The map itself is {@link CableCutView}, in the common package, because a cable's collision shape reads it
 * from code that runs on both sides — see that class for why the split is not tidiness. This half is the client's:
 * it is the only place that knows a chunk has to be rebuilt.
 *
 * <p>Kept apart from {@link ClientPaint} even though the two are the same shape. <b>A cut is topology and paint
 * is appearance</b>: cutting a face splits a network and can leave half a base without a hub, while hiding a face
 * changes nothing but a picture. One class holding both would be lying to one of them, and the next person to read
 * "cosmetic" would reasonably assume a cut could never break anything.
 */
public final class ClientCableCuts {
    private ClientCableCuts() {}

    public static void apply(CableCutPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        for (CableCutPayload.Entry entry : payload.entries()) {
            CableCutView.put(entry.pos(), entry.mask());

            if (minecraft.level != null) {
                BlockPos pos = BlockPos.of(entry.pos());
                // With neighbours, and here it is not an optimisation: cutting a face removes an arm from *both*
                // cables, because a cut is a fact about the join (see CableBlock#arms). The neighbour may be in
                // the next section along, so dirtying this one alone would leave one half of the cut drawn.
                minecraft.level.setSectionDirtyWithNeighbors(
                        pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
            }
        }
    }
}
