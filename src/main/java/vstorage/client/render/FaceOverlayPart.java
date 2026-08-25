package vstorage.client.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;
import vstorage.cosmetic.FaceMask;
import vstorage.cosmetic.FaceOverlay;

/**
 * One baked part with some of its quads taken out (OVERVIEW §8.1, §8.3).
 *
 * <p>Two things §8 promises are both subtraction, which is why they are one class: a face can be hidden, and a
 * facade replaces the base coat <em>while leaving the overlay</em>. Neither adds a quad, so neither needs a model
 * of its own — both are one filter over the quads the block already baked.
 *
 * <p>The alternative was six booleans on the blockstate, which multiplies every block in the mod by 64 and, with
 * a facing and a dye already on there, puts the node blocks past six thousand states each. The one thing that
 * makes filtering work is that <b>a quad's direction bucket is in world space</b>: a variant rotation is applied
 * at bake time, cullfaces included, so a terminal facing east has its overlay in the east bucket and the mask the
 * player edits by clicking a face is the mask this reads.
 *
 * <p><b>The filtered lists are computed once per (part, mode, mask) and cached by the caller.</b> This class
 * allocates in its constructor and never again; {@link #getQuads} is an array read. That is not premature — the
 * mesher calls it seven times per part per block, and §10 is the reason a wall of a thousand facaded trims may
 * not rebuild seven thousand lists per re-mesh.
 */
public final class FaceOverlayPart implements BlockStateModelPart {
    /** What to keep. */
    public enum Mode {
        /** The block itself: base coat, plus the overlay quads the mask still shows. */
        WITH_BASE,
        /** A facaded block: the donor's model draws the frame, so only the surviving overlay is ours (§8.1). */
        OVERLAY_ONLY
    }

    private final BlockStateModelPart original;
    private final List<BakedQuad>[] byDirection;
    private final List<BakedQuad> unculled;

    @SuppressWarnings("unchecked")
    public FaceOverlayPart(BlockStateModelPart original, Mode mode, int mask) {
        this.original = original;
        this.byDirection = new List[Direction.values().length];
        for (Direction direction : Direction.values()) {
            this.byDirection[direction.get3DDataValue()] =
                    filter(original.getQuads(direction), mode, mask);
        }
        this.unculled = filter(original.getQuads(null), mode, mask);
    }

    /**
     * Whether a baked quad came from a role overlay rather than from the base coat.
     *
     * <p>By sprite path, because that is the one property that survives baking intact and cannot be shared by
     * accident: every overlay lives under {@code block/overlay/} and nothing else does. The tint index would
     * have worked too — the base coat carries 0 and the overlay carries none — but it is a number somebody could
     * plausibly change for an unrelated reason, and this is a test that must not quietly start matching the
     * wrong quads.
     */
    private static boolean isOverlay(BakedQuad quad) {
        return quad.materialInfo()
                .sprite()
                .contents()
                .name()
                .getPath()
                .startsWith("block/" + FaceMask.OVERLAY_TEXTURE_FOLDER + "/");
    }

    private static List<BakedQuad> filter(List<BakedQuad> quads, Mode mode, int mask) {
        List<BakedQuad> kept = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            boolean overlay = isOverlay(quad);
            if (overlay) {
                // An overlay quad with no direction cannot be attributed to a face, so it is not something the
                // mask can speak about; our templates never produce one, and dropping it silently would be a
                // decoration that vanished for a reason nobody could find.
                Direction direction = quad.direction();
                if (direction != null && !FaceMask.shows(mask, FaceOverlay.index(direction))) {
                    continue;
                }
            } else if (mode == Mode.OVERLAY_ONLY) {
                continue;
            }
            kept.add(quad);
        }
        return List.copyOf(kept);
    }

    /** True when nothing survived, so the caller can leave the part out entirely rather than draw a no-op. */
    public boolean isEmpty() {
        if (!this.unculled.isEmpty()) {
            return false;
        }
        for (List<BakedQuad> quads : this.byDirection) {
            if (!quads.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable Direction direction) {
        return direction == null ? this.unculled : this.byDirection[direction.get3DDataValue()];
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean useAmbientOcclusion() {
        return this.original.useAmbientOcclusion();
    }

    @Override
    public net.minecraft.util.TriState ambientOcclusion() {
        return this.original.ambientOcclusion();
    }

    @Override
    public Material.Baked particleMaterial() {
        return this.original.particleMaterial();
    }

    @Override
    public @BakedQuad.MaterialFlags int materialFlags() {
        return this.original.materialFlags();
    }
}
