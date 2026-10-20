package vstorage.data;

import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.ModelProvider;
import net.minecraft.client.data.models.blockstates.MultiVariantGenerator;
import net.minecraft.client.data.models.blockstates.PropertyDispatch;
import net.minecraft.client.data.models.model.ItemModelUtils;
import net.minecraft.client.data.models.model.ModelTemplate;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.client.data.models.model.TextureMapping;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.client.renderer.block.dispatch.VariantMutator;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;
import vstorage.block.ArmoryRackBlock;
import vstorage.cosmetic.FaceMask;
import vstorage.cosmetic.TrimColor;
import vstorage.block.StorageMonitorBlock;
import vstorage.block.StorageTerminalBlock;
import vstorage.registry.VSBlocks;
import vstorage.registry.VSItems;

/**
 * Blockstates and models.
 *
 * <p><b>Every network block is one shared base coat plus at most one role overlay (OVERVIEW §8.1).</b> There
 * is no per-block frame texture and no variant dispatch left: a block is {@code vs_cube} if it is undecorated
 * wiring and {@code vs_cube_faced} if it has a role, and the only thing that differs between two faced blocks is
 * which overlay sprite the mapping names. That is what took the mod from 405 block textures to seventeen, and it
 * is why a new block costs one file rather than thirty.
 *
 * <p>Three facts about the templates that are not readable from the JSON and are load-bearing:
 *
 * <ul>
 *   <li><b>The overlay is baked on exactly the faces the block is designed with</b> — the front for a block you
 *       stand at, all six for one with no front — and §8.3's "hide this face" is a <em>subtraction</em> from that
 *       at render time ({@code client.render.FaceOverlayPart}) rather than a blockstate property. Six booleans on
 *       the state would multiply every block in the mod by 64, and with a facing and a dye already there the node
 *       blocks would pass six thousand states each. Baking the natural set is also what lets the item model be the
 *       block model: an icon is drawn with no position to look a mask up for, so a terminal baked with six screens
 *       would be a hotbar cube with a screen on every side.</li>
 *   <li><b>The base coat carries {@code tintindex: 0} and the overlay carries none.</b> The sixteen dyes of §8 are
 *       a client-side multiply, and the point of the split is that a dyed terminal tints its frame and keeps its
 *       screen the colour it was drawn. Vanilla's {@code cube_all} has no tint index at all, which is why these
 *       templates are ours rather than vanilla's.</li>
 *   <li><b>The overlay element is inflated by 0.03 of a texel.</b> An opaque base coat bakes onto the solid chunk
 *       layer and an overlay with alpha bakes onto cutout (26.2 derives the layer from the sprite's own
 *       transparency — see API-NOTES §29), and two coplanar quads drawn in two passes z-fight. 0.03 is invisible
 *       and enough.</li>
 * </ul>
 *
 * <p>The trim's {@code waterlogged} property is deliberately <em>not</em> dispatched on: it changes what the
 * block counts as to the fluid system, not what it looks like, so listing it would double the blockstate file
 * for two identical halves.
 */
public class VSModels extends ModelProvider {
    public VSModels(PackOutput output) {
        super(output, VanillaStorage.MOD_ID);
    }

    /** §8.1 — the one texture every block in the mod shares. */
    private static final Material BASE_COAT = new Material(VanillaStorage.id("block/base"));
    private static final Material BUILDING_FRAMED = new Material(VanillaStorage.id("block/base_building_framed"));

    /** §4.13 — the rack is built from planks, so its base uses the vanilla wood texture directly. */
    private static final Material RACK_BASE = new Material(Identifier.fromNamespaceAndPath("minecraft", "block/oak_planks"));
    private static final Material RACK_FRAME = new Material(VanillaStorage.id("block/rack_frame"));

    private static final TextureSlot BASE = TextureSlot.create("base");
    private static final TextureSlot FRAME = TextureSlot.create("frame");
    private static final TextureSlot OVERLAY = TextureSlot.create("overlay");

    /** §4.16 — a cable's role colour on its arm, beside each collar. */
    private static final TextureSlot BAND = TextureSlot.create("band");

    @Override
    protected void registerModels(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        // §3.2 — the undecorated network block. A trim is the base coat and nothing else, which is also
        // what makes it the block a facade reads best on.
        this.plain(blockModels, VSBlocks.STORAGE_TRIM.get());
        this.buildingForms(blockModels);

        // Cube blocks with a role. Their overlay shows on all six faces by default because there is no front to
        // point at: a Resonator's radius is a sphere, an uplink's beacon can be in any direction, and which
        // neighbour a Tool Link adopted is decided by which neighbour has a screen. Six identical faces is the
        // honest answer to all three, where a front face would be pointing at one of six possible answers.
        this.faced(blockModels, VSBlocks.STORAGE_LINK.get(), "link");
        this.faced(blockModels, VSBlocks.NETWORK_HUB.get(), "hub");
        this.faced(blockModels, VSBlocks.TOOL_LINK.get(), "tool_link");
        this.faced(blockModels, VSBlocks.RESONATOR.get(), "resonator");
        this.faced(blockModels, VSBlocks.BEACON_UPLINK.get(), "uplink");
        this.faced(blockModels, VSBlocks.ECHO_ANCHOR.get(), "anchor");

        // Blocks you stand at: the overlay is on the face you stand at, and the blockstate's rotation carries it
        // there. §4.5's crafting terminal is the same shape as §4.4's with its own overlay, which is the whole of
        // what tells the two apart in a wall.
        this.orientable(blockModels, VSBlocks.STORAGE_TERMINAL.get(), StorageTerminalBlock.FACING, "terminal");
        this.orientable(blockModels, VSBlocks.CRAFTING_TERMINAL.get(), StorageTerminalBlock.FACING, "crafting");
        // §4.13 — vanilla oak planks under a narrow spruce rim, untinted (see VSColors).
        this.rack(blockModels);
        // §4.9, docs/TEXTURES.md §4.1 — a bracket rather than a cube, so the pack in it is visible from across
        // a room. Its own template, and the only block in the mod whose shape is not a cube or a plate.
        this.dock(blockModels);
        this.orientable(
                blockModels, VSBlocks.ARTISAN_BENCH.get(), vstorage.block.ArtisanBenchBlock.FACING, "bench");
        this.orientable(
                blockModels, VSBlocks.SALVAGE_BENCH.get(), vstorage.block.SalvageBenchBlock.FACING, "salvage");

        this.monitor(blockModels);

        // §4.7 — the nodes are six-way, so the rotation dispatch is vanilla's own ROTATION_FACING rather than
        // the four-way one the terminals use. One model each; six rotations of it.
        this.sixWay(blockModels, VSBlocks.IMPORT_NODE.get(), "import");
        this.sixWay(blockModels, VSBlocks.EXPORT_NODE.get(), "export");
        this.sixWay(blockModels, VSBlocks.STOCK_NODE.get(), "stock");

        // §4.16 — the slim forms. One pipe for all six, told apart by a band of the role's colour beside each
        // collar rather than by the block form's overlay (createCable says why). Which arms are drawn is decided
        // per position at mesh time (CableModel), so there is nothing here for a blockstate to dispatch on beyond
        // the facing the three automation cables already had.
        this.cable(blockModels, VSBlocks.CABLE.get(), null);
        this.cable(blockModels, VSBlocks.LINK_CABLE.get(), "link");
        this.cable(blockModels, VSBlocks.TOOL_CABLE.get(), "tool_link");
        this.sixWayCable(blockModels, VSBlocks.IMPORT_CABLE.get(), "import");
        this.sixWayCable(blockModels, VSBlocks.EXPORT_CABLE.get(), "export");
        this.sixWayCable(blockModels, VSBlocks.STOCK_CABLE.get(), "stock");

        // Full-block icons use the placed model. That works because a block is baked with the overlay it was designed
        // with rather than with all six: an oriented block's overlay is on its model's north face, which is the
        // face vanilla's own block/block gui transform turns towards you — the same reason a furnace icon shows
        // its front. Cable icons below use straight segments instead. See blockItem for the constant tint.
        this.blockItem(blockModels, VSBlocks.STORAGE_TRIM.get(), blockModel("storage_trim"));
        this.blockItem(blockModels, VSBlocks.STORAGE_LINK.get(), blockModel("storage_link"));
        this.blockItem(blockModels, VSBlocks.NETWORK_HUB.get(), blockModel("network_hub"));
        this.blockItem(blockModels, VSBlocks.TOOL_LINK.get(), blockModel("tool_link"));
        this.blockItem(blockModels, VSBlocks.RESONATOR.get(), blockModel("resonator"));
        this.blockItem(blockModels, VSBlocks.BEACON_UPLINK.get(), blockModel("beacon_uplink"));
        this.blockItem(blockModels, VSBlocks.ECHO_ANCHOR.get(), blockModel("echo_anchor"));
        this.blockItem(blockModels, VSBlocks.STORAGE_MONITOR.get(), blockModel("storage_monitor"));
        this.blockItem(blockModels, VSBlocks.STORAGE_TERMINAL.get(), blockModel("storage_terminal"));
        this.blockItem(blockModels, VSBlocks.CRAFTING_TERMINAL.get(), blockModel("crafting_terminal"));
        // The one untinted icon: vanilla oak planks already carry their color.
        blockModels.registerSimpleItemModel(VSBlocks.ARMORY_RACK.get(), blockModel("armory_rack"));
        this.blockItem(blockModels, VSBlocks.BACKPACK_DOCK.get(), blockModel("backpack_dock"));
        this.blockItem(blockModels, VSBlocks.ARTISAN_BENCH.get(), blockModel("artisan_bench"));
        this.blockItem(blockModels, VSBlocks.SALVAGE_BENCH.get(), blockModel("salvage_bench"));
        this.blockItem(blockModels, VSBlocks.IMPORT_NODE.get(), blockModel("import_node"));
        this.blockItem(blockModels, VSBlocks.EXPORT_NODE.get(), blockModel("export_node"));
        this.blockItem(blockModels, VSBlocks.STOCK_NODE.get(), blockModel("stock_node"));
        // A placed cable grows arms toward neighbours. Its inventory icon has no neighbours, so show one line.
        this.blockItem(blockModels, VSBlocks.CABLE.get(), blockModel("cable_item"));
        this.cableItem(blockModels, VSBlocks.LINK_CABLE.get(), "link");
        this.cableItem(blockModels, VSBlocks.TOOL_CABLE.get(), "tool_link");
        this.cableItem(blockModels, VSBlocks.IMPORT_CABLE.get(), "import");
        this.cableItem(blockModels, VSBlocks.EXPORT_CABLE.get(), "export");
        this.cableItem(blockModels, VSBlocks.STOCK_CABLE.get(), "stock");

        for (vstorage.crafting.CraftingUpgrade upgrade : vstorage.crafting.CraftingUpgrade.all()) {
            itemModels.generateFlatItem(VSItems.upgrade(upgrade).get(), ModelTemplates.FLAT_ITEM);
        }
        itemModels.generateFlatItem(VSItems.CONFIG_CARD.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(VSItems.STORAGE_CHIP.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(VSItems.TUNER.get(), ModelTemplates.FLAT_ITEM);
        // §8.3 — the Paint Brush. Its sprite is a placeholder alongside the base coat's, and for the same
        // reason: the art conversation is one conversation, and the plumbing does not wait on it.
        itemModels.generateFlatItem(VSItems.PAINT_BRUSH.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(VSItems.STORAGE_MANUAL.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(VSItems.WIRELESS_TERMINAL.get(), ModelTemplates.FLAT_ITEM);
        // §4.12 — the crafting variant. Its sprite is currently a copy of the plain terminal's and is
        // flagged as a placeholder in docs/TEXTURES.md: the two have to be distinguishable in a hotbar,
        // and shipping them identical is a known gap rather than an oversight.
        itemModels.generateFlatItem(VSItems.WIRELESS_CRAFTING_TERMINAL.get(), ModelTemplates.FLAT_ITEM);
        // §9.1 — generated unconditionally, like the item itself: this run has no Sophisticated on its
        // classpath and never will, so a conditional model would mean no model at all.
        itemModels.generateFlatItem(VSItems.BACKPACK_TERMINAL_UPGRADE.get(), ModelTemplates.FLAT_ITEM);
    }

    private static final ModelTemplate VS_CUBE = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_cube")), Optional.empty(), BASE);

    /** Shape-aware meshes preserve texel scale, silhouette borders and native stair/slab item transforms (§8.7). */
    private void buildingForms(BlockModelGenerators blockModels) {
        Block full = VSBlocks.BASE_COAT_BLOCK.get();
        Block slab = VSBlocks.BASE_COAT_SLAB.get();
        Block stairs = VSBlocks.BASE_COAT_STAIRS.get();
        TextureMapping cube = TextureMapping.cube(BUILDING_FRAMED);
        Identifier fullModel = ModelTemplates.CUBE_ALL.create(full, cube, blockModels.modelOutput);
        var slabState = slab.defaultBlockState();
        var stairState = stairs.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST)
                .setValue(StairBlock.HALF, Half.BOTTOM);
        Identifier slabBottom = BuildingModelData.create(blockModels, VanillaStorage.id("block/base_coat_slab"),
                slabState.setValue(SlabBlock.TYPE, SlabType.BOTTOM), "slab");
        Identifier slabTop = BuildingModelData.create(blockModels, VanillaStorage.id("block/base_coat_slab_top"),
                slabState.setValue(SlabBlock.TYPE, SlabType.TOP), "slab_top");
        Identifier inner = BuildingModelData.create(blockModels, VanillaStorage.id("block/base_coat_stairs_inner"),
                stairState.setValue(StairBlock.SHAPE, StairsShape.INNER_RIGHT), "inner_stairs");
        Identifier straight = BuildingModelData.create(blockModels, VanillaStorage.id("block/base_coat_stairs"),
                stairState.setValue(StairBlock.SHAPE, StairsShape.STRAIGHT), "stairs");
        Identifier outer = BuildingModelData.create(blockModels, VanillaStorage.id("block/base_coat_stairs_outer"),
                stairState.setValue(StairBlock.SHAPE, StairsShape.OUTER_RIGHT), "outer_stairs");
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                full, BlockModelGenerators.plainVariant(fullModel)));
        blockModels.blockStateOutput.accept(BlockModelGenerators.createSlab(
                slab, BlockModelGenerators.plainVariant(slabBottom), BlockModelGenerators.plainVariant(slabTop),
                BlockModelGenerators.plainVariant(fullModel)));
        blockModels.blockStateOutput.accept(BlockModelGenerators.createStairs(
                stairs, BlockModelGenerators.plainVariant(inner), BlockModelGenerators.plainVariant(straight),
                BlockModelGenerators.plainVariant(outer)));
        blockModels.registerSimpleItemModel(full, fullModel);
        blockModels.registerSimpleItemModel(slab, slabBottom);
        blockModels.registerSimpleItemModel(stairs, straight);
    }

    /** Base coat with the overlay on the model's north face — the one the blockstate's rotation aims. */
    private static final ModelTemplate VS_CUBE_FACED = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_cube_faced")), Optional.empty(), BASE, OVERLAY);

    private static final ModelTemplate VS_RACK = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_rack")), Optional.empty(), BASE, FRAME, OVERLAY);

    /** Base coat with the overlay on all six, for a block with no front to point at. */
    private static final ModelTemplate VS_CUBE_FACED_ALL = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_cube_faced_all")), Optional.empty(), BASE, OVERLAY);

    /**
     * §4.16 — a six-pixel core with an arm toward each face, and no overlay.
     *
     * <p>Every variant of every side is in every cable model, always: the core's six faces, six arms, six collars
     * and, on a cable with a role, the role bands beside the collars. Which of them a placed cable draws is a filter over the baked quads at mesh time
     * ({@code client.render.CableModel}, {@code cosmetic.CableLook}), for the same reason hiding a face is: six
     * connection booleans on the state would cost about 23,000 blockstates across the six cable forms, because our
     * blocks already carry a dye and the automation cables a six-way facing on top of it. The four cable templates
     * are written by {@code tools/generate_cable_models.py} rather than by hand, because they say one thing six
     * ways and a typed copy is where one of the six ends up a pixel off.
     */
    private static final ModelTemplate VS_CABLE = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_cable")), Optional.empty(), BASE);

    private static final ModelTemplate VS_CABLE_ITEM_FACED = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_cable_item_faced")), Optional.empty(), BASE, BAND);

    /** A role cable's icon: a length of pipe between two collars, wearing its band inside both (§4.16). */
    private void cableItem(BlockModelGenerators blockModels, Block block, String role) {
        Identifier model = VS_CABLE_ITEM_FACED.createWithSuffix(block, "_item",
                new TextureMapping().put(BASE, BASE_COAT).put(BAND, band(role)), blockModels.modelOutput);
        this.blockItem(blockModels, block, model);
    }

    /** A cable with its role overlay on the core's north face, aimed by the blockstate's rotation. */
    private static final ModelTemplate VS_CABLE_FACED = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_cable_faced")), Optional.empty(), BASE, BAND);

    /** A cable with its role overlay on all six of the core, for a form with no front to point at. */
    private static final ModelTemplate VS_CABLE_FACED_ALL = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_cable_faced_all")), Optional.empty(), BASE, BAND);

    private static final ModelTemplate VS_MONITOR = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_monitor")), Optional.empty(), BASE, OVERLAY);

    /** Base coat only: the trim, and any cable core that carries no role. */
    private void plain(BlockModelGenerators blockModels, Block block) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                block,
                BlockModelGenerators.plainVariant(VS_CUBE.create(
                        block, new TextureMapping().put(BASE, BASE_COAT), blockModels.modelOutput))));
    }

    /** Base coat plus a role overlay, no facing: the decoration is the same on all six faces. */
    private void faced(BlockModelGenerators blockModels, Block block, String role) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                block,
                BlockModelGenerators.plainVariant(create(VS_CUBE_FACED_ALL, block, role, blockModels))));
    }

    /**
     * A block with a front face: one model, rotated by its facing.
     *
     * <p>The rotation carries the overlay to the facing direction, which matters more than it looks: baked quads
     * are rotated at bake time, cullfaces included, so the face mask that {@code FaceOverlays} filters on is in
     * <em>world</em> space — the direction the player is looking at and clicked on, not the model's north.
     */
    private void orientable(
            BlockModelGenerators blockModels, Block block, EnumProperty<Direction> facing, String role) {
        this.orientable(blockModels, block, facing, role, BASE_COAT);
    }

    /**
     * The four-way rotation, <b>with uvlock</b> on every turned facing.
     *
     * <p>Without uvlock a Y rotation turns the top and bottom faces' UVs with the block, so a terminal facing south
     * has its top face upside down relative to one facing north. The base coat is lit from the top-left and its
     * brushed field has a direction, so two such blocks side by side drew a frame lit on the left beside one lit
     * on the right, and a field that stopped dead at the seam instead of continuing — found by the user on a
     * joined run of top faces. A rotation-symmetric frame was the suggested fix and it would only have fixed half:
     * the field would still not continue across a quarter-turned neighbour. uvlock keeps the up and down faces
     * aligned to the world whatever the facing, which fixes both, and leaves the side faces — and so the front
     * overlay — as they were, because a Y rotation never turns a side face's v axis.
     */
    private void orientable(
            BlockModelGenerators blockModels,
            Block block,
            EnumProperty<Direction> facing,
            String role,
            Material base) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                        block,
                        BlockModelGenerators.plainVariant(create(VS_CUBE_FACED, block, role, base, blockModels)))
                .with(PropertyDispatch.modify(facing)
                        .select(Direction.NORTH, BlockModelGenerators.NOP)
                        .select(Direction.EAST, BlockModelGenerators.Y_ROT_90.then(BlockModelGenerators.UV_LOCK))
                        .select(Direction.SOUTH, BlockModelGenerators.Y_ROT_180.then(BlockModelGenerators.UV_LOCK))
                        .select(Direction.WEST, BlockModelGenerators.Y_ROT_270.then(BlockModelGenerators.UV_LOCK))));
    }

    /** Oak planks stay visible through the narrow rim on every face; only the armory mark rotates to the front. */
    private void rack(BlockModelGenerators blockModels) {
        Block block = VSBlocks.ARMORY_RACK.get();
        Identifier model = VS_RACK.create(block, new TextureMapping()
                .put(BASE, RACK_BASE).put(FRAME, RACK_FRAME).put(OVERLAY, overlay("rack")), blockModels.modelOutput);
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                        block, BlockModelGenerators.plainVariant(model))
                .with(PropertyDispatch.modify(ArmoryRackBlock.FACING)
                        .select(Direction.NORTH, BlockModelGenerators.NOP)
                        .select(Direction.EAST, BlockModelGenerators.Y_ROT_90.then(BlockModelGenerators.UV_LOCK))
                        .select(Direction.SOUTH, BlockModelGenerators.Y_ROT_180.then(BlockModelGenerators.UV_LOCK))
                        .select(Direction.WEST, BlockModelGenerators.Y_ROT_270.then(BlockModelGenerators.UV_LOCK))));
    }

    /** §4.9 — a back plate, two arms and a shelf. The rendered pack carries its identity. */
    private static final ModelTemplate VS_DOCK = new ModelTemplate(
            Optional.of(VanillaStorage.id("block/vs_dock")), Optional.empty(), BASE);

    /** A cable with no facing: the plain Cable, and the Link and Tool forms whose marking is on all six. */
    private void cable(BlockModelGenerators blockModels, Block block, @Nullable String role) {
        Identifier model = role == null
                ? VS_CABLE.create(block, new TextureMapping().put(BASE, BASE_COAT), blockModels.modelOutput)
                : createCable(VS_CABLE_FACED_ALL, block, role, blockModels);
        blockModels.blockStateOutput.accept(
                MultiVariantGenerator.dispatch(block, BlockModelGenerators.plainVariant(model)));
    }

    /**
     * A cable that points at a container, so a six-way rotation like the node it is the thin form of (§4.7).
     *
     * <p><b>With uvlock, like the nodes.</b> It used to be vanilla's plain {@code ROTATION_FACING}, which turns each
     * face's texture with the face. That was invisible while a cable was one flat field, and it stopped being
     * invisible when the arms became one continuous line: every cable face samples its texture at its own position
     * so that two arms meeting at a block boundary continue each other, and a turned Import Cable's arms would
     * sample the field turned — a seam in the middle of a straight run, at every automation cable in it. uvlock
     * puts every face back on world coordinates, which also keeps the collar's mouth lit from the same corner as
     * on a plain cable. The band is one colour round the arm, so nothing on it can come out turned.
     */
    private void sixWayCable(BlockModelGenerators blockModels, Block block, String role) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                        block,
                        BlockModelGenerators.plainVariant(createCable(VS_CABLE_FACED, block, role, blockModels)))
                .with(ROTATION_FACING_UV_LOCKED));
    }

    /** A block with a front face that may point in any of six directions (§4.7). */
    private void sixWay(BlockModelGenerators blockModels, Block block, String role) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                        block,
                        BlockModelGenerators.plainVariant(create(VS_CUBE_FACED, block, role, blockModels)))
                .with(ROTATION_FACING_UV_LOCKED));
    }

    /**
     * Vanilla's {@code ROTATION_FACING} with uvlock on every turned facing — see the four-way {@link #orientable}
     * for why. For the nodes it matters on the sides too: an X rotation turns the side faces' UVs as well, so a node
     * facing up had its four side faces lit from four different corners. The front overlay is radially symmetric
     * (generate_overlays.py), so the one face uvlock does turn under it looks the same.
     */
    private static final PropertyDispatch<VariantMutator> ROTATION_FACING_UV_LOCKED =
            PropertyDispatch.modify(BlockStateProperties.FACING)
                    .select(Direction.DOWN, BlockModelGenerators.X_ROT_90.then(BlockModelGenerators.UV_LOCK))
                    .select(Direction.UP, BlockModelGenerators.X_ROT_270.then(BlockModelGenerators.UV_LOCK))
                    .select(Direction.NORTH, BlockModelGenerators.NOP)
                    .select(Direction.SOUTH, BlockModelGenerators.Y_ROT_180.then(BlockModelGenerators.UV_LOCK))
                    .select(Direction.WEST, BlockModelGenerators.Y_ROT_270.then(BlockModelGenerators.UV_LOCK))
                    .select(Direction.EAST, BlockModelGenerators.Y_ROT_90.then(BlockModelGenerators.UV_LOCK));

    /** The dock is a bracket, so it gets its own template and the same four-way rotation a terminal has. */
    private void dock(BlockModelGenerators blockModels) {
        Block block = VSBlocks.BACKPACK_DOCK.get();
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                        block,
                        BlockModelGenerators.plainVariant(VS_DOCK.create(
                                block, new TextureMapping().put(BASE, BASE_COAT), blockModels.modelOutput)))
                .with(PropertyDispatch.modify(vstorage.block.BackpackDockBlock.FACING)
                        .select(Direction.NORTH, BlockModelGenerators.NOP)
                        .select(Direction.EAST, BlockModelGenerators.Y_ROT_90)
                        .select(Direction.SOUTH, BlockModelGenerators.Y_ROT_180)
                        .select(Direction.WEST, BlockModelGenerators.Y_ROT_270)));
    }

    /** The monitor is two pixels deep and always faces the room, so it gets its own thin template. */
    private void monitor(BlockModelGenerators blockModels) {
        Block block = VSBlocks.STORAGE_MONITOR.get();
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                        block,
                        BlockModelGenerators.plainVariant(VS_MONITOR.create(
                                block,
                                new TextureMapping()
                                        .put(BASE, BASE_COAT)
                                        .put(OVERLAY, overlay("monitor")),
                                blockModels.modelOutput)))
                .with(PropertyDispatch.modify(StorageMonitorBlock.FACING)
                        .select(Direction.NORTH, BlockModelGenerators.NOP)
                        .select(Direction.EAST, BlockModelGenerators.Y_ROT_90)
                        .select(Direction.SOUTH, BlockModelGenerators.Y_ROT_180)
                        .select(Direction.WEST, BlockModelGenerators.Y_ROT_270)));
    }

    private static Identifier create(
            ModelTemplate template, Block block, String role, BlockModelGenerators blockModels) {
        return create(template, block, role, BASE_COAT, blockModels);
    }

    private static Identifier create(
            ModelTemplate template, Block block, String role, Material base, BlockModelGenerators blockModels) {
        return template.create(
                block,
                new TextureMapping().put(BASE, base).put(OVERLAY, overlay(role)),
                blockModels.modelOutput);
    }

    /**
     * A cable with a role: the plain cable, and the role's band beside each collar (§4.16).
     *
     * <p><b>No role overlay any more</b>, where every other block with a role wears its block form's. It was on the
     * core, and it went for two reasons. An automation cable's mark was on its core's front, which is exactly the
     * face its own arm to the container covers, so no working Import, Export or Stock Cable ever showed it; and a
     * Link or Tool Cable showing a mark on every open side of its core looked like a different object from the
     * plain pipe beside it. The user asked for them all to "match visually", so the band — on the arm, just inside
     * the collar, where the pipe meets the block — is now the whole of a cable's identity.
     */
    private static Identifier createCable(
            ModelTemplate template, Block block, String role, BlockModelGenerators blockModels) {
        return template.create(
                block, new TextureMapping().put(BASE, BASE_COAT).put(BAND, band(role)), blockModels.modelOutput);
    }

    /** §4.16 — one band per role, in a folder of its own so "is this quad a band" is a path test too. */
    private static Material band(String role) {
        return new Material(VanillaStorage.id("block/cable/band/" + role));
    }

    /** §8.1 — one transparent 16x16 per role, in its own folder so "is this quad an overlay" is a path test. */
    private static Material overlay(String role) {
        return new Material(VanillaStorage.id("block/" + FaceMask.OVERLAY_TEXTURE_FOLDER + "/" + role));
    }

    /**
     * A block's item model: its placed model, with the undyed copper multiplied over the base coat.
     *
     * <p>A block item is never dyed — the dye is a blockstate, and a broken block drops undyed — so the icon is
     * always the undyed look, which since the generated base coat is copper ({@link TrimColor#UNDYED_TINT}), not the texture as
     * drawn. An item model with no tint source draws a tint-index quad unmultiplied, so without this every block in
     * the inventory would be the near-grey texture while the same block placed was copper.
     */
    private void blockItem(BlockModelGenerators blockModels, Block block, Identifier model) {
        blockModels.registerSimpleTintedItemModel(block, model, ItemModelUtils.constantTint(TrimColor.UNDYED_TINT));
    }

    private static Identifier blockModel(String name) {
        return VanillaStorage.id("block/" + name);
    }

    // Taken from the registers rather than listed by hand: a block added later cannot then silently ship with
    // no model, because validation fails the build instead.
    @Override
    protected Stream<? extends Holder<Block>> getKnownBlocks() {
        return VSBlocks.BLOCKS.getEntries().stream();
    }

    @Override
    protected Stream<? extends Holder<Item>> getKnownItems() {
        return VSItems.ITEMS.getEntries().stream();
    }
}
