package vstorage.cosmetic;

import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Everything painted onto one position (OVERVIEW §8).
 *
 * <p>One record rather than two maps, because the chunk mesher asks both questions about the same block in the
 * same breath: what is it disguised as, and which of its faces still show their overlay. Two maps would be two
 * lookups per block per re-mesh for no gain, and §10 is the reason to care about a cost that small.
 *
 * <p><b>Absent is not the same as blank.</b> A position with no record is drawn as its block was designed —
 * see {@link FaceOverlay#defaultMask}. Only a deliberate edit puts a record here, which is what keeps a base of
 * two hundred untouched terminals costing nothing to save or to send.
 *
 * @param donor the block whose appearance replaces the base coat, or {@code null} for none (§8.3)
 * @param faceMask which faces draw their overlay, or {@link #NO_FACE_OVERRIDE} to use the block's default
 */
public record CosmeticState(@Nullable BlockState donor, int faceMask) {
    /** "Nobody has touched this block's faces", which is not the same as "no faces are decorated". */
    public static final int NO_FACE_OVERRIDE = -1;

    public static final CosmeticState EMPTY = new CosmeticState(null, NO_FACE_OVERRIDE);

    public CosmeticState {
        faceMask = faceMask == NO_FACE_OVERRIDE ? NO_FACE_OVERRIDE : FaceMask.clamp(faceMask);
    }

    /** True when this record says nothing and should be dropped rather than stored (§10). */
    public boolean isBlank() {
        return this.donor == null && this.faceMask == NO_FACE_OVERRIDE;
    }

    public CosmeticState withDonor(@Nullable BlockState newDonor) {
        return new CosmeticState(newDonor, this.faceMask);
    }

    public CosmeticState withFaceMask(int newMask) {
        return new CosmeticState(this.donor, newMask);
    }

    /** The mask actually drawn at this position, given the state of the block standing there. */
    public int effectiveMask(BlockState state) {
        return this.faceMask == NO_FACE_OVERRIDE ? FaceOverlay.defaultMask(state) : this.faceMask;
    }
}
