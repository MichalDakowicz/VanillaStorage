package vstorage.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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

/** Keeps an isolated building block framed while joining adjacent full blocks into one surface. */
public final class BuildingCoatModel implements BlockStateModel {
    private final BlockStateModel original;
    private final Map<JoinKey, ConnectedBasePart> joined = new ConcurrentHashMap<>();

    private record JoinKey(BlockStateModelPart part, int neighbourhood) {}
    private record BuildingKey(BlockState state, int neighbourhood) {}

    public BuildingCoatModel(BlockStateModel original) {
        this.original = original;
    }

    @Override
    public void collectParts(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            RandomSource random,
            List<BlockStateModelPart> output) {
        int neighbourhood = BaseCoatJoin.buildingNeighbourhood(level, pos);
        if (neighbourhood == BaseCoatJoin.NONE) {
            this.original.collectParts(level, pos, state, random, output);
            return;
        }
        List<BlockStateModelPart> parts = new ArrayList<>(1);
        this.original.collectParts(level, pos, state, random, parts);
        for (BlockStateModelPart part : parts) {
            output.add(this.joined.computeIfAbsent(
                    new JoinKey(part, neighbourhood),
                    key -> new ConnectedBasePart(key.part(), key.neighbourhood(), "block/base_building/")));
        }
    }

    @Override
    public @Nullable Object createGeometryKey(
            BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return new BuildingKey(state, BaseCoatJoin.buildingNeighbourhood(level, pos));
    }

    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return this.original.particleMaterial(level, pos, state);
    }

    @Override
    public @BakedQuad.MaterialFlags int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return this.original.materialFlags(level, pos, state);
    }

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
