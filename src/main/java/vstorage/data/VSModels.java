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
import vstorage.cosmetic.WoodVariant;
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
        this.cubePerVariant(blockModels, VSBlocks.STORAGE_TRIM.get());
        this.cubePerVariant(blockModels, VSBlocks.STORAGE_LINK.get());
        this.cubePerVariant(blockModels, VSBlocks.NETWORK_HUB.get());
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
        this.cubePerVariant(blockModels, VSBlocks.TOOL_LINK.get());
        this.cubePerVariant(blockModels, VSBlocks.RESONATOR.get());
        this.cubePerVariant(blockModels, VSBlocks.BEACON_UPLINK.get());
        this.cubePerVariant(blockModels, VSBlocks.ECHO_ANCHOR.get());
        this.monitor(blockModels);
        // §4.7 — the nodes are six-way, so the rotation dispatch is vanilla's own ROTATION_FACING rather than
        // the four-way one the terminal uses. Same fifteen models each; four more rotations of them.
        this.sixWay(blockModels, VSBlocks.IMPORT_NODE.get());
        this.sixWay(blockModels, VSBlocks.EXPORT_NODE.get());
        this.sixWay(blockModels, VSBlocks.STOCK_NODE.get());

        blockModels.registerSimpleItemModel(VSBlocks.STORAGE_TRIM.get(), variantModel("storage_trim", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(VSBlocks.STORAGE_LINK.get(), variantModel("storage_link", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(VSBlocks.NETWORK_HUB.get(), variantModel("network_hub", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(
                VSBlocks.STORAGE_TERMINAL.get(), variantModel("storage_terminal", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(
                VSBlocks.CRAFTING_TERMINAL.get(), variantModel("crafting_terminal", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(
                VSBlocks.ARMORY_RACK.get(), variantModel("armory_rack", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(
                VSBlocks.BACKPACK_DOCK.get(), variantModel("backpack_dock", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(
                VSBlocks.STORAGE_MONITOR.get(), variantModel("storage_monitor", WoodVariant.DEFAULT));

        blockModels.registerSimpleItemModel(
                VSBlocks.IMPORT_NODE.get(), variantModel("import_node", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(
                VSBlocks.EXPORT_NODE.get(), variantModel("export_node", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(
                VSBlocks.STOCK_NODE.get(), variantModel("stock_node", WoodVariant.DEFAULT));

        blockModels.registerSimpleItemModel(
                VSBlocks.ARTISAN_BENCH.get(), variantModel("artisan_bench", WoodVariant.DEFAULT));

        blockModels.registerSimpleItemModel(
                VSBlocks.SALVAGE_BENCH.get(), variantModel("salvage_bench", WoodVariant.DEFAULT));

        blockModels.registerSimpleItemModel(VSBlocks.TOOL_LINK.get(), variantModel("tool_link", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(VSBlocks.RESONATOR.get(), variantModel("resonator", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(
                VSBlocks.BEACON_UPLINK.get(), variantModel("beacon_uplink", WoodVariant.DEFAULT));
        blockModels.registerSimpleItemModel(
                VSBlocks.ECHO_ANCHOR.get(), variantModel("echo_anchor", WoodVariant.DEFAULT));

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

    /** A plain cube whose every face is the variant's texture: the trim, the link and the hub. */
    private void cubePerVariant(BlockModelGenerators blockModels, Block block) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(block)
                .with(PropertyDispatch.initial(NetworkNodeBlock.VARIANT)
                        .generate(variant -> BlockModelGenerators.plainVariant(
                                createCube(variant, block, blockModels)))));
    }

    /**
     * The terminal is oriented, so its state dispatches on the variant for the model and then rotates that model
     * for the facing. Splitting it that way keeps it fifteen models instead of sixty.
     */
    private void terminal(BlockModelGenerators blockModels) {
        this.orientable(blockModels, VSBlocks.STORAGE_TERMINAL.get(), StorageTerminalBlock.FACING);
    }

    /**
     * A block with a front face: variant chooses the model, facing rotates it.
     *
     * <p>Splitting the two dispatches is what keeps an oriented block at fifteen models rather than sixty —
     * the rotation is a transform on the state, not four more files.
     */
    private void orientable(
            BlockModelGenerators blockModels,
            Block block,
            net.minecraft.world.level.block.state.properties.EnumProperty<Direction> facing) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(block)
                .with(PropertyDispatch.initial(NetworkNodeBlock.VARIANT)
                        .generate(variant -> BlockModelGenerators.plainVariant(
                                createOrientable(variant, block, blockModels))))
                .with(PropertyDispatch.modify(facing)
                        .select(Direction.NORTH, BlockModelGenerators.NOP)
                        .select(Direction.EAST, BlockModelGenerators.Y_ROT_90)
                        .select(Direction.SOUTH, BlockModelGenerators.Y_ROT_180)
                        .select(Direction.WEST, BlockModelGenerators.Y_ROT_270)));
    }

    /**
     * A block with a front face that may point in any of six directions (§4.7).
     *
     * <p>The same variant-then-rotate split as {@link #orientable}, with vanilla's {@code ROTATION_FACING}
     * doing the second half — reusing it rather than writing out six mutators means an up-facing node is
     * rotated exactly the way an observer or a dispenser is, which is what makes it look placed rather than
     * hand-turned.
     */
    private void sixWay(BlockModelGenerators blockModels, Block block) {
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(block)
                .with(PropertyDispatch.initial(NetworkNodeBlock.VARIANT)
                        .generate(variant -> BlockModelGenerators.plainVariant(
                                createOrientable(variant, block, blockModels))))
                .with(BlockModelGenerators.ROTATION_FACING));
    }

    /** The monitor is two pixels deep and always faces the room, so it gets its own thin template. */
    private void monitor(BlockModelGenerators blockModels) {
        Block block = VSBlocks.STORAGE_MONITOR.get();
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(block)
                .with(PropertyDispatch.initial(NetworkNodeBlock.VARIANT)
                        .generate(variant -> BlockModelGenerators.plainVariant(TINTED_MONITOR.createWithSuffix(
                                block,
                                "_" + variant.getSerializedName(),
                                new TextureMapping()
                                        .put(TextureSlot.FRONT, TextureMapping.getBlockTexture(block, "_front" + suffix(variant)))
                                        .put(TextureSlot.SIDE, TextureMapping.getBlockTexture(block, suffix(variant))),
                                blockModels.modelOutput))))
                .with(PropertyDispatch.modify(StorageMonitorBlock.FACING)
                        .select(Direction.NORTH, BlockModelGenerators.NOP)
                        .select(Direction.EAST, BlockModelGenerators.Y_ROT_90)
                        .select(Direction.SOUTH, BlockModelGenerators.Y_ROT_180)
                        .select(Direction.WEST, BlockModelGenerators.Y_ROT_270)));
    }

    private static Identifier createCube(WoodVariant variant, Block block, BlockModelGenerators blockModels) {
        return TINTED_CUBE_ALL.createWithSuffix(
                block,
                "_" + variant.getSerializedName(),
                new TextureMapping().put(TextureSlot.ALL, TextureMapping.getBlockTexture(block, suffix(variant))),
                blockModels.modelOutput);
    }

    private static Identifier createOrientable(WoodVariant variant, Block block, BlockModelGenerators blockModels) {
        return TINTED_CUBE_ORIENTABLE.createWithSuffix(
                block,
                "_" + variant.getSerializedName(),
                new TextureMapping()
                        .put(TextureSlot.TOP, TextureMapping.getBlockTexture(block, suffix(variant)))
                        .put(TextureSlot.SIDE, TextureMapping.getBlockTexture(block, suffix(variant)))
                        .put(TextureSlot.FRONT, TextureMapping.getBlockTexture(block, "_front" + suffix(variant))),
                blockModels.modelOutput);
    }

    private static String suffix(WoodVariant variant) {
        return "_" + variant.getSerializedName();
    }

    private static Identifier variantModel(String name, WoodVariant variant) {
        return VanillaStorage.id("block/" + name + suffix(variant));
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
