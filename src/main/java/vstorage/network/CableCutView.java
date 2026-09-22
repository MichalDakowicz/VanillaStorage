package vstorage.network;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteMaps;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import vstorage.cosmetic.FaceMask;

/**
 * The client's copy of which cable faces are cut (OVERVIEW §4.16).
 *
 * <p>Deliberately in the common package with <b>no client imports at all</b>, and that is the whole reason it is
 * separate from {@code client.ClientCableCuts}. A cable's shape is asked for by {@code CableBlock.getShape}, which
 * runs on both sides and is handed a bare {@code BlockGetter} — a chunk snapshot with no level behind it — often
 * enough that the fallback path has to be safe on a dedicated server. A class that touched {@code Minecraft} would
 * be a {@code NoClassDefFoundError} waiting for the first collision check that came in through one of those.
 *
 * <p>On a server this map is simply always empty, which is the right answer there: the server reads the saved
 * copy in {@link NetworkGraphData} instead.
 *
 * <p>Synchronised, because the chunk meshing threads read it while the network thread writes it.
 */
public final class CableCutView {
    private static final Long2ByteMap CUTS = Long2ByteMaps.synchronize(new Long2ByteOpenHashMap());

    private CableCutView() {}

    /** The cut faces at a position, or {@link FaceMask#NONE}. */
    public static int mask(long pos) {
        return FaceMask.clamp(CUTS.get(pos));
    }

    /** Records one position's cuts. An empty mask removes the entry rather than storing a zero. */
    public static void put(long pos, int mask) {
        int clamped = FaceMask.clamp(mask);
        if (clamped == FaceMask.NONE) {
            CUTS.remove(pos);
        } else {
            CUTS.put(pos, (byte) clamped);
        }
    }

    /** Dropped on disconnect: cuts belong to a world, and the next one is a different world. */
    public static void clear() {
        CUTS.clear();
    }
}
