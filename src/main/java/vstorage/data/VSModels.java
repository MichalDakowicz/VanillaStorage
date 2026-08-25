package vstorage.data;

import java.util.stream.Stream;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.ModelProvider;
import net.minecraft.client.data.models.blockstates.MultiVariantGenerator;
import net.minecraft.client.data.models.blockstates.PropertyDispatch;
import net.minecraft.client.data.models.model.ModelTemplate;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.client.data.models.model.TextureMapping;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import vstorage.VanillaStorage;
import vstorage.block.ArmoryRackBlock;
import vstorage.block.NetworkNodeBlock;
import vstorage.block.StorageMonitorBlock;
import vstorage.block.StorageTerminalBlock;
import vstorage.registry.VSBlocks;
import vstorage.registry.VSItems;

/**
 * Blockstates and models.
 *
 * <p>Each block dispatches on {@link NetworkNodeBlock#VARIANT} to one model per frame material (OVERVIEW §8) —
 * fifteen small cube models rather than fifteen registered blocks, which is the whole point of keeping the
 * variant on the state and on a data component instead of in the registry.
 *
 * <p>The trim's {@code waterlogged} property is deliberately <em>not</em> dispatched on: it changes what the
 * block counts as to the fluid system, not what it looks like, so listing it would double the blockstate file
 * for two identical halves.
 *
 * <p>Item models are one per item, not one per variant. The variant is visible the moment the block is placed,
 * and a component-selected item model would be a lot of machinery for an inventory icon.
 */
public class VSModels extends ModelProvider {
    public VSModels(PackOutput output) {
        super(output, VanillaStorage.MOD_ID);
    }

    @Override
    protected void registerModels(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        this.cube(blockModels, VSBlocks.STORAGE_TRIM.get());
        this.cube(blockModels, VSBlocks.STORAGE_LINK.get());
        this.cube(blockModels, VSBlocks.NETWORK_HUB.get());
        this.terminal(blockModels);
        // §4.5 — same shape as the terminal, its own front texture so the two are told apart in a wall.
        this.orientable(blockModels, VSBlocks.CRAFTING_TERMINAL.get(), StorageTerminalBlock.FACING);
        this.orientable(blockModels, VSBlocks.ARMORY_RACK.get(), ArmoryRackBlock.FACING);
        // §4.9 — a front face, because a dock has a side you hang the pack on and a wall of them should read
        // as a kit room rather than as more cubes.
        this.orientable(
                blockModels, VSBlocks.BACKPACK_DOCK.get(), vstorage.block.BackpackDockBlock.FACING);
        // §4.6 — a front face like the terminal's, because it is a workbench you stand at.
        this.orientable(blockModels, VSBlocks.ARTISAN_BENCH.get(), vstorage.block.ArtisanBenchBlock.FACING);
        // §4.14 — a workbench you stand at, like the Artisan Bench beside it.
        this.orientable(blockModels, VSBlocks.SALVAGE_BENCH.get(), vstorage.block.SalvageBenchBlock.FACING);
        // §4.11 — plain cubes like the trim and the hub: no facing, nothing to point at. The Resonator's
        // radius is a sphere and the uplink's beacon can be in any direction, so an oriented model would be
        // making a promise about direction that the mechanic does not keep.
        // §4.10 — a plain cube as well, and for the same kind of reason: which neighbour it adopted is decided
        // by which neighbour has a screen, so a front face would be pointing at one of six possible answers.
        this.cube(blockModels, VSBlocks.TOOL_LINK.get());
        this.cube(blockModels, VSBlocks.RESONATOR.get());
        this.cube(blockModels, VSBlocks.BEACON_UPLINK.get());
        this.cube(blockModels, VSBlocks.ECHO_ANCHOR.get());
        this.monitor(blockModels);
        // §4.7 — the nodes are six-way, so the rotation dispatch is vanilla's own ROTATION_FACING rather than
        // the four-way one the terminal uses. Same fifteen models each; four more rotations of them.
        this.sixWay(blockModels, VSBlocks.IMPORT_NODE.get());
        this.sixWay(blockModels, VSBlocks.EXPORT_NODE.get());
        this.sixWay(blockModels, VSBlocks.STOCK_NODE.get());

        blockModels.registerSimpleItemModel(VSBlocks.STORAGE_TRIM.get(), blockModel("storage_trim"));
        blockModels.registerSimpleItemModel(VSBlocks.STORAGE_LINK.get(), blockModel("storage_link"));
        blockModels.registerSimpleItemModel(VSBlocks.NETWORK_HUB.get(), blockModel("network_hub"));
        blockModels.registerSimpleItemModel(
                VSBlocks.STORAGE_TERMINAL.get(), blockModel("storage_terminal"));
        blockModels.registerSimpleItemModel(
                VSBlocks.CRAFTING_TERMINAL.get(), blockModel("crafting_terminal"));
        blockModels.registerSimpleItemModel(
                VSBlocks.ARMORY_RACK.get(), blockModel("armory_rack"));
        blockModels.registerSimpleItemModel(
                VSBlocks.BACKPACK_DOCK.get(), blockModel("backpack_dock"));
        blockModels.registerSimpleItemModel(
                VSBlocks.STORAGE_MONITOR.get(), blockModel("storage_monitor"));

        blockModels.registerSimpleItemModel(
                VSBlocks.IMPORT_NODE.get(), blockModel("import_node"));
        blockModels.registerSimpleItemModel(
                VSBlocks.EXPORT_NODE.get(), blockModel("export_node"));
        blockModels.registerSimpleItemModel(
                VSBlocks.STOCK_NODE.get(), blockModel("stock_node"));

        blockModels.registerSimpleItemModel(
                VSBlocks.ARTISAN_BENCH.get(), blockModel("artisan_bench"));

        blockModels.registerSimpleItemModel(
                VSBlocks.SALVAGE_BENCH.get(), blockModel("salvage_bench"));

        blockModels.registerSimpleItemModel(VSBlocks.TOOL_LINK.get(), blockModel("tool_link"));
        blockModels.registerSimpleItemModel(VSBlocks.RESONATOR.get(), blockModel("resonator"));
        blockModels.registerSimpleItemModel(
                VSBlocks.BEACON_UPLINK.get(), blockModel("beacon_uplink"));
        blockModels.registerSimpleItemModel(
                VSBlocks.ECHO_ANCHOR.get(), blockModel("echo_anchor"));

        for (vstorage.crafting.CraftingUpgrade upgrade : vstorage.crafting.CraftingUpgrade.all()) {
            itemModels.generateFlatItem(VSItems.upgrade(upgrade).get(), ModelTemplates.FLAT_ITEM);
        }
        itemModels.generateFlatItem(VSItems.CONFIG_CARD.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(VSItems.STORAGE_CHIP.get(), ModelTemplates.FLAT_ITEM);
        itemModels.generateFlatItem(VSItems.TUNER.get(), ModelTemplates.FLAT_ITEM);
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

    /**
     * Our own cube and orientable templates, whose faces carry {@code tintindex: 0}.
     *
     * <p>Vanilla's {@code cube_all} has no tint index, and a face without one cannot be dyed at all — the
     * sixteen colours of §8 are a client-side multiply over the frame texture, which is also why one texture
     * set covers all of them instead of sixteen sets of art.
     */
    private static final ModelTemplate TINTED_CUBE_ALL = new ModelTemplate(
            java.util.Optional.of(VanillaStorage.id("block/tinted_cube_all")),
            java.util.Optional.empty(),
            TextureSlot.ALL);

    private static final ModelTemplate TINTED_CUBE_ORIENTABLE = new ModelTemplate(
            java.util.Optional.of(VanillaStorage.id("block/tinted_cube_orientable")),
            java.util.Optional.empty(),
            TextureSlot.TOP,
            TextureSlot.SIDE,
            TextureSlot.FRONT);

    private static final ModelTemplate TINTED_MONITOR = new ModelTemplate(
            java.util.Optional.of(VanillaStorage.id("block/tinted_monitor")),
            java.util.Optional.empty(),
            TextureSlot.FRONT,
            TextureSlot.SIDE);

    /**
     * A plain cube: the cable, the trim, the link and the hub.
     *
     * <p>One model, where there used to be fifteen. §8.2 removed the frame materials, so there is nothing left
     * for the blockstate to dispatch on and the block is a single model with a single texture — which is the
     * whole point of the change: the model count and the texture count fell together.
     */
    private void cube(BlockModelGenerators blockModels, Block block) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                block, BlockModelGenerators.plainVariant(createCube(block, blockModels))));
    }

    /** The terminal is oriented: one model, rotated by its facing. */
    private void terminal(BlockModelGenerators blockModels) {
        this.orientable(blockModels, VSBlocks.STORAGE_TERMINAL.get(), StorageTerminalBlock.FACING);
    }

    /**
     * A block with a front face: one model, rotated by its facing.
     *
     * <p>The dispatch used to be two-level — variant for the model, facing for the rotation — which was what
     * kept an oriented block at fifteen models rather than sixty. With the variants gone it is one model and one
     * rotation, and the comment is kept only to say why the shape is simpler than it was.
     */
    private void orientable(
            BlockModelGenerators blockModels, Block block, net.minecraft.world.level.block.state.properties.EnumProperty<Direction> facing) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                        block, BlockModelGenerators.plainVariant(createOrientable(block, blockModels)))
                .with(PropertyDispatch.modify(facing)
                        .select(Direction.NORTH, BlockModelGenerators.NOP)
                        .select(Direction.EAST, BlockModelGenerators.Y_ROT_90)
                        .select(Direction.SOUTH, BlockModelGenerators.Y_ROT_180)
                        .select(Direction.WEST, BlockModelGenerators.Y_ROT_270)));
    }

    /**
     * A block with a front face that may point in any of six directions (§4.7).
     *
     * <p>Vanilla's own {@code ROTATION_FACING} rather than the four-way dispatch above, which is the only
     * difference between the nodes and the terminals here.
     */
    private void sixWay(BlockModelGenerators blockModels, Block block) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                        block, BlockModelGenerators.plainVariant(createOrientable(block, blockModels)))
                .with(BlockModelGenerators.ROTATION_FACING));
    }

    /** The monitor is two pixels deep and always faces the room, so it gets its own thin template. */
    private void monitor(BlockModelGenerators blockModels) {
        Block block = VSBlocks.STORAGE_MONITOR.get();
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(
                        block,
                        BlockModelGenerators.plainVariant(TINTED_MONITOR.create(
                                block,
                                new TextureMapping()
                                        .put(TextureSlot.FRONT, TextureMapping.getBlockTexture(block, "_front"))
                                        .put(TextureSlot.SIDE, TextureMapping.getBlockTexture(block)),
                                blockModels.modelOutput)))
                .with(PropertyDispatch.modify(StorageMonitorBlock.FACING)
                        .select(Direction.NORTH, BlockModelGenerators.NOP)
                        .select(Direction.EAST, BlockModelGenerators.Y_ROT_90)
                        .select(Direction.SOUTH, BlockModelGenerators.Y_ROT_180)
                        .select(Direction.WEST, BlockModelGenerators.Y_ROT_270)));
    }

    private static Identifier createCube(Block block, BlockModelGenerators blockModels) {
        return TINTED_CUBE_ALL.create(
                block,
                new TextureMapping().put(TextureSlot.ALL, TextureMapping.getBlockTexture(block)),
                blockModels.modelOutput);
    }

    private static Identifier createOrientable(Block block, BlockModelGenerators blockModels) {
        return TINTED_CUBE_ORIENTABLE.create(
                block,
                new TextureMapping()
                        .put(TextureSlot.TOP, TextureMapping.getBlockTexture(block))
                        .put(TextureSlot.SIDE, TextureMapping.getBlockTexture(block))
                        .put(TextureSlot.FRONT, TextureMapping.getBlockTexture(block, "_front")),
                blockModels.modelOutput);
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
