package vstorage.cosmetic;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * Which faces every block a copy-from touched was showing before it (OVERVIEW §8.3).
 *
 * <p><b>This exists because "every block of this kind on the network" can repaint a hundred blocks.</b> That was
 * the open question on §8.3's face screen — confirm first, or make it undoable — and undoable is the better of
 * the two: a confirmation dialogue asks a player to predict what a hundred blocks will look like, and an undo
 * lets them look.
 *
 * <p><b>Faces, and nothing else, because faces are the only free edit.</b> A facade costs the donor block and a
 * dye costs the dye, so a copy that carried either would be a button that quietly spends a hundred items out of
 * your pack — or refuses because it cannot — and an undo of it would have to charge the same items back to avoid
 * duplicating them. A dye is also not purely cosmetic: under {@code colorSegregation} it is wiring (§3.2), and a
 * cosmetics screen that can split a network in half is a cosmetics screen with a trap in it. So copy-from copies
 * the face mask, which costs nothing and cannot rewire anything, and the facade and the dye stay one-block
 * gestures where the price is visible one block at a time.
 *
 * <p>One step deep, and deliberately. A stack of paint history is a thing to browse, and browsing it needs a
 * screen of its own; what somebody wants after a copy that went wrong is the state they were in one gesture ago.
 * A second copy replaces the record rather than pushing onto it.
 *
 * <p><b>Not saved.</b> It rides a transient data attachment, so it survives the screen closing and a walk across
 * the base but not a server restart. Persisting it would mean writing a second copy of every painted block into
 * the save file for a gesture whose whole point is that it is used within seconds.
 *
 * @param masks the face mask each position was showing before, packed position to six-bit mask
 */
public record PaintUndo(Long2IntMap masks) {

    public PaintUndo {
        // Wrapped rather than trusted, because EMPTY is a single instance shared by every player on the server:
        // one caller mutating the map it holds would be one player's undo appearing in everybody's.
        masks = it.unimi.dsi.fastutil.longs.Long2IntMaps.unmodifiable(masks);
    }

    public static final PaintUndo EMPTY = new PaintUndo(new Long2IntOpenHashMap());

    /**
     * How many positions one copy will record.
     *
     * <p>A ceiling rather than a promise. A copy bigger than this still happens — refusing to paint because the
     * undo would be large is the wrong trade — but it records nothing and says so, because an undo that silently
     * restores half of a paint is worse than one that says it cannot.
     */
    public static final int MAX_ENTRIES = 4096;

    public boolean isEmpty() {
        return this.masks.isEmpty();
    }

    public int size() {
        return this.masks.size();
    }

    /** A builder: a copy records as it goes and does not know its size in advance. */
    public static final class Recorder {
        private final Long2IntMap masks = new Long2IntOpenHashMap();
        private boolean overflowed;

        public void record(long pos, int maskBefore) {
            if (this.masks.size() >= MAX_ENTRIES) {
                this.overflowed = true;
                return;
            }
            this.masks.putIfAbsent(pos, maskBefore);
        }

        /** True when the copy was bigger than {@link #MAX_ENTRIES}, so the record would be incomplete. */
        public boolean overflowed() {
            return this.overflowed;
        }

        /** The finished record, or {@link #EMPTY} when it would be incomplete and therefore a lie. */
        public PaintUndo build() {
            return this.overflowed || this.masks.isEmpty() ? EMPTY : new PaintUndo(this.masks);
        }
    }
}
