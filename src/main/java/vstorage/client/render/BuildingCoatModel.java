package vstorage.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.cosmetic.BuildingShapes;
import vstorage.cosmetic.BuildingVolume;

/** Shape-aware connected copper surfaces for every decorative block/slab/stair state (§8.7). */
public final class BuildingCoatModel implements BlockStateModel {
    private final BlockStateModel original;
    private final Cache cache;

    private record JoinKey(BlockStateModelPart part, BuildingVolume volume) {}
    private record BuildingKey(BlockState state, BuildingVolume volume) {}

    /** One bounded cache shared by all building states; resource reload creates a new owner and new sprites. */
    public static final class Cache {
        private final Map<JoinKey, BuildingSurfacePart> parts = new LinkedHashMap<>(64, 0.75F, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<JoinKey, BuildingSurfacePart> entry) {
                return this.size() > 512;
            }
        };

        private BuildingSurfacePart part(BlockStateModelPart original, BuildingVolume volume) {
            var key = new JoinKey(original, volume);
            synchronized (this.parts) {
                var existing = this.parts.get(key);
                if (existing != null) return existing;
            }
            // Chunk meshes can build concurrently. Generate outside the cache lock; duplicate work on a
            // simultaneous first request is preferable to serializing every chunk behind one large shape.
            var created = new BuildingSurfacePart(original, volume);
            synchronized (this.parts) {
                var existing = this.parts.get(key);
                if (existing != null) return existing;
                this.parts.put(key, created);
            }
            return created;
        }
    }

    public BuildingCoatModel(BlockStateModel original, Cache cache) {
        this.original = original;
        this.cache = cache;
    }

    @Override
    public void collectParts(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            RandomSource random,
            List<BlockStateModelPart> output) {
        BuildingVolume volume = BuildingShapes.capture(level, pos);
        List<BlockStateModelPart> parts = new ArrayList<>(1);
        this.original.collectParts(level, pos, state, random, parts);
        if (!parts.isEmpty()) output.add(this.cache.part(parts.getFirst(), volume));
    }

    @Override
    public @Nullable Object createGeometryKey(
            BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return new BuildingKey(state, BuildingShapes.capture(level, pos));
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
