package vstorage.client.render;

import java.util.List;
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
import vstorage.client.FacadeStore;

/**
 * Draws a facaded block as its donor (OVERVIEW §8).
 *
 * <p>Camouflage works like an armour trim: hold any block, right-click a trim, and the trim wears that block's
 * appearance. This is the render half of it, and the whole trick is that 26.2's model interface hands the
 * position to {@code collectParts} — so the donor can be looked up per block with no block entity on the trim
 * at all. A block entity per trim was the alternative, and trims are the block you place hundreds of.
 *
 * <p>The donor's own model does the drawing, which is what makes connected textures, biome tint and every
 * other model behaviour keep working: we do not copy quads, we ask the block that owns them.
 *
 * <p>{@link #createGeometryKey} returns the donor state, so the chunk mesher can cache and reuse geometry
 * exactly as it would for a real block of that kind — a wall of facaded trims is no more expensive to build
 * than the wall it is pretending to be.
 */
public class FacadeModel implements BlockStateModel {
    private final BlockStateModel original;

    public FacadeModel(BlockStateModel original) {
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
        return model instanceof FacadeModel ? null : model;
    }

    @Override
    public void collectParts(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            RandomSource random,
            List<BlockStateModelPart> output) {
        BlockState donor = FacadeStore.get(pos.asLong());
        BlockStateModel model = this.donorModel(donor);
        if (model == null) {
            this.original.collectParts(level, pos, state, random, output);
            return;
        }
        model.collectParts(level, pos, donor, random, output);
    }

    @Override
    public @Nullable Object createGeometryKey(
            BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        BlockState donor = FacadeStore.get(pos.asLong());
        return donor == null ? state : donor;
    }

    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        BlockState donor = FacadeStore.get(pos.asLong());
        BlockStateModel model = this.donorModel(donor);
        // Break and step particles follow the disguise too: a trim that looks like oak should splinter.
        return model == null
                ? this.original.particleMaterial(level, pos, state)
                : model.particleMaterial(level, pos, donor);
    }

    @Override
    public @BakedQuad.MaterialFlags int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        BlockState donor = FacadeStore.get(pos.asLong());
        BlockStateModel model = this.donorModel(donor);
        return model == null
                ? this.original.materialFlags(level, pos, state)
                : model.materialFlags(level, pos, donor);
    }

    // The context-free overloads are what the interface still requires; they cannot know about a position, so
    // they answer for the undisguised block.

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
