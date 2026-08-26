package vstorage.client.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import vstorage.cosmetic.FaceMask;
import vstorage.cosmetic.FaceOverlay;

/**
 * One baked part with some of its quads taken out (OVERVIEW §8.1, §8.3).
 *
 * <p>Three things are all subtraction, which is why they are one class: a face can be hidden (§8.3), a facade
 * replaces the base coat <em>while leaving the overlay</em> (§8.1), and a cable draws only the arms it actually
 * reaches on (§4.16). None of them adds a quad, so none needs a model of its own — each is one filter over the
 * quads the block already baked.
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

    /**
     * How far from the block centre a cable's core reaches, in block units.
     *
     * <p>Mirrors {@code CableBlock.CORE_MAX} and the templates' {@code 11}. A quad is part of an arm when every
     * one of its vertices is at least this far out along one axis <em>and</em> at least one of them is further —
     * the second half is what keeps the core's own outward face, which sits exactly on this plane, out of the arm.
     */
    private static final double CORE_EDGE = 3.0 / 16.0;

    private static final double EPSILON = 1.0E-4;

    private final BlockStateModelPart original;
    private final List<BakedQuad>[] byDirection;
    private final List<BakedQuad> unculled;

    @SuppressWarnings("unchecked")
    public FaceOverlayPart(BlockStateModelPart original, Mode mode, int faceMask, int armMask) {
        this.original = original;
        this.byDirection = new List[Direction.values().length];
        for (Direction direction : Direction.values()) {
            this.byDirection[direction.get3DDataValue()] =
                    filter(original.getQuads(direction), mode, faceMask, armMask);
        }
        this.unculled = filter(original.getQuads(null), mode, faceMask, armMask);
    }

    /**
     * Whether a baked quad came from a role overlay rather than from the base coat.
     *
     * <p>By sprite path, because that is the one property that survives baking intact and cannot be shared by
     * accident: every overlay lives under {@code block/overlay/} and nothing else does. The tint index would
     * have worked too — the base coat carries 0 and the overlay carries none — but it is a number somebody could
     * plausibly change for an unrelated reason, and this is a test that must not quietly start matching the
     * wrong quads.
     *
     * <p>Package-visible rather than private because {@link ConnectedBasePart} needs the same answer — §8.6
     * re-tiles the base coat and must never touch a role decoration — and two copies of a test whose whole job is
     * to sort quads into two kinds would be two copies to keep in step.
     */
    static boolean isOverlay(BakedQuad quad) {
        return quad.materialInfo()
                .sprite()
                .contents()
                .name()
                .getPath()
                .startsWith("block/" + FaceMask.OVERLAY_TEXTURE_FOLDER + "/");
    }

    /**
     * Which of a cable's arms a base-coat quad belongs to, or {@code null} for the core (§4.16).
     *
     * <p>By position rather than by any marker in the model, because there is nowhere in a model file to put one.
     * The arms are the only geometry in the mod that reaches past {@link #CORE_EDGE} from the centre, so the test
     * is exact for a cable and can never match anything on a full-cube block: a full cube's faces all have a
     * vertex at the far side of the block, so the minimum is always negative.
     *
     * <p>Positions are measured from the block centre, which is what makes one threshold serve all six
     * directions — and what makes this correct for the three automation cables, whose whole model is rotated by
     * the blockstate. A rotation about the centre maps arms onto arms.
     */
    private static @Nullable Direction armOf(BakedQuad quad) {
        for (Direction direction : Direction.values()) {
            double min = Double.MAX_VALUE;
            double max = -Double.MAX_VALUE;
            for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
                Vector3fc position = quad.position(vertex);
                double along = (position.x() - 0.5) * direction.getStepX()
                        + (position.y() - 0.5) * direction.getStepY()
                        + (position.z() - 0.5) * direction.getStepZ();
                min = Math.min(min, along);
                max = Math.max(max, along);
            }
            if (min >= CORE_EDGE - EPSILON && max > CORE_EDGE + EPSILON) {
                return direction;
            }
        }
        return null;
    }

    private static List<BakedQuad> filter(List<BakedQuad> quads, Mode mode, int faceMask, int armMask) {
        List<BakedQuad> kept = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            if (isOverlay(quad)) {
                // An overlay quad with no direction cannot be attributed to a face, so it is not something the
                // mask can speak about; our templates never produce one, and dropping it silently would be a
                // decoration that vanished for a reason nobody could find.
                Direction direction = quad.direction();
                if (direction != null && !FaceMask.shows(faceMask, FaceOverlay.index(direction))) {
                    continue;
                }
                kept.add(quad);
                continue;
            }
            if (mode == Mode.OVERLAY_ONLY) {
                continue;
            }
            Direction arm = armMask == FaceMask.ALL ? null : armOf(quad);
            if (arm != null && !FaceMask.shows(armMask, FaceOverlay.index(arm))) {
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
