package vstorage.data;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import vstorage.VanillaStorage;
import vstorage.registry.VSBlocks;
import vstorage.registry.VSItems;
import vstorage.salvage.UncraftRecipe;

/** Crafting and uncrafting recipes from docs/BALANCE-SHEET.md. */
public class VSRecipes extends RecipeProvider {
    private static final Map<ItemLike, ItemLike> NETHERITE_CHAIN = Map.ofEntries(
            Map.entry(Items.NETHERITE_HELMET, Items.DIAMOND_HELMET),
            Map.entry(Items.NETHERITE_CHESTPLATE, Items.DIAMOND_CHESTPLATE),
            Map.entry(Items.NETHERITE_LEGGINGS, Items.DIAMOND_LEGGINGS),
            Map.entry(Items.NETHERITE_BOOTS, Items.DIAMOND_BOOTS),
            Map.entry(Items.NETHERITE_SWORD, Items.DIAMOND_SWORD),
            Map.entry(Items.NETHERITE_PICKAXE, Items.DIAMOND_PICKAXE),
            Map.entry(Items.NETHERITE_AXE, Items.DIAMOND_AXE),
            Map.entry(Items.NETHERITE_SHOVEL, Items.DIAMOND_SHOVEL),
            Map.entry(Items.NETHERITE_HOE, Items.DIAMOND_HOE));

    protected VSRecipes(HolderLookup.Provider registries, RecipeOutput output) {
        super(registries, output);
    }

    @Override
    protected void buildRecipes() {

        this.shapeless(RecipeCategory.MISC, VSItems.STORAGE_CHIP.get())
                .requires(Items.AMETHYST_SHARD)
                .requires(Items.COPPER_INGOT)
                .requires(Items.REDSTONE)
                .unlockedBy("has_amethyst_shard", this.has(Items.AMETHYST_SHARD))
                .save(this.output);

        this.shapeless(RecipeCategory.MISC, VSItems.STORAGE_MANUAL.get())
                .requires(Items.BOOK)
                .requires(VSItems.STORAGE_CHIP.get())
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.MISC, VSItems.CONFIG_CARD.get())
                .requires(Items.PAPER)
                .requires(VSItems.STORAGE_CHIP.get())
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.MISC, VSItems.upgrade(vstorage.crafting.CraftingUpgrade.SUB_RECIPE).get())
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.AMETHYST_SHARD)
                .requires(Items.BOOKSHELF)
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.MISC, VSItems.upgrade(vstorage.crafting.CraftingUpgrade.SUBSTITUTION).get())
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.AMETHYST_SHARD)
                .requires(Items.LAPIS_BLOCK)
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.MISC, VSItems.upgrade(vstorage.crafting.CraftingUpgrade.SPEED).get())
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.AMETHYST_SHARD)
                .requires(Items.REDSTONE_BLOCK)
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.MISC, VSItems.upgrade(vstorage.crafting.CraftingUpgrade.BULK).get())
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.AMETHYST_SHARD)
                .requires(Items.COPPER_BLOCK.weathering().unaffected())
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.MISC, VSItems.upgrade(vstorage.crafting.CraftingUpgrade.WORKSTATION).get())
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.AMETHYST_SHARD)
                .requires(Items.IRON_BLOCK)
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.TOOLS, VSItems.BACKPACK_TERMINAL_UPGRADE.get())
                .requires(vstorage.registry.VSTags.Items.UPGRADE_BASE)
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.AMETHYST_BLOCK)
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output.withConditions(new net.neoforged.neoforge.common.conditions.ModLoadedCondition("sophisticatedcore")));

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.STORAGE_TRIM.get(), 4)
                .define('N', Items.COPPER_NUGGET)
                .define('C', Items.COPPER_BLOCK.weathering().unaffected())
                .define('R', Items.REDSTONE)
                .pattern("NCN")
                .pattern("CRC")
                .pattern("NCN")
                .unlockedBy("has_copper_block", this.has(Items.COPPER_BLOCK.weathering().unaffected()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.STORAGE_LINK.get(), 2)
                .define('I', Items.IRON_INGOT)
                .define('B', Items.COPPER_BLOCK.weathering().unaffected())
                .define('H', Items.CHEST)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("IBI")
                .pattern("HSH")
                .pattern("IBI")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.NETWORK_HUB.get())
                .define('S', VSItems.STORAGE_CHIP.get())
                .define('D', Items.DIAMOND)
                .define('Q', Items.REDSTONE_BLOCK)
                .define('B', Items.COPPER_BLOCK.weathering().unaffected())
                .define('A', Items.AMETHYST_BLOCK)
                .pattern("SDS")
                .pattern("QBQ")
                .pattern("SAS")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.STORAGE_TERMINAL.get())
                .define('C', Items.COPPER_INGOT)
                .define('H', Items.CHEST)
                .define('R', Items.REDSTONE)
                .define('S', VSItems.STORAGE_CHIP.get())
                .define('O', Items.COMPARATOR)
                .pattern("CHC")
                .pattern("RSR")
                .pattern("COC")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.CRAFTING_TERMINAL.get())
                .define('C', Items.COPPER_INGOT)
                .define('M', Items.CRAFTING_TABLE)
                .define('R', Items.REDSTONE)
                .define('V', VSBlocks.STORAGE_TERMINAL.get())
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("CMC")
                .pattern("RVR")
                .pattern("CSC")
                .unlockedBy("has_storage_terminal", this.has(VSBlocks.STORAGE_TERMINAL.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.ARTISAN_BENCH.get())
                .define('C', Items.COPPER_INGOT)
                .define('Q', Items.REDSTONE_BLOCK)
                .define('S', VSItems.STORAGE_CHIP.get())
                .define('M', Items.CRAFTER)
                .define('J', Items.IRON_BLOCK)
                .pattern("CQC")
                .pattern("SMS")
                .pattern("CJC")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.SALVAGE_BENCH.get())
                .define('C', Items.COPPER_INGOT)
                .define('J', Items.IRON_BLOCK)
                .define('I', Items.IRON_INGOT)
                .define('U', Items.ANVIL)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("CJC")
                .pattern("IUI")
                .pattern("CSC")
                .unlockedBy("has_anvil", this.has(Items.ANVIL))
                .save(this.output.withConditions(SalvageEnabledCondition.INSTANCE));

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.RESONATOR.get())
                .define('C', Items.COPPER_INGOT)
                .define('T', Items.AMETHYST_SHARD)
                .define('A', Items.AMETHYST_BLOCK)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("CTC")
                .pattern("TAT")
                .pattern("CSC")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.BEACON_UPLINK.get())
                .define('A', Items.AMETHYST_BLOCK)
                .define('Z', Items.DIAMOND_BLOCK)
                .define('D', Items.DIAMOND)
                .define('Y', VSBlocks.RESONATOR.get())
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("AZA")
                .pattern("DYD")
                .pattern("ASA")
                .unlockedBy("has_resonator", this.has(VSBlocks.RESONATOR.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.ECHO_ANCHOR.get())
                .define('A', Items.AMETHYST_BLOCK)
                .define('E', Items.ECHO_SHARD)
                .define('Z', Items.NETHERITE_INGOT)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("AEA")
                .pattern("EZE")
                .pattern("ASA")
                .unlockedBy("has_echo_shard", this.has(Items.ECHO_SHARD))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.TOOL_LINK.get())
                .define('C', Items.COPPER_INGOT)
                .define('T', Items.AMETHYST_SHARD)
                .define('I', Items.IRON_INGOT)
                .define('J', Items.IRON_BLOCK)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("CTC")
                .pattern("IJI")
                .pattern("CSC")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.STORAGE_MONITOR.get())
                .define('C', Items.COPPER_INGOT)
                .define('O', Items.COMPARATOR)
                .define('G', Items.GLASS_PANE)
                .define('U', Items.ITEM_FRAME)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("COC")
                .pattern("GUG")
                .pattern("CSC")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.DECORATIONS, VSBlocks.ARMORY_RACK.get())
                .define('F', net.minecraft.tags.ItemTags.PLANKS)
                .define('I', Items.IRON_INGOT)
                .define('H', Items.CHEST)
                .pattern("FIF")
                .pattern("IHI")
                .pattern("FIF")
                .unlockedBy("has_chest", this.has(Items.CHEST))
                .save(this.output);

        this.shaped(RecipeCategory.DECORATIONS, VSBlocks.BACKPACK_DOCK.get())
                .define('C', Items.COPPER_INGOT)
                .define('L', Items.LEATHER)
                .define('I', Items.IRON_INGOT)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("CLC")
                .pattern("LIL")
                .pattern("CSC")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.IMPORT_NODE.get())
                .define('C', Items.COPPER_INGOT)
                .define('R', Items.REDSTONE)
                .define('I', Items.IRON_INGOT)
                .define('M', Items.HOPPER)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("CRC")
                .pattern("IMI")
                .pattern("CSC")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.EXPORT_NODE.get())
                .define('C', Items.COPPER_INGOT)
                .define('R', Items.REDSTONE)
                .define('I', Items.IRON_INGOT)
                .define('M', Items.DROPPER)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("CRC")
                .pattern("IMI")
                .pattern("CSC")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.STOCK_NODE.get())
                .define('C', Items.COPPER_INGOT)
                .define('O', Items.COMPARATOR)
                .define('Q', Items.REDSTONE_BLOCK)
                .define('V', VSBlocks.EXPORT_NODE.get())
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("COC")
                .pattern("QVQ")
                .pattern("CSC")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.CABLE.get(), 16)
                .define('C', Items.COPPER_INGOT)
                .define('T', Items.AMETHYST_SHARD)
                .define('R', Items.REDSTONE)
                .pattern("CTC")
                .pattern("CRC")
                .pattern("CTC")
                .unlockedBy("has_copper_ingot", this.has(Items.COPPER_INGOT))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.LINK_CABLE.get(), 8)
                .define('X', VSBlocks.CABLE.get())
                .define('B', Items.COPPER_BLOCK.weathering().unaffected())
                .define('H', Items.CHEST)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("XBX")
                .pattern("HSH")
                .pattern("XBX")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.TOOL_CABLE.get(), 4)
                .define('X', VSBlocks.CABLE.get())
                .define('T', Items.AMETHYST_SHARD)
                .define('I', Items.IRON_INGOT)
                .define('J', Items.IRON_BLOCK)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("XTX")
                .pattern("IJI")
                .pattern("XSX")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.IMPORT_CABLE.get(), 4)
                .define('X', VSBlocks.CABLE.get())
                .define('R', Items.REDSTONE)
                .define('I', Items.IRON_INGOT)
                .define('M', Items.HOPPER)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("XRX")
                .pattern("IMI")
                .pattern("XSX")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.EXPORT_CABLE.get(), 4)
                .define('X', VSBlocks.CABLE.get())
                .define('R', Items.REDSTONE)
                .define('I', Items.IRON_INGOT)
                .define('M', Items.DROPPER)
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("XRX")
                .pattern("IMI")
                .pattern("XSX")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.STOCK_CABLE.get(), 4)
                .define('X', VSBlocks.CABLE.get())
                .define('O', Items.COMPARATOR)
                .define('Q', Items.REDSTONE_BLOCK)
                .define('V', VSBlocks.EXPORT_CABLE.get())
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("XOX")
                .pattern("QVQ")
                .pattern("XSX")
                .unlockedBy("has_storage_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shaped(RecipeCategory.TOOLS, VSItems.TUNER.get())
                .define('T', Items.AMETHYST_SHARD)
                .define('I', Items.IRON_INGOT)
                .define('Z', Items.STICK)
                .pattern("  T")
                .pattern(" I ")
                .pattern("Z  ")
                .unlockedBy("has_amethyst_shard", this.has(Items.AMETHYST_SHARD))
                .save(this.output);

        this.shaped(RecipeCategory.TOOLS, VSItems.PAINT_BRUSH.get())
                .define('W', net.minecraft.tags.ItemTags.WOOL)
                .define('C', Items.COPPER_INGOT)
                .define('Z', Items.STICK)
                .pattern("  W")
                .pattern(" C ")
                .pattern("Z  ")
                .unlockedBy("has_copper_ingot", this.has(Items.COPPER_INGOT))
                .save(this.output);

        this.shaped(RecipeCategory.TOOLS, VSItems.WIRELESS_TERMINAL.get())
                .define('P', Items.ENDER_PEARL)
                .define('A', Items.AMETHYST_BLOCK)
                .define('V', VSBlocks.STORAGE_TERMINAL.get())
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern(" P ")
                .pattern("AVA")
                .pattern(" S ")
                .unlockedBy("has_storage_terminal", this.has(VSBlocks.STORAGE_TERMINAL.get()))
                .save(this.output);

        this.shaped(RecipeCategory.TOOLS, VSItems.WIRELESS_CRAFTING_TERMINAL.get())
                .define('P', Items.ENDER_PEARL)
                .define('Z', Items.NETHERITE_INGOT)
                .define('D', Items.DIAMOND)
                .define('V', VSBlocks.CRAFTING_TERMINAL.get())
                .define('S', VSItems.STORAGE_CHIP.get())
                .pattern("PZP")
                .pattern("DVD")
                .pattern("PSP")
                .unlockedBy("has_crafting_terminal", this.has(VSBlocks.CRAFTING_TERMINAL.get()))
                .save(this.output);

        // Decorative base coat variants are separate from the balance sheet's network set.
        this.shaped(RecipeCategory.BUILDING_BLOCKS, VSBlocks.BASE_COAT_BLOCK.get(), 8)
                .define('C', Items.COPPER_INGOT)
                .define('S', Items.SMOOTH_STONE)
                .pattern("CSC").pattern("SSS").pattern("CSC")
                .unlockedBy("has_copper", this.has(Items.COPPER_INGOT))
                .save(this.output);
        this.shaped(RecipeCategory.BUILDING_BLOCKS, VSBlocks.BASE_COAT_SLAB.get(), 6)
                .define('B', VSBlocks.BASE_COAT_BLOCK.get())
                .pattern("BBB")
                .unlockedBy("has_base_coat", this.has(VSBlocks.BASE_COAT_BLOCK.get()))
                .save(this.output);
        this.shaped(RecipeCategory.BUILDING_BLOCKS, VSBlocks.BASE_COAT_STAIRS.get(), 4)
                .define('B', VSBlocks.BASE_COAT_BLOCK.get())
                .pattern("B  ").pattern("BB ").pattern("BBB")
                .unlockedBy("has_base_coat", this.has(VSBlocks.BASE_COAT_BLOCK.get()))
                .save(this.output);

        NETHERITE_CHAIN.forEach(this::netheriteChain);
    }

    private void netheriteChain(ItemLike from, ItemLike to) {
        String name = "uncraft/" + net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(from.asItem())
                .getPath();
        this.output
                .withConditions(SalvageEnabledCondition.INSTANCE)
                .accept(
                        ResourceKey.create(Registries.RECIPE, VanillaStorage.id(name)),
                        new UncraftRecipe(
                                net.minecraft.world.item.crafting.Ingredient.of(from),
                                java.util.Optional.of(new ItemStackTemplate(to.asItem())),
                                java.util.List.of(new ItemStackTemplate(Items.NETHERITE_INGOT)),
                                java.util.List.of(),
                                BLOCKING_COMPONENTS,
                                java.util.Optional.empty()),
                        null);
    }

    /**
     * The components §4.15 refuses to step an item down past, for every chain this mod ships.
     *
     * <p>The two vanilla ways an item holds items. They are already caught generically by
     * {@code SalvageResolver}'s shared refusals, so listing them here is belt and braces rather than the point —
     * the point is that the field exists and every shipped chain uses it, so a pack author adding a chain for
     * modded gear has a worked example of where its upgrade component goes.
     *
     * <p><b>Sophisticated's own upgrade component is deliberately not here.</b> It is not registered in either
     * of their component classes — installed upgrades are reached through their storage wrapper — so its id
     * could only be guessed, and a guessed id would silently block nothing while looking like it worked. It
     * belongs in the Sophisticated chain data file once somebody has read the real id off a live game.
     */
    private static final java.util.List<net.minecraft.resources.Identifier> BLOCKING_COMPONENTS =
            java.util.List.of(
                    net.minecraft.resources.Identifier.withDefaultNamespace("container"),
                    net.minecraft.resources.Identifier.withDefaultNamespace("bundle_contents"));

    /** ModDevGradle drives providers through a runner; this is the only reason the class is not the provider. */
    public static class Runner extends RecipeProvider.Runner {
        public Runner(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, registries);
        }

        @Override
        protected RecipeProvider createRecipeProvider(HolderLookup.Provider registries, RecipeOutput output) {
            return new VSRecipes(registries, output);
        }

        @Override
        public String getName() {
            return "Vanilla Storage Recipes";
        }
    }
}
