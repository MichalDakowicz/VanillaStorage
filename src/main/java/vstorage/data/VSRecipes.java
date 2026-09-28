package vstorage.data;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponentPatch;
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
import vstorage.registry.VSDataComponents;
import vstorage.registry.VSItems;
import vstorage.salvage.UncraftRecipe;

/**
 * Recipes (OVERVIEW §12).
 *
 * <p>Two things the shapes are doing deliberately:
 *
 * <ul>
 *   <li><b>Trims are cheap.</b> They are the block you place hundreds of, so they cost copper and come out eight
 *       at a time. The real gates in this mod are the hub, the Tool Links and the beacon tier — not the wiring.</li>
 *   <li><b>Every recipe goes through the Storage Chip.</b> Amethyst, copper and redstone, once, so the whole
 *       family reads as one set rather than a pile of unrelated blocks (§4.12).</li>
 * </ul>
 *
 * <p>Nothing here carries a frame material any more. §8.2 removed the fifteen wood variants, and with them the
 * reason the terminal's recipe existed fifteen times: a shapeless ingredient matches an item rather than its
 * components, so a recipe with one terminal in it could not tell a cherry terminal from an oak one and had to be
 * told which to make. With no material to carry, the frame is {@code #minecraft:planks} and takes whatever wood
 * the player has.
 *
 * <p>§4.16's cables convert with the blocks they are the thin form of, one for one in both directions — see
 * {@link #cableForm} for why the ratio is not "thin uses less material".
 */
public class VSRecipes extends RecipeProvider {
    /**
     * The frame every one of these blocks is built from: any planks.
     *
     * <p>This used to be a map of fifteen materials to fifteen ingredients, and every recipe below was
     * generated fifteen times so that the wood you used decided the block's frame material. §8.2 removed the
     * frame materials, so what is left is one recipe per block and an ingredient that takes whatever wood the
     * player happens to have — which is the more vanilla answer anyway, and the reason it can be a tag now is
     * exactly that the result no longer has to remember which plank went in.</p>
     */
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> FRAME =
            net.minecraft.tags.ItemTags.PLANKS;

    /**
     * Vanilla's one upgrade chain, netherite over diamond (§4.15).
     *
     * <p>Every entry returns its netherite ingot <b>in full</b> and nothing else: the diamond-tier materials
     * underneath belong to the diamond item, which is handed back whole rather than broken up. Stepping a
     * netherite pickaxe down and then salvaging the diamond pickaxe is two decisions, and §4.15 is explicit that
     * each step is its own confirmed row.
     */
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


    /**
     * §4.16 — a block and its cable form convert into each other, one for one, both ways.
     *
     * <p>One for one rather than "a trim makes four cables", and that is worth stating because thin obviously
     * uses less material. Two reasons. A cable is <em>the same wiring</em> (§4.16), so pricing it below a trim
     * would say it is worse. And any other ratio makes the pair a loop worth running: three cables back to a
     * trim and out again to four would be a copper duplicator, and a mod whose non-goals include "no machines"
     * should not ship one by accident.
     */
    private void cableForm(net.minecraft.world.level.block.Block block, net.minecraft.world.level.block.Block cable) {
        this.shapeless(RecipeCategory.REDSTONE, cable)
                .requires(block)
                .unlockedBy("has_block", this.has(block))
                .save(this.output, recipeKey(cable, "from_block"));
        this.shapeless(RecipeCategory.REDSTONE, block)
                .requires(cable)
                .unlockedBy("has_cable", this.has(cable))
                .save(this.output, recipeKey(block, "from_cable"));
    }

    /**
     * A recipe id of the form {@code vstorage:<result>_from_<source>}.
     *
     * <p>Needed because the cable pair is the only place in this file where one result has two recipes: the
     * default id is the result's own name, so a trim made from a cable and a trim made from copper would collide
     * and the second would silently replace the first.
     */
    private static ResourceKey<net.minecraft.world.item.crafting.Recipe<?>> recipeKey(
            ItemLike result, String suffix) {
        String name = net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .getKey(result.asItem())
                        .getPath()
                + "_" + suffix;
        return ResourceKey.create(Registries.RECIPE, VanillaStorage.id(name));
    }

    @Override
    protected void buildRecipes() {
        this.shapeless(RecipeCategory.MISC, VSItems.STORAGE_CHIP.get())
                .requires(Items.AMETHYST_SHARD)
                .requires(Items.COPPER_INGOT)
                .requires(Items.REDSTONE)
                .unlockedBy("has_amethyst", this.has(Items.AMETHYST_SHARD))
                .save(this.output);

        this.shapeless(RecipeCategory.TOOLS, VSItems.TUNER.get())
                .requires(Items.IRON_INGOT)
                .requires(Items.AMETHYST_SHARD)
                .requires(Items.STICK)
                .unlockedBy("has_amethyst", this.has(Items.AMETHYST_SHARD))
                .save(this.output);

        // §8.3 — deliberately the cheapest tool in the mod. Appearance costs nothing in §8 (no energy, no
        // charge, no wear), so a brush a player has to save up for would be a gate in front of a free feature.
        // Any wool rather than white: sixteen colours of wool are one ingredient, and the brush is not a dye.
        this.shapeless(RecipeCategory.TOOLS, VSItems.PAINT_BRUSH.get())
                .requires(Items.STICK)
                .requires(Items.COPPER_INGOT)
                .requires(net.minecraft.tags.ItemTags.WOOL)
                .unlockedBy("has_copper", this.has(Items.COPPER_INGOT))
                .save(this.output);

        this.shaped(RecipeCategory.REDSTONE, VSBlocks.STORAGE_TRIM.get(), 8)
                .define('C', Items.COPPER_INGOT)
                .define('R', Items.REDSTONE)
                .define('N', Items.IRON_NUGGET)
                .pattern("CCC")
                .pattern("CRC")
                .pattern("CN ")
                .unlockedBy("has_copper", this.has(Items.COPPER_INGOT))
                .save(this.output);

        // Decorative base material shares the copper finish but carries no network connection.
        this.shaped(RecipeCategory.BUILDING_BLOCKS, VSBlocks.BASE_COAT_BLOCK.get(), 8)
                .define('C', Items.COPPER_INGOT)
                .define('S', Items.SMOOTH_STONE)
                .pattern("CSC")
                .pattern("SSS")
                .pattern("CSC")
                .unlockedBy("has_copper", this.has(Items.COPPER_INGOT))
                .save(this.output);
        this.shaped(RecipeCategory.BUILDING_BLOCKS, VSBlocks.BASE_COAT_SLAB.get(), 6)
                .define('B', VSBlocks.BASE_COAT_BLOCK.get())
                .pattern("BBB")
                .unlockedBy("has_base_coat", this.has(VSBlocks.BASE_COAT_BLOCK.get()))
                .save(this.output);
        this.shaped(RecipeCategory.BUILDING_BLOCKS, VSBlocks.BASE_COAT_STAIRS.get(), 4)
                .define('B', VSBlocks.BASE_COAT_BLOCK.get())
                .pattern("B  ")
                .pattern("BB ")
                .pattern("BBB")
                .unlockedBy("has_base_coat", this.has(VSBlocks.BASE_COAT_BLOCK.get()))
                .save(this.output);

        // §4.16 — the six cable forms, each convertible with the block it is the thin form of.
        this.cableForm(VSBlocks.STORAGE_TRIM.get(), VSBlocks.CABLE.get());
        this.cableForm(VSBlocks.STORAGE_LINK.get(), VSBlocks.LINK_CABLE.get());
        this.cableForm(VSBlocks.TOOL_LINK.get(), VSBlocks.TOOL_CABLE.get());
        this.cableForm(VSBlocks.IMPORT_NODE.get(), VSBlocks.IMPORT_CABLE.get());
        this.cableForm(VSBlocks.EXPORT_NODE.get(), VSBlocks.EXPORT_CABLE.get());
        this.cableForm(VSBlocks.STOCK_NODE.get(), VSBlocks.STOCK_CABLE.get());

        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.STORAGE_LINK.get())
                // 26.2 made copper a weathering collection, so the recipe has to name the unoxidised block.
                .requires(Items.COPPER_BLOCK.weathering().unaffected())
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.IRON_INGOT)
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.NETWORK_HUB.get())
                .requires(Items.IRON_BLOCK)
                .requires(VSItems.STORAGE_CHIP.get(), 2)
                .requires(Items.REDSTONE_BLOCK)
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        // §11 — the manual is a book and a chip: you write it the moment you have something to read about.
        this.shapeless(RecipeCategory.MISC, VSItems.STORAGE_MANUAL.get())
                .requires(Items.BOOK)
                .requires(VSItems.STORAGE_CHIP.get())
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        // §4.7 — the nodes. A chip, a hopper and a dropper: the recipe says what each one does before you have
        // read a tooltip, and none of them is gated behind anything the hub was not already gated behind.
        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.IMPORT_NODE.get())
                .requires(Items.HOPPER)
                .requires(VSItems.STORAGE_CHIP.get())
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.EXPORT_NODE.get())
                .requires(Items.DROPPER)
                .requires(VSItems.STORAGE_CHIP.get())
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        // The Stock Node is the one that has to decide "how much", so it costs a comparator on top.
        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.STOCK_NODE.get())
                .requires(Items.DROPPER)
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.COMPARATOR)
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        // §4.7 — a template you make several of, so it comes out four at a time and costs paper.
        this.shapeless(RecipeCategory.MISC, VSItems.CONFIG_CARD.get(), 4)
                .requires(Items.PAPER, 4)
                .requires(VSItems.STORAGE_CHIP.get())
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.terminal();
        // §4.6, §12 — the bench: a Crafting Terminal, an iron block and two chips. The one recipe in the mod
        // that consumes another of our blocks and does not carry its wood variant forward, because the bench is
        // metal and has no frame material of its own.
        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.ARTISAN_BENCH.get())
                .requires(VSBlocks.CRAFTING_TERMINAL.get())
                .requires(Items.IRON_BLOCK)
                .requires(VSItems.STORAGE_CHIP.get(), 2)
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        // §12 — one upgrade each: chip + book / lapis / redstone block / chest / iron block.
        this.upgrade(vstorage.crafting.CraftingUpgrade.SUB_RECIPE, Items.BOOK);
        this.upgrade(vstorage.crafting.CraftingUpgrade.SUBSTITUTION, Items.LAPIS_LAZULI);
        this.upgrade(vstorage.crafting.CraftingUpgrade.SPEED, Items.REDSTONE_BLOCK);
        this.upgrade(vstorage.crafting.CraftingUpgrade.BULK, Items.CHEST);
        this.upgrade(vstorage.crafting.CraftingUpgrade.WORKSTATION, Items.IRON_BLOCK);

        // §4.14, §12 — the Salvage Bench: iron block + grindstone + chip + 2 iron ingots. Conditional on the
        // server config, because §4.14 asks for "enabled = false" to take the recipe away as well as make the
        // block inert; a craftable block that opens nothing would be worse than no block.
        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.SALVAGE_BENCH.get())
                .requires(Items.IRON_BLOCK)
                .requires(Items.GRINDSTONE)
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.IRON_INGOT, 2)
                .unlockedBy("has_grindstone", this.has(Items.GRINDSTONE))
                .save(this.output.withConditions(SalvageEnabledCondition.INSTANCE));

        // §4.15 — the vanilla tier chain, as data. Nine files that say "a netherite tool is a diamond tool plus
        // an ingot", which is what the smithing recipe already says; writing it out as an uncraft chain is what
        // makes the Uncraft tab work with no third-party mod installed, and is the worked example a pack author
        // copies for their own gear.
        NETHERITE_CHAIN.forEach(this::netheriteChain);

        // §4.10, §12 — the Tool Link. §12's row reads "iron block + amethyst block + chip + the station's own
        // material", and the last term cannot be charged: the Tool Link is one item that adopts whichever
        // neighbour has a screen, so there is no station at crafting time to take a material from. Charging a
        // furnace's cobblestone for a link that might end up beside an anvil would be a worse rule than
        // dropping the term, and fifteen station-specific blocks would be fifteen blocks to place wrongly.
        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.TOOL_LINK.get())
                .requires(Items.IRON_BLOCK)
                .requires(Items.AMETHYST_BLOCK)
                .requires(VSItems.STORAGE_CHIP.get())
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        // §4.11, §12 — the three wireless tiers, priced in build cost rather than in energy. The Resonator is
        // cheap because covering a base is a matter of placing a few; the uplink costs a diamond block and,
        // far more to the point, the 164-block beacon it has to stand beside; the anchor costs echo shards,
        // which are the one vanilla material you cannot farm.
        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.RESONATOR.get())
                .requires(Items.AMETHYST_BLOCK)
                .requires(Items.COPPER_INGOT, 4)
                .requires(VSItems.STORAGE_CHIP.get())
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.BEACON_UPLINK.get())
                .requires(VSBlocks.RESONATOR.get())
                .requires(Items.DIAMOND_BLOCK)
                .requires(Items.AMETHYST_BLOCK, 2)
                .unlockedBy("has_resonator", this.has(VSBlocks.RESONATOR.get()))
                .save(this.output);

        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.ECHO_ANCHOR.get())
                .requires(Items.ECHO_SHARD, 4)
                .requires(Items.AMETHYST_BLOCK)
                .requires(VSItems.STORAGE_CHIP.get())
                .unlockedBy("has_echo_shard", this.has(Items.ECHO_SHARD))
                .save(this.output);

        // §4.12 — a terminal you carry. One recipe rather than fifteen: the item has no frame material to
        // inherit, so which terminal you dismantled into it does not matter and should not be fifteen files.
        this.shapeless(RecipeCategory.TOOLS, VSItems.WIRELESS_TERMINAL.get())
                .requires(VSBlocks.STORAGE_TERMINAL.get())
                .requires(Items.ENDER_PEARL)
                .requires(Items.AMETHYST_BLOCK)
                .unlockedBy("has_terminal", this.has(VSBlocks.STORAGE_TERMINAL.get()))
                .save(this.output);

        // §4.12 — the crafting variant, made from the plain one rather than from a second terminal: it is the
        // same item with a grid, so the recipe should read as an upgrade and not as a parallel branch.
        this.shapeless(RecipeCategory.TOOLS, VSItems.WIRELESS_CRAFTING_TERMINAL.get())
                .requires(VSItems.WIRELESS_TERMINAL.get())
                .requires(Items.CRAFTING_TABLE)
                .unlockedBy("has_wireless_terminal", this.has(VSItems.WIRELESS_TERMINAL.get()))
                .save(this.output);

        // §9.1, §12 — the Backpack Terminal Upgrade: Sophisticated's own upgrade base, a Storage Chip and an
        // amethyst shard. Conditional on Sophisticated Core, because without it the item is inert by
        // construction (see VSItems) and a craftable inert item is a trap rather than a feature.
        this.shapeless(RecipeCategory.TOOLS, VSItems.BACKPACK_TERMINAL_UPGRADE.get())
                .requires(vstorage.registry.VSTags.Items.UPGRADE_BASE)
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(Items.AMETHYST_SHARD)
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output.withConditions(
                        new net.neoforged.neoforge.common.conditions.ModLoadedCondition("sophisticatedcore")));

        this.craftingTerminal();
        this.armoryRack();
        this.backpackDock();
        this.monitor();
    }

    /**
     * One terminal recipe per frame material, its result carrying the matching wood variant so that building a
     * cherry terminal is a matter of using cherry planks rather than of configuring anything afterwards.
     */
    private void terminal() {
        this.shaped(RecipeCategory.REDSTONE, VSBlocks.STORAGE_TERMINAL.get())
                .define('F', FRAME)
                .define('C', Items.CHEST)
                .define('K', VSItems.STORAGE_CHIP.get())
                .pattern("FCF")
                .pattern("FKF")
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);
    }

    /**
     * One Artisan Bench upgrade (§4.6, §12): a Storage Chip and the one item that says what it does.
     *
     * <p>A book for depth, lapis for choosing, a redstone block for speed, a chest for bulk, an iron block for
     * machinery. Each is legible before you have read the tooltip, which is the whole reason for the mapping.
     */
    private void upgrade(vstorage.crafting.CraftingUpgrade upgrade, ItemLike marker) {
        this.shapeless(RecipeCategory.MISC, VSItems.upgrade(upgrade).get())
                .requires(VSItems.STORAGE_CHIP.get())
                .requires(marker)
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);
    }

    /**
     * One Crafting Terminal per frame material (§4.5, §12).
     *
     * <p>§12 sketches this as "Storage Terminal + crafting table". It is that plus <b>one piece of the frame
     * material</b>, and the extra item is doing real work: a vanilla shapeless ingredient matches an item, not
     * its components, so a recipe with only a terminal in it cannot tell a cherry terminal from an oak one and
     * would have to pick a variant for you. Naming the material is the same rule the terminal's own recipe
     * already uses — "variant follows the wood used" — so the answer is predictable rather than arbitrary.
     */
    private void craftingTerminal() {
        this.shapeless(RecipeCategory.REDSTONE, VSBlocks.CRAFTING_TERMINAL.get())
                .requires(VSBlocks.STORAGE_TERMINAL.get())
                .requires(Items.CRAFTING_TABLE)
                .unlockedBy("has_terminal", this.has(VSBlocks.STORAGE_TERMINAL.get()))
                .save(this.output);
    }

    /**
     * The Armory Rack (§4.13).
     *
     * <p>Iron nuggets rather than ingots, and no Storage Chip: a rack is furniture, not network hardware. It
     * works as a plain gear cabinet with no network at all, and pricing it as if it were part of the network
     * would make players postpone the one block that fixes their tool problem.
     */
    private void armoryRack() {
        this.shaped(RecipeCategory.DECORATIONS, VSBlocks.ARMORY_RACK.get())
                .define('F', FRAME)
                .define('N', Items.IRON_NUGGET)
                .define('C', Items.CHEST)
                .pattern("FNF")
                .pattern("NCN")
                .pattern("FNF")
                .unlockedBy("has_chest", this.has(Items.CHEST))
                .save(this.output);
    }

    /**
     * The Backpack Dock (§4.9, §12).
     *
     * <p>What the model is made of, in the house grid (docs/BALANCE-SHEET.md): copper at the corners for the
     * frame, leather either side for the lining the pack sits in, and <b>iron in the centre</b> — the slot that
     * names what a block is — because the dock is its iron connector, the hopper head in the middle of the tray
     * that reaches into the pack. The chip is what puts it on the network; unlike the rack, a dock with no network
     * is a shelf with one backpack on it, so the chip is honestly part of the price.
     *
     * <p>It was leather, planks and a chest until the user repriced it on the balance sheet. The chest was the
     * weaker reading of the same idea — "a way to reach into a bag" — and it priced a one-item block like a
     * container; the planks matched nothing on the model, which has not been wood since it was redrawn.
     */
    private void backpackDock() {
        this.shaped(RecipeCategory.DECORATIONS, VSBlocks.BACKPACK_DOCK.get())
                .define('C', Items.COPPER_INGOT)
                .define('L', Items.LEATHER)
                .define('I', Items.IRON_INGOT)
                .define('K', VSItems.STORAGE_CHIP.get())
                .pattern("CLC")
                .pattern("LIL")
                .pattern("CKC")
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);
    }

    /**
     * The Storage Monitor (§4.8).
     *
     * <p>Cheap on purpose: a monitor is a label, and a label you hesitate to build is a label you do not build.
     * The chip is what puts it on the network; the glass pane is the face you read.
     */
    private void monitor() {
        this.shaped(RecipeCategory.REDSTONE, VSBlocks.STORAGE_MONITOR.get())
                .define('F', FRAME)
                .define('G', Items.GLASS_PANE)
                .define('K', VSItems.STORAGE_CHIP.get())
                .pattern("FGF")
                .pattern("FKF")
                .unlockedBy("has_chip", this.has(VSItems.STORAGE_CHIP.get()))
                .save(this.output);
    }

    /**
     * One {@code vstorage:uncraft} file (§4.15).
     *
     * <p>Filed under {@code uncraft/} so the chains are obviously a set a pack author can delete wholesale, and
     * conditional on the same config switch as the bench: chains for a feature that is off would be dead data.
     *
     * <p>Every chain carries {@link #BLOCKING_COMPONENTS}, which is §4.15's "contents and upgrades are never
     * destroyed" written as data rather than as code. See {@link UncraftRecipe} for why it has to be data.
     */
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
