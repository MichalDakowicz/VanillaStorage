package vstorage.client.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import vstorage.cosmetic.CableLook;
import vstorage.cosmetic.FaceMask;
import vstorage.cosmetic.FaceOverlay;

/**
 * One baked part with some of its quads taken out (OVERVIEW §8.1, §8.3).
 *
 * <p>Three things are all subtraction, which is why they are one class: a face can be hidden (§8.3), a facade
 * replaces the base coat <em>while leaving the overlay</em> (§8.1), and a cable draws only the arms it actually
 * reaches on, with a collar where each belongs (§4.16, {@link CableLook}). None of them adds a quad, so none needs
 * a model of its own — each is one filter over the quads the block already baked. A cable's model therefore carries
 * every variant of every side at once — the core's six faces, six arms, six collars and, on a cable with a role,
 * the role bands beside the collars — and a placed cable draws the core face or the arm on each side, plus the
 * collar and band on the arms that end at a block.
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

    /**
     * The two cable parts told apart by sprite rather than by position (§4.16).
     *
     * <p>A collar does reach further out than an arm, and a role band sits 0.03 of a texel proud of one, but
     * "further out across the arm's axis" would be a second and third geometric threshold to keep in step with
     * the templates, where the sprite is already a label nothing shares by accident — the same argument
     * {@link #isOverlay} makes for its folder. Both are drawn only on an arm that ends at a block.
     */
    private static final String COLLAR_SPRITE = "block/cable/collar";

    /** One band sprite per role, {@code block/cable/band/<role>}, so this is a folder test like the overlays'. */
    private static final String BAND_FOLDER = "block/cable/band/";

    private final BlockStateModelPart original;
    private final List<BakedQuad>[] byDirection;
    private final List<BakedQuad> unculled;

    @SuppressWarnings("unchecked")
    /**
     * @param look the cable's {@link CableLook}, or {@link CableLook#NOT_CABLE} for every other block, which is
     *             also what skips the cable classification entirely — a full cube has no arm quads to find
     */
    public FaceOverlayPart(BlockStateModelPart original, Mode mode, int faceMask, int look) {
        this.original = original;
        this.byDirection = new List[Direction.values().length];
        for (Direction direction : Direction.values()) {
            this.byDirection[direction.get3DDataValue()] =
                    filter(original.getQuads(direction), mode, faceMask, look);
        }
        this.unculled = filter(original.getQuads(null), mode, faceMask, look);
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
        return spritePath(quad).startsWith("block/" + FaceMask.OVERLAY_TEXTURE_FOLDER + "/");
    }

    private static String spritePath(BakedQuad quad) {
        return quad.materialInfo().sprite().contents().name().getPath();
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

    /**
     * Which side a collar or band quad belongs to: the direction its centre lies furthest out along.
     *
     * <p><b>Not {@link #armOf}, which gets both wrong.</b> A collar is seven pixels across where an arm is six, and
     * a band is inflated a hair past the arm, so their side faces sit <em>outside</em> the core's plane — and
     * {@code armOf}'s "every vertex at least this far out" is then true of the east collar's north face along
     * north as well as along east, and north is asked first. The centre is unambiguous for every face of either:
     * their sides are centred well out along their own axis and only just past the core across it, and a
     * collar's back and front are on the axis.
     */
    private static Direction partOf(BakedQuad quad) {
        double x = 0;
        double y = 0;
        double z = 0;
        for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
            Vector3fc position = quad.position(vertex);
            x += position.x() - 0.5;
            y += position.y() - 0.5;
            z += position.z() - 0.5;
        }
        Direction best = Direction.NORTH;
        double furthest = -Double.MAX_VALUE;
        for (Direction direction : Direction.values()) {
            double along = x * direction.getStepX() + y * direction.getStepY() + z * direction.getStepZ();
            if (along > furthest) {
                furthest = along;
                best = direction;
            }
        }
        return best;
    }

    private static List<BakedQuad> filter(List<BakedQuad> quads, Mode mode, int faceMask, int look) {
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
            if (look != CableLook.NOT_CABLE && !keepsCablePart(quad, look)) {
                continue;
            }
            kept.add(quad);
        }
        return List.copyOf(kept);
    }

    /**
     * Whether a base-coat quad of a cable is drawn for this look (§4.16).
     *
     * <p>Every side has its core face, its arm, its collar and perhaps a role band baked into the model. A collar
     * and a band are named by their sprite; an arm is found by position ({@link #armOf}); whatever is left is one
     * of the core's six faces, and its own normal says which side it is on. All four answers are in world space for
     * the same reason the face mask is — a variant rotation is applied at bake time, so an Import Cable pointing
     * up has its "north" arm in the up bucket and this reads it there.
     */
    private static boolean keepsCablePart(BakedQuad quad, int look) {
        String sprite = spritePath(quad);
        if (sprite.equals(COLLAR_SPRITE) || sprite.startsWith(BAND_FOLDER)) {
            return FaceMask.shows(CableLook.collars(look), FaceOverlay.index(partOf(quad)));
        }
        Direction arm = armOf(quad);
        if (arm != null) {
            return FaceMask.shows(CableLook.arms(look), FaceOverlay.index(arm));
        }
        // A core face. One with no direction cannot be placed on a side, so it is kept rather than lost for a
        // reason nobody could find — the templates never produce one.
        Direction side = quad.direction();
        return side == null || CableLook.coreFace(look, FaceOverlay.index(side));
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
