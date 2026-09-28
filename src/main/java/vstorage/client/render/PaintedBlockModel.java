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
import vstorage.cosmetic.BaseCoatJoin;
import vstorage.cosmetic.CableLook;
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
 *   <li><b>A joining frame.</b> §8.6 re-tiles the base coat so a run of our blocks reads as one surface instead
 *       of a stack of boxes (see {@link ConnectedBasePart}). It belongs here rather than in a model of its own for
 *       the same reason as the rest: the answer depends on the <em>position</em>, and this is the one place in
 *       the drawing chain that is handed one.</li>
 * </ul>
 *
 * <p>{@link #createGeometryKey} answers with the donor, the state, both masks and the neighbourhood together, so
 * the chunk mesher can cache and reuse geometry exactly as it would for a real block — a wall of facaded trims is
 * no more expensive to build than the wall it is pretending to be. <b>All four have to be in that key.</b>
 * Without them two blocks of the same state and donor with different faces hidden, two cables reaching different
 * ways, or two trims with different neighbours, would share one mesh and the second one to be built would win.
 * The masks were the round-4 version of that mistake; the neighbourhood is the same mistake waiting to be made
 * again, which is why it is called out rather than merely handled.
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

    /**
     * Re-tiled base coats by (part, neighbourhood) (§8.6).
     *
     * <p>Separate from {@link #filtered} rather than folded into one key because the two compose: a block can
     * have a joining frame <em>and</em> a hidden face, and the join happens first so the filter is subtracting
     * from the quads that will actually be drawn. Keyed the same way and for the same reason — identity on the
     * part, which is baked once per state.
     *
     * <p>The neighbourhood is eighteen bits, so this map is unbounded in theory. In practice a base uses a few
     * dozen of the possible values, because the neighbourhoods that occur are the ones walls and runs and corners
     * produce. If it ever does become a problem the fix is to key on the six derived tile choices instead, which
     * collapses many neighbourhoods onto one geometry — but that is a real change and this is not yet a real
     * problem, so it is written down rather than done.
     */
    private final Map<JoinKey, ConnectedBasePart> joined = new ConcurrentHashMap<>();

    private record PartKey(
            BlockStateModelPart part, FaceOverlayPart.Mode mode, int faceMask, int cableLook) {}

    private record JoinKey(BlockStateModelPart part, int neighbourhood) {}

    /** What the mesher may cache this block's geometry under. */
    private record PaintKey(
            BlockState state, @Nullable BlockState donor, int faceMask, int cableLook, int neighbourhood) {}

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
            BlockStateModelPart part, FaceOverlayPart.Mode mode, int faceMask, int cableLook) {
        return this.filtered.computeIfAbsent(
                new PartKey(part, mode, faceMask, cableLook),
                key -> new FaceOverlayPart(key.part(), key.mode(), key.faceMask(), key.cableLook()));
    }

    /** The part with its base coat re-tiled so the frame continues into its neighbours (§8.6). */
    private ConnectedBasePart join(BlockStateModelPart part, int neighbourhood) {
        return this.joined.computeIfAbsent(
                new JoinKey(part, neighbourhood),
                key -> new ConnectedBasePart(key.part(), key.neighbourhood()));
    }

    /**
     * What this block draws on each side if it is a cable (§4.16) — see {@link CableLook}.
     *
     * <p>{@link CableLook#NOT_CABLE} for everything else, which is also the value that skips the cable
     * classification entirely — a full-cube block has no arm quads, so asking would be work with a known answer.
     * {@code CableModel} is the one override.
     *
     * <p><b>This used to be an arm mask, with {@code FaceMask.ALL} as the "not a cable" answer.</b> That doubled
     * as "a cable reaching on all six sides", which was harmless while a cable's model was only its core and arms:
     * all six arms drawn is the model as baked. It stopped being harmless when the model gained collars and ports,
     * because the model as baked then draws every variant of every side at once. A sentinel no real look can equal
     * is what keeps the fast path for the blocks that have nothing to filter.
     */
    protected int cableLook(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return CableLook.NOT_CABLE;
    }

    /**
     * The look to draw when there is no position to work one out from — see the context-free
     * {@link #collectParts(RandomSource, List)}. {@link CableLook#NOT_CABLE}, meaning "as baked", except for a
     * cable.
     */
    protected int contextFreeCableLook() {
        return CableLook.NOT_CABLE;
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
        int cableLook = donorModel == null ? this.cableLook(level, pos, state) : CableLook.NOT_CABLE;
        // §8.6 — which neighbours this block's frame runs into. Zero for a facaded block, for a cable and for a
        // block standing on its own, which is what makes the fast path below still the common case.
        int neighbourhood = donorModel == null ? BaseCoatJoin.neighbourhood(level, pos, state) : BaseCoatJoin.NONE;

        boolean nothingFiltered =
                faceMask == FaceOverlay.defaultMask(state) && cableLook == CableLook.NOT_CABLE;
        if (donorModel == null && nothingFiltered && neighbourhood == BaseCoatJoin.NONE) {
            // Nothing hidden, nothing disguised, nothing joined, nothing to leave out: the honest model, straight
            // through. The face comparison is against the block's *default* rather than against "all six",
            // because the model was baked with exactly the faces the block is designed with — so an unpainted
            // block has nothing to subtract.
            this.original.collectParts(level, pos, state, random, output);
            return;
        }

        List<BlockStateModelPart> mine = new ArrayList<>(2);
        this.original.collectParts(level, pos, state, random, mine);

        if (donorModel == null) {
            for (BlockStateModelPart part : mine) {
                // The join goes on first and the filter subtracts from its result, because §8.3 hides a face of
                // the block as it is actually drawn: hiding an overlay may not also revert its frame to the lone
                // block's picture.
                BlockStateModelPart joined =
                        neighbourhood == BaseCoatJoin.NONE ? part : this.join(part, neighbourhood);
                if (nothingFiltered) {
                    output.add(joined);
                    continue;
                }
                FaceOverlayPart filtered = this.filter(
                        joined, FaceOverlayPart.Mode.WITH_BASE, faceMask, cableLook);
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
                    this.filter(part, FaceOverlayPart.Mode.OVERLAY_ONLY, faceMask, CableLook.NOT_CABLE);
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
                donor == null ? this.cableLook(level, pos, state) : CableLook.NOT_CABLE,
                // §8.6 has to be in the key for the same reason both masks are: two blocks of the same state with
                // different neighbours draw different frames, and without this the mesher would build one of them
                // and reuse it for the other. The symptom is a wall whose join lines are right in one chunk and
                // wrong in the next, which reads as a rendering glitch rather than as a cache bug.
                donor == null ? BaseCoatJoin.neighbourhood(level, pos, state) : BaseCoatJoin.NONE);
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
        int cableLook = this.contextFreeCableLook();
        if (cableLook == CableLook.NOT_CABLE) {
            this.original.collectParts(random, output);
            return;
        }
        // A cable's model carries every variant of every side, and drawn unfiltered those are ports and core faces
        // z-fighting with each other. With no neighbours to consult, it is drawn as a cable that has none.
        List<BlockStateModelPart> mine = new ArrayList<>(2);
        this.original.collectParts(random, mine);
        for (BlockStateModelPart part : mine) {
            output.add(this.filter(part, FaceOverlayPart.Mode.WITH_BASE, FaceMask.ALL, cableLook));
        }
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
