package vstorage.client.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;
import vstorage.cosmetic.BuildingSurface;
import vstorage.cosmetic.BuildingVolume;

/** One non-overlapping mesh for the actual exposed building shape, not separate stretched box faces (§8.7). */
final class BuildingSurfacePart implements BlockStateModelPart {
    private static final String[] TEXTURES = {"block/base_building_framed", "block/base_building/interior",
            "block/base_building/column", "block/base_building/row", "block/base_building/corner"};
    private final BlockStateModelPart original;
    private final List<BakedQuad>[] faces;
    private final List<BakedQuad> unculled;

    @SuppressWarnings("unchecked")
    BuildingSurfacePart(BlockStateModelPart original, BuildingVolume volume) {
        this.original = original;
        this.faces = new List[6];
        for (int i = 0; i < 6; i++) this.faces[i] = new ArrayList<>();
        var interior = new ArrayList<BakedQuad>();
        BakedQuad prototype = prototype(original);
        var sprites = new TextureAtlasSprite[TEXTURES.length];
        for (int i = 0; i < sprites.length; i++) sprites[i] = Minecraft.getInstance().getAtlasManager().get(
                new SpriteId(prototype.materialInfo().sprite().atlasLocation(), VanillaStorage.id(TEXTURES[i])));
        for (var quad : BuildingSurface.mesh(volume)) {
            Direction direction = Direction.valueOf(quad.face().name());
            var patch = quad.patch();
            TextureAtlasSprite sprite = sprites[patch.tile()];
            int[] us = {patch.x0(), patch.x0(), patch.x1(), patch.x1()};
            int[] vs = {patch.y0(), patch.y1(), patch.y1(), patch.y0()};
            Vector3fc[] positions = new Vector3fc[4];
            long[] uvs = new long[4];
            for (int i = 0; i < 4; i++) {
                int[] point = quad.face().point(quad.depth(), us[i], vs[i]);
                positions[i] = new Vector3f(point[0] / 16F, point[1] / 16F, point[2] / 16F);
                uvs[i] = UVPair.pack(sprite.getU((patch.u0() + us[i] - patch.x0()) / 16F),
                        sprite.getV((patch.v0() + vs[i] - patch.y0()) / 16F));
            }
            var info = prototype.materialInfo();
            var baked = new BakedQuad(positions[0], positions[1], positions[2], positions[3],
                    uvs[0], uvs[1], uvs[2], uvs[3], direction,
                    new BakedQuad.MaterialInfo(sprite, info.layer(), info.itemRenderType(), info.tintIndex(),
                            info.shade(), info.lightEmission(), info.ambientOcclusion()));
            if (quad.boundary()) this.faces[direction.get3DDataValue()].add(baked);
            else interior.add(baked);
        }
        for (int i = 0; i < 6; i++) this.faces[i] = List.copyOf(this.faces[i]);
        this.unculled = List.copyOf(interior);
    }

    private static BakedQuad prototype(BlockStateModelPart original) {
        for (Direction direction : Direction.values()) if (!original.getQuads(direction).isEmpty())
            return original.getQuads(direction).getFirst();
        return original.getQuads(null).getFirst();
    }

    @Override public List<BakedQuad> getQuads(@Nullable Direction direction) {
        return direction == null ? this.unculled : this.faces[direction.get3DDataValue()];
    }
    @Override @SuppressWarnings("deprecation") public boolean useAmbientOcclusion() { return this.original.useAmbientOcclusion(); }
    @Override public net.minecraft.util.TriState ambientOcclusion() { return this.original.ambientOcclusion(); }
    @Override public Material.Baked particleMaterial() { return this.original.particleMaterial(); }
    @Override public @BakedQuad.MaterialFlags int materialFlags() { return this.original.materialFlags(); }
}
