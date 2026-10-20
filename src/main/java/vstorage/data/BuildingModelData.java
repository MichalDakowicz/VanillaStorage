package vstorage.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import vstorage.cosmetic.BuildingShapes;
import vstorage.cosmetic.BuildingSurface;
import vstorage.cosmetic.BuildingVolume;

/** Item/fallback geometry uses the same unstretched isolated surface mesh as world rendering (§8.7). */
final class BuildingModelData {
    private static final String[] TILES = {"base_building_framed", "base_building/interior",
            "base_building/column", "base_building/row", "base_building/corner"};
    private BuildingModelData() {}

    static Identifier create(BlockModelGenerators output, Identifier id, BlockState state, String nativeParent) {
        int shape = BuildingShapes.shape(state);
        output.modelOutput.accept(id, () -> model(shape, nativeParent));
        return id;
    }

    private static JsonObject model(int shape, String nativeParent) {
        var model = new JsonObject();
        // Inherit native item transforms while overriding its stretched per-box geometry completely.
        model.addProperty("parent", "minecraft:block/" + nativeParent);
        var textures = new JsonObject();
        textures.addProperty("particle", "vstorage:block/base_building_framed");
        for (String slot : new String[] {"side", "top", "bottom"})
            textures.addProperty(slot, "vstorage:block/base_building_framed");
        for (int i = 0; i < TILES.length; i++) textures.addProperty("tile" + i, "vstorage:block/" + TILES[i]);
        model.add("textures", textures);
        var elements = new JsonArray();
        for (var quad : BuildingSurface.mesh(BuildingVolume.isolated(shape))) {
            var patch = quad.patch();
            int[] first = quad.face().point(quad.depth(), patch.x0(), patch.y0());
            int[] last = quad.face().point(quad.depth(), patch.x1(), patch.y1());
            var element = new JsonObject();
            element.add("from", numbers(Math.min(first[0], last[0]), Math.min(first[1], last[1]), Math.min(first[2], last[2])));
            element.add("to", numbers(Math.max(first[0], last[0]), Math.max(first[1], last[1]), Math.max(first[2], last[2])));
            var face = new JsonObject();
            face.add("uv", numbers(patch.u0(), patch.v0(), patch.u1(), patch.v1()));
            face.addProperty("texture", "#tile" + patch.tile());
            String direction = quad.face().name().toLowerCase(java.util.Locale.ROOT);
            if (quad.boundary()) face.addProperty("cullface", direction);
            var faces = new JsonObject();
            faces.add(direction, face);
            element.add("faces", faces);
            elements.add(element);
        }
        model.add("elements", elements);
        return model;
    }

    private static JsonArray numbers(int... numbers) {
        var array = new JsonArray();
        for (int number : numbers) array.add(number);
        return array;
    }
}
