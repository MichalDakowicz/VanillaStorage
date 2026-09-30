package vstorage.crafting;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import org.jspecify.annotations.Nullable;

/**
 * The bridge between the planner and the game's recipes (OVERVIEW §4.6).
 *
 * <p>{@link CraftingPlanner} knows nothing about Minecraft, so something has to turn crafting-table recipes
 * and supported workstation recipes into {@link RecipeOption}s keyed by item registry id. That is this, built <b>once per
 * recipe reload</b> rather than per request: "every way to make this item" is a question about the whole recipe
 * set, and answering it by scanning all of them each time a player opened a planner would be exactly the kind of
 * per-action full scan §10 is written against.
 *
 * <p>The cache is keyed on the identity of the server's recipe collection. A {@code /reload} builds a whole new
 * recipe map, so the collection is a different object and the index rebuilds; nothing else can change it. That
 * is cheaper and more reliable than listening for a reload event and hoping the ordering works out.
 *
 * <p>Two deliberate exclusions. <b>Special recipes are skipped</b> — armour dyeing, firework assembly, map
 * cloning: their output is a function of their input, so "what does this recipe make" has no answer outside a
 * grid, and a planner that guessed would plan to craft the wrong thing. <b>Recipes whose result is empty are
 * skipped</b> for the same reason.
 *
 * <p><b>A recipe's result is read by handing it a plausible grid, and never by handing it an empty one.</b> This
 * is the single most expensive lesson of the third test round. The build used to ask
 * {@code recipe.assemble(CraftingInput.EMPTY)}, which is a grid of width zero holding no items — and 26.2's
 * {@code ImbueRecipe} answers that question with
 *
 * <pre>ItemStack source = input.getItem(1, 1);   // List.of().get(1 + 1 * 0)</pre>
 *
 * <p>an {@code IndexOutOfBoundsException}. {@code ImbueRecipe} is a {@code NormalCraftingRecipe}, so
 * {@code isSpecial()} does not exclude it, and it ships in vanilla. The exception came out of this build, out of
 * the craft-query packet handler, and out of every crafting job's tick — which is why the planner sat on
 * "Working it out…" for ever and the whole of §4.6 was unreachable on every world. One line, one unlucky
 * probe, an entire feature.
 *
 * <p>So the probe grid is now built from the recipe's own {@link PlacementInfo}: the first item of each
 * ingredient, in the slots the recipe puts them in. Every recipe that can be crafted at all can answer that.
 * And the call is wrapped, because a recipe is free to want something we did not think to give it —
 * {@code SalvageIndex} learned the same lesson about smithing recipes and got it right first. <b>Skipping one
 * recipe costs the planner one path; letting one throw costs the server the whole feature.</b>
 */
public final class VanillaRecipeIndex implements RecipeIndex {
    /**
     * The most alternatives one ingredient contributes.
     *
     * <p>A tag ingredient can name a lot of items, and the planner tries alternatives in order of stock — which
     * means the cost of a wide ingredient is paid on every resolution. Sixteen covers every vanilla tag that
     * appears in a crafting recipe with room to spare; past that, the extra items are ones the player is not
     * choosing between anyway.
     */
    private static final int MAX_ALTERNATIVES = 16;

    private static @Nullable Collection<RecipeHolder<?>> cachedSource;
    private static @Nullable VanillaRecipeIndex cached;

    private final Int2ObjectMap<List<RecipeOption>> byOutput;
    private final Int2ObjectMap<RecipeHolder<?>> byOption;

    /**
     * How each option's grid collapsed, so a job can put a step's chosen items back into the right slots.
     *
     * <p>A step carries one item per <em>planner</em> ingredient, and the grid is laid out by <em>placement</em>
     * ingredient, one per slot. The two lists used to be the same length and the runner indexed one with the
     * other; now that slots wanting the same thing share an ingredient, this is the translation.
     */
    private final Int2ObjectMap<RecipeShape> shapes;

    private final Int2IntMap outputOf;

    /**
     * Recipe identifier to option id, both ways.
     *
     * <p>The identifier is the only stable name a recipe has, so it is what a saved preference and a chip on the
     * wire use (see {@link CraftPreferences}); the integer is what the planner is fast with. This is the one
     * place the two meet.
     */
    private final java.util.Map<Identifier, Integer> byRecipeId;

    private VanillaRecipeIndex(
            Int2ObjectMap<List<RecipeOption>> byOutput,
            Int2ObjectMap<RecipeHolder<?>> byOption,
            Int2ObjectMap<RecipeShape> shapes,
            Int2IntMap outputOf,
            java.util.Map<Identifier, Integer> byRecipeId) {
        this.byOutput = byOutput;
        this.byOption = byOption;
        this.shapes = shapes;
        this.outputOf = outputOf;
        this.byRecipeId = byRecipeId;
    }

    /** The index for this server's current recipes, building it if the recipes have changed. */
    public static VanillaRecipeIndex of(ServerLevel level) {
        Collection<RecipeHolder<?>> source = level.recipeAccess().getRecipes();
        VanillaRecipeIndex existing = cached;
        if (existing != null && cachedSource == source) {
            return existing;
        }

        VanillaRecipeIndex built = build(source);
        cachedSource = source;
        cached = built;
        return built;
    }

    /** Drops the cache. For a server shutting down, so a single-player world does not carry it to the next. */
    public static void clear() {
        cachedSource = null;
        cached = null;
    }

    private static VanillaRecipeIndex build(Collection<RecipeHolder<?>> recipes) {
        Int2ObjectMap<List<RecipeOption>> byOutput = new Int2ObjectOpenHashMap<>();
        Int2ObjectMap<RecipeHolder<?>> byOption = new Int2ObjectOpenHashMap<>();
        Int2ObjectMap<RecipeShape> shapes = new Int2ObjectOpenHashMap<>();
        Int2IntMap outputOf = new Int2IntOpenHashMap();
        java.util.Map<Identifier, Integer> byRecipeId = new java.util.HashMap<>();
        int nextOptionId = 0;

        for (RecipeHolder<?> holder : recipes) {
            Recipe<?> recipe = holder.value();
            if (recipe.isSpecial() || (!(recipe instanceof CraftingRecipe)
                    && WorkstationRecipes.blockFor(recipe) == null)) {
                continue;
            }

            RecipeShape shape = shapeOf(recipe);
            List<PlanIngredient> ingredients = shape.ingredients();
            if (ingredients.isEmpty()) {
                continue;
            }

            ItemStack result = probeResult(recipe);
            if (result.isEmpty()) {
                continue;
            }

            int optionId = nextOptionId++;
            int outputKey = keyOf(result.getItem());
            byOutput
                    .computeIfAbsent(outputKey, key -> new ArrayList<>())
                    .add(new RecipeOption(
                            optionId,
                            result.getCount(),
                            labelOf(ingredients, outputKey),
                            ingredients));

            byOption.put(optionId, holder);
            shapes.put(optionId, shape);
            outputOf.put(optionId, outputKey);
            byRecipeId.put(holder.id().identifier(), optionId);
        }

        return new VanillaRecipeIndex(byOutput, byOption, shapes, outputOf, byRecipeId);
    }

    /**
     * What a recipe makes, worked out by giving it a grid it could actually have been crafted from.
     *
     * <p>See the class comment: the empty grid is not a valid question, and the answer to asking it anyway was an
     * exception that took the whole planner down with it. The grid here is the recipe's own placement with the
     * first item of each ingredient in it — which of several items satisfies an ingredient does not matter,
     * only what the recipe turns it into.
     *
     * @return the result, or {@link ItemStack#EMPTY} when the recipe will not say
     */
    private static ItemStack probeResult(Recipe<?> recipe) {
        PlacementInfo placement = recipe.placementInfo();
        IntList slots = placement.slotsToIngredientIndex();
        List<Ingredient> distinct = placement.ingredients();

        int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
        int height = recipe instanceof ShapedRecipe shaped
                ? shaped.getHeight()
                : Math.max(1, (slots.size() + width - 1) / width);

        List<ItemStack> grid = new ArrayList<>(Math.max(slots.size(), width * height));
        for (int cell = 0; cell < Math.max(slots.size(), width * height); cell++) {
            grid.add(ItemStack.EMPTY);
        }

        boolean placed = false;
        for (int slot = 0; slot < slots.size() && slot < grid.size(); slot++) {
            int index = slots.getInt(slot);
            if (index == PlacementInfo.EMPTY_SLOT || index < 0 || index >= distinct.size()) {
                continue;
            }
            Item first = firstItemOf(distinct.get(index));
            if (first != null) {
                grid.set(slot, new ItemStack(first));
                placed = true;
            }
        }
        if (!placed) {
            return ItemStack.EMPTY;
        }

        try {
            if (recipe instanceof CraftingRecipe crafting) {
                return crafting.assemble(CraftingInput.of(width, height, grid));
            }
            if (recipe instanceof SingleItemRecipe single) {
                return single.assemble(new SingleRecipeInput(grid.getFirst()));
            }
            if (recipe instanceof SmithingTransformRecipe smithing) {
                return smithing.assemble(new SmithingRecipeInput(grid.get(0), grid.get(1), grid.get(2)));
            }
            return ItemStack.EMPTY;
        } catch (RuntimeException probeFailed) {
            // A recipe that will not describe itself outside a real crafting table is exactly what the class
            // comment says is excluded. Skipping it loses one path; letting it out of here loses everything.
            return ItemStack.EMPTY;
        }
    }

    /** The first item that satisfies an ingredient, for the probe grid. */
    private static @Nullable Item firstItemOf(Ingredient ingredient) {
        // Ingredients.itemsOf, never getValues(): a custom ingredient throws from that accessor, and one modded
        // recipe in the loaded set would take the whole index with it. See Ingredients.
        for (Holder<Item> holder : Ingredients.itemsOf(ingredient)) {
            return holder.value();
        }
        return null;
    }

    /**
     * A recipe's ingredients, collapsed to "this choice, this many times".
     *
     * <p>This comment used to say that {@link PlacementInfo} lists each distinct ingredient once, and the code
     * counted slots on that belief. It lists one per slot, so every count was one and a chest was eight
     * one-plank ingredients that each crafted a log of their own. The collapse is now {@link RecipeShape}'s job,
     * which says why at length and is tested without a recipe; all that is left here is reading the game.
     */
    private static RecipeShape shapeOf(Recipe<?> recipe) {
        PlacementInfo placement = recipe.placementInfo();
        if (placement.isImpossibleToPlace()) {
            return RecipeShape.UNPLANNABLE;
        }

        List<Ingredient> perSlot = placement.ingredients();
        List<IntList> alternatives = new ArrayList<>(perSlot.size());
        for (Ingredient ingredient : perSlot) {
            alternatives.add(alternativesOf(ingredient));
        }
        return RecipeShape.of(alternatives, placement.slotsToIngredientIndex());
    }

    private static IntList alternativesOf(Ingredient ingredient) {
        IntArrayList items = new IntArrayList();
        // Ingredients.itemsOf, never getValues() — see Ingredients. This is the line the Salvage Bench crashed
        // on: it walks every loaded recipe, so it meets every mod's custom ingredients.
        for (Holder<Item> holder : Ingredients.itemsOf(ingredient)) {
            items.add(keyOf(holder.value()));
            if (items.size() >= MAX_ALTERNATIVES) {
                break;
            }
        }
        return items;
    }

    /**
     * The item an option is named after, for §4.6's chips.
     *
     * <p>The first alternative of the first ingredient: for "planks from oak log" that is the oak log, which is
     * exactly what distinguishes it from "planks from birch log". Falls back to the output when a recipe somehow
     * has nothing to be named after.
     */
    private static int labelOf(List<PlanIngredient> ingredients, int outputKey) {
        for (PlanIngredient ingredient : ingredients) {
            if (!ingredient.alternatives().isEmpty()) {
                return ingredient.alternatives().getInt(0);
            }
        }
        return outputKey;
    }

    // ---------------------------------------------------------------- queries

    @Override
    public List<RecipeOption> optionsFor(int itemKey) {
        // Salvage also reads this index and must continue to reverse crafting-table recipes only (§4.14).
        return this.allOptionsFor(itemKey).stream()
                .filter(option -> this.recipeFor(option.optionId()) != null).toList();
    }

    /** All indexed paths; the planner must use {@link #onNetwork} to apply the workstation gates. */
    public List<RecipeOption> allOptionsFor(int itemKey) {
        return this.byOutput.getOrDefault(itemKey, List.of());
    }

    /**
     * A request-local view, not another recipe cache: topology and upgrades can change without a reload.
     * The old index discarded workstation recipes outright, and the Workstation Upgrade was never read by
     * either caller. Keep stable option ids across views, but admit a station path only when both §4.6 gates
     * are open and a loaded Tool Link on this network really adopts the matching workstation.
     */
    public RecipeIndex onNetwork(ServerLevel level, vstorage.network.NetworkGraphData data, int network,
            UpgradeSet upgrades) {
        java.util.Set<net.minecraft.world.level.block.Block> stations =
                upgrades.workstationSteps(vstorage.config.VSConfig.SERVER.allowWorkstationSteps.get())
                        ? WorkstationRecipes.availableOn(level, data, network) : java.util.Set.of();
        return itemKey -> this.allOptionsFor(itemKey).stream().filter(option -> {
            RecipeHolder<?> holder = this.byOption.get(option.optionId());
            return holder != null && (holder.value() instanceof CraftingRecipe
                    || stations.contains(WorkstationRecipes.blockFor(holder.value())));
        }).toList();
    }

    public @Nullable RecipeHolder<?> workstationRecipeFor(int optionId) {
        RecipeHolder<?> holder = this.byOption.get(optionId);
        return holder != null && !(holder.value() instanceof CraftingRecipe) ? holder : null;
    }

    /** The crafting-table recipe behind an option, or null for a workstation option or unknown id. */
    public @Nullable RecipeHolder<CraftingRecipe> recipeFor(int optionId) {
        RecipeHolder<?> holder = this.byOption.get(optionId);
        if (holder == null || !(holder.value() instanceof CraftingRecipe)) {
            return null;
        }
        @SuppressWarnings("unchecked")
        RecipeHolder<CraftingRecipe> crafting = (RecipeHolder<CraftingRecipe>) holder;
        return crafting;
    }

    /**
     * Which of an option's planner ingredients a placement ingredient stands for — the index into a step's
     * chosen items for that grid slot — or {@link RecipeShape#NONE}.
     */
    public int ingredientOf(int optionId, int placement) {
        RecipeShape shape = this.shapes.get(optionId);
        return shape == null ? RecipeShape.NONE : shape.ingredientFor(placement);
    }

    /** What an option produces. */
    public int outputOf(int optionId) {
        return this.outputOf.getOrDefault(optionId, -1);
    }

    /** The option id for a recipe identifier, or {@link PlanNode#NO_OPTION}. */
    public int optionIdOf(Identifier recipeId) {
        Integer found = this.byRecipeId.get(recipeId);
        return found == null ? PlanNode.NO_OPTION : found;
    }

    /** The recipe identifier behind an option, or {@code null}. */
    public @Nullable Identifier recipeIdOf(int optionId) {
        RecipeHolder<?> holder = this.byOption.get(optionId);
        return holder == null ? null : holder.id().identifier();
    }

    /** How many options this index holds, for diagnostics. */
    public int size() {
        return this.byOption.size();
    }

    // ------------------------------------------------------------- item keys

    /** The planner's key for an item: its registry id, which is stable for a session and cheap to compare. */
    public static int keyOf(Item item) {
        return BuiltInRegistries.ITEM.getId(item);
    }

    /** The item a key names, or {@code null} if the key is not one of ours. */
    public static @Nullable Item itemOf(int key) {
        return BuiltInRegistries.ITEM.byId(key);
    }
}
