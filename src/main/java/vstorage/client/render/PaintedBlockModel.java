package vstorage.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.cosmetic.CosmeticState;
import vstorage.cosmetic.FaceMask;
import vstorage.cosmetic.FaceOverlay;
import vstorage.network.PaintView;

/**
 * Draws one of our blocks as it has been painted (OVERVIEW §8).
 *
 * <p>Two effects, and the reason they are one class is that §8.1 makes them one drawing: a facaded block draws
 * the donor's frame <em>and keeps its own overlay</em>, so a terminal disguised as oak planks still has a screen
 * and a camouflaged wall stays usable instead of becoming a puzzle. Take either half out and the other stops
 * being expressible.
 *
 * <ul>
 *   <li><b>Facade.</b> The donor's own model does the drawing, which is what makes connected textures, biome tint
 *       and every other model behaviour keep working: we do not copy quads, we ask the block that owns them. The
 *       whole trick is that 26.2's model interface hands the position to {@code collectParts}, so the donor can be
 *       looked up per block with no block entity on the trim at all — and a trim is the block you place hundreds
 *       of.</li>
 *   <li><b>Hidden faces.</b> The model was baked with the overlay the block is designed with; §8.3's "hide this
 *       face" is a filter over those quads (see {@link FaceOverlayPart}) rather than a blockstate property,
 *       because the alternative is six booleans on every blockstate in the mod.</li>
 * </ul>
 *
 * <p>{@link #createGeometryKey} answers with the donor, the state and both masks together, so the chunk mesher
 * can cache and reuse geometry exactly as it would for a real block — a wall of facaded trims is no more expensive
 * to build than the wall it is pretending to be. <b>Both masks have to be in that key.</b> Without them two blocks
 * of the same state and donor with different faces hidden, or two cables reaching different ways, would share one
 * mesh and the second one to be built would win.
 */
public class PaintedBlockModel implements BlockStateModel {
    private final BlockStateModel original;

    /**
     * Filtered parts by (part, mode, mask).
     *
     * <p>Keyed on the part rather than rebuilt per block because the mesher asks for quads seven times per part
     * per block: filtering on every call would rebuild seven lists per block per re-mesh, and §10 is the reason
     * to care. The key holds the part by reference and {@link BlockStateModelPart} does not override equality, so
     * this is an identity cache in practice — which is what we want, since a part is baked once per state.
     *
     * <p>Concurrent because chunk meshing is threaded and every entry is derived purely from its key, so two
     * threads computing the same value at once is waste rather than a fault.
     */
    private final Map<PartKey, FaceOverlayPart> filtered = new ConcurrentHashMap<>();

    private record PartKey(
            BlockStateModelPart part, FaceOverlayPart.Mode mode, int faceMask, int armMask) {}

    /** What the mesher may cache this block's geometry under. */
    private record PaintKey(BlockState state, @Nullable BlockState donor, int faceMask, int armMask) {}

    public PaintedBlockModel(BlockStateModel original) {
        this.original = original;
    }

    private @Nullable BlockStateModel donorModel(@Nullable BlockState donor) {
        if (donor == null) {
            return null;
        }
        BlockStateModel model =
                Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(donor);
        // A donor whose model resolves back to ours would recurse forever. It cannot happen through the
        // interaction — our own blocks are refused as donors — but a resource pack could arrange it.
        return model instanceof PaintedBlockModel ? null : model;
    }

    private FaceOverlayPart filter(
            BlockStateModelPart part, FaceOverlayPart.Mode mode, int faceMask, int armMask) {
        return this.filtered.computeIfAbsent(
                new PartKey(part, mode, faceMask, armMask),
                key -> new FaceOverlayPart(key.part(), key.mode(), key.faceMask(), key.armMask()));
    }

    /**
     * Which of this block's cable arms are drawn (§4.16).
     *
     * <p>{@link vstorage.cosmetic.FaceMask#ALL} for everything that is not a cable, which is also the value that
     * skips arm classification entirely — a full-cube block has no arm quads, so asking would be work with a
     * known answer. {@code CableModel} is the one override.
     */
    protected int armMask(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return FaceMask.ALL;
    }

    /**
     * Whether a facade on this block leaves its role overlay showing (§8.1).
     *
     * <p>True for the full blocks, and that is the whole point of the base-coat split: a terminal disguised as
     * oak planks still has its screen. False for a cable, because §4.16 says the other thing — <em>"a facaded
     * cable draws the donor block whole — a cable you hid is hidden"</em> — and it has to, since a cable's overlay
     * is on a core six pixels wide that a full-cube donor would bury anyway.
     */
    protected boolean keepsOverlayUnderFacade() {
        return true;
    }

    @Override
    public void collectParts(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            RandomSource random,
            List<BlockStateModelPart> output) {
        CosmeticState paint = PaintView.get(pos.asLong());
        int faceMask = paint == null ? FaceOverlay.defaultMask(state) : paint.effectiveMask(state);
        BlockStateModel donorModel = this.donorModel(paint == null ? null : paint.donor());
        int armMask = donorModel == null ? this.armMask(level, pos, state) : FaceMask.ALL;

        if (donorModel == null && faceMask == FaceOverlay.defaultMask(state) && armMask == FaceMask.ALL) {
            // Nothing hidden, nothing disguised, nothing to leave out: the honest model, straight through. The
            // face comparison is against the block's *default* rather than against "all six", because the model
            // was baked with exactly the faces the block is designed with — so an unpainted block has nothing to
            // subtract, and that is the case every block in every chunk is in.
            this.original.collectParts(level, pos, state, random, output);
            return;
        }

        List<BlockStateModelPart> mine = new ArrayList<>(2);
        this.original.collectParts(level, pos, state, random, mine);

        if (donorModel == null) {
            for (BlockStateModelPart part : mine) {
                FaceOverlayPart filtered = this.filter(
                        part, FaceOverlayPart.Mode.WITH_BASE, faceMask, armMask);
                if (!filtered.isEmpty()) {
                    output.add(filtered);
                }
            }
            return;
        }

        // The donor draws the frame (§8.1: a facade replaces the base coat), and what is left of ours is the
        // overlay. Empty parts are left out rather than added: a facaded trim has no overlay at all, and a part
        // with no quads in it is a list the mesher would walk for nothing.
        donorModel.collectParts(level, pos, paint.donor(), random, output);
        if (!this.keepsOverlayUnderFacade()) {
            return;
        }
        for (BlockStateModelPart part : mine) {
            FaceOverlayPart overlay =
                    this.filter(part, FaceOverlayPart.Mode.OVERLAY_ONLY, faceMask, FaceMask.ALL);
            if (!overlay.isEmpty()) {
                output.add(overlay);
            }
        }
    }

    @Override
    public @Nullable Object createGeometryKey(
            BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        CosmeticState paint = PaintView.get(pos.asLong());
        BlockState donor = paint == null ? null : paint.donor();
        return new PaintKey(
                state,
                donor,
                paint == null ? FaceOverlay.defaultMask(state) : paint.effectiveMask(state),
                donor == null ? this.armMask(level, pos, state) : FaceMask.ALL);
    }

    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        BlockState donor = PaintView.facade(pos.asLong());
        BlockStateModel model = this.donorModel(donor);
        // Break and step particles follow the disguise too: a trim that looks like oak should splinter.
        return model == null
                ? this.original.particleMaterial(level, pos, state)
                : model.particleMaterial(level, pos, donor);
    }

    @Override
    public @BakedQuad.MaterialFlags int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        BlockState donor = PaintView.facade(pos.asLong());
        BlockStateModel model = this.donorModel(donor);
        return model == null
                ? this.original.materialFlags(level, pos, state)
                : model.materialFlags(level, pos, donor);
    }

    // The context-free overloads are what the interface still requires; they cannot know about a position, so
    // they answer for the unpainted block.

    @Override
    public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        this.original.collectParts(random, output);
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
