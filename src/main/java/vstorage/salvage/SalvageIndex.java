package vstorage.salvage;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import org.jspecify.annotations.Nullable;

/**
 * Everything the Salvage Bench has to know that is not in a crafting recipe (OVERVIEW §4.14, §4.15).
 *
 * <p>Four questions, and not one of them can be answered from the item in front of you:
 *
 * <ul>
 *   <li><b>What tier is this, and what did the upgrade cost?</b> Nothing on a netherite pickaxe records that it
 *       was ever a diamond one. The smithing recipes do, so the whole smithing set is walked once and turned
 *       into "this item came from that item, plus that ingot".</li>
 *   <li><b>Which item is this trim made of?</b> A {@link TrimMaterial} carries assets and a description, not an
 *       item. The link runs the other way, through the {@code provides_trim_material} component on the item, so
 *       the item registry is scanned once and inverted.</li>
 *   <li><b>Which smithing template made this pattern?</b> Same shape: a {@link TrimPattern} does not name one,
 *       so a trim recipe is probed and the pattern it produces is mapped back to its template.</li>
 *   <li><b>What chains has a datapack defined?</b> The {@code vstorage:uncraft} recipes (§4.15).</li>
 * </ul>
 *
 * <p><b>Built once per recipe reload, exactly like {@link vstorage.crafting.VanillaRecipeIndex}.</b> The cache is
 * keyed on the identity of the server's recipe collection: a {@code /reload} builds a whole new map, so the
 * collection is a different object and this rebuilds. Every question above is a question about the <em>whole</em>
 * recipe set, and answering one by scanning all of them per salvage would be exactly the per-action full scan
 * §10 exists to forbid.
 *
 * <p>The item-registry half is rebuilt with it. That is a pass over a few thousand items' default components,
 * once per reload, and keeping it in step with the recipe cache is worth more than the microseconds of skipping
 * it — a datapack can add an item that provides a trim material.
 */
public final class SalvageIndex {
    /** How far a tier chain is followed before the bench gives up. Deep enough for any real chain. */
    private static final int MAX_TIER_DEPTH = 8;

    private static @Nullable Collection<RecipeHolder<?>> cachedSource;
    private static @Nullable SalvageIndex cached;

    /**
     * "This item was made by upgrading that one, and the upgrade cost this."
     *
     * @param base     the previous tier
     * @param addition the tier material, or {@code null} for a smithing recipe with no addition
     */
    public record TierStep(Item base, @Nullable Item addition) {}

    private final Map<Item, TierStep> tierSteps;
    private final Map<Holder<TrimMaterial>, Item> trimMaterialItems;
    private final Map<Holder<TrimPattern>, Item> trimTemplateItems;
    private final Map<Item, UncraftRecipe> uncraftChains;
    private final List<UncraftRecipe> patternChains;

    private SalvageIndex(
            Map<Item, TierStep> tierSteps,
            Map<Holder<TrimMaterial>, Item> trimMaterialItems,
            Map<Holder<TrimPattern>, Item> trimTemplateItems,
            Map<Item, UncraftRecipe> uncraftChains,
            List<UncraftRecipe> patternChains) {
        this.tierSteps = tierSteps;
        this.trimMaterialItems = trimMaterialItems;
        this.trimTemplateItems = trimTemplateItems;
        this.uncraftChains = uncraftChains;
        this.patternChains = patternChains;
    }

    /** The index for this server's current recipes, building it if the recipes have changed. */
    public static SalvageIndex of(ServerLevel level) {
        Collection<RecipeHolder<?>> source = level.recipeAccess().getRecipes();
        SalvageIndex existing = cached;
        if (existing != null && cachedSource == source) {
            return existing;
        }

        SalvageIndex built = build(source);
        cachedSource = source;
        cached = built;
        return built;
    }

    /** Drops the cache, so a single-player world does not carry it into the next one. */
    public static void clear() {
        cachedSource = null;
        cached = null;
    }

    private static SalvageIndex build(Collection<RecipeHolder<?>> recipes) {
        Map<Item, TierStep> tierSteps = new Object2ObjectOpenHashMap<>();
        Map<Holder<TrimPattern>, Item> templates = new HashMap<>();
        Map<Item, UncraftRecipe> uncraft = new Object2ObjectOpenHashMap<>();
        List<UncraftRecipe> patternChains = new ArrayList<>();

        for (RecipeHolder<?> holder : recipes) {
            if (holder.value() instanceof SmithingRecipe smithing) {
                readSmithing(smithing, tierSteps, templates);
            } else if (holder.value() instanceof UncraftRecipe chain) {
                readChain(chain, uncraft, patternChains);
            }
        }

        return new SalvageIndex(tierSteps, trimMaterials(), templates, uncraft, List.copyOf(patternChains));
    }

    /**
     * One smithing recipe, probed rather than read.
     *
     * <p>{@code SmithingTransformRecipe} keeps its result private and {@code SmithingTrimRecipe} computes one, so
     * the only way to learn what a smithing recipe produces is to hand it a plausible input and look at what
     * comes out. The first item of each ingredient is that input: it does not matter which of several items
     * satisfies an ingredient, only what the recipe turns it into.
     *
     * <p>A result carrying a {@code trim} component is a trim recipe — the item did not change tier, it acquired
     * a pattern — so it teaches us a template rather than a tier step. Anything else whose result is a different
     * item is a tier step.
     */
    private static void readSmithing(
            SmithingRecipe recipe, Map<Item, TierStep> tierSteps, Map<Holder<TrimPattern>, Item> templates) {
        ItemStack template = first(recipe.templateIngredient());
        ItemStack base = first(Optional.of(recipe.baseIngredient()));
        ItemStack addition = first(recipe.additionIngredient());
        if (base.isEmpty()) {
            return;
        }

        SmithingRecipeInput input = new SmithingRecipeInput(template, base, addition);
        ItemStack result;
        try {
            result = recipe.assemble(input);
        } catch (RuntimeException probeFailed) {
            // A custom smithing recipe is free to want something we did not give it. Skipping it costs the bench
            // one tier chain; letting it throw would cost the server the whole index.
            return;
        }
        if (result.isEmpty()) {
            return;
        }

        ArmorTrim trim = result.get(DataComponents.TRIM);
        if (trim != null) {
            if (!template.isEmpty()) {
                templates.putIfAbsent(trim.pattern(), template.getItem());
            }
            return;
        }

        Item resultItem = result.getItem();
        if (resultItem != base.getItem()) {
            tierSteps.putIfAbsent(
                    resultItem, new TierStep(base.getItem(), addition.isEmpty() ? null : addition.getItem()));
        }
    }

    /**
     * One {@code vstorage:uncraft} chain.
     *
     * <p>A chain whose input names concrete items is indexed by those items, which is the one map read the bench
     * does per row. A chain whose input is a custom ingredient cannot be indexed that way, so those go in a short
     * list that is tested linearly. That list is expected to be empty; the vanilla and Sophisticated chains all
     * name items.
     */
    private static void readChain(
            UncraftRecipe chain, Map<Item, UncraftRecipe> byItem, List<UncraftRecipe> patternChains) {
        Ingredient input = chain.input();
        if (input.isCustom()) {
            patternChains.add(chain);
            return;
        }
        boolean any = false;
        // getValues() is safe here and only here: the isCustom() branch above has already returned, so what is
        // left is an ingredient that does have a HolderSet. A custom-input chain is a *pattern* chain — it has to
        // be tested against a stack rather than indexed by item — which is a different answer, not just a
        // different accessor, so this one keeps its guard instead of going through Ingredients.
        for (Holder<Item> holder : input.getValues()) {
            byItem.putIfAbsent(holder.value(), chain);
            any = true;
        }
        if (!any) {
            patternChains.add(chain);
        }
    }

    /** The item registry, inverted: which item provides which trim material. */
    private static Map<Holder<TrimMaterial>, Item> trimMaterials() {
        Map<Holder<TrimMaterial>, Item> materials = new HashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            Holder<TrimMaterial> material = item.components().get(DataComponents.PROVIDES_TRIM_MATERIAL);
            if (material != null) {
                materials.putIfAbsent(material, item);
            }
        }
        return materials;
    }

    private static ItemStack first(Optional<Ingredient> ingredient) {
        if (ingredient.isEmpty()) {
            return ItemStack.EMPTY;
        }
        // Ingredients.itemsOf, never getValues(): the smithing probe runs over every loaded smithing recipe,
        // and a custom ingredient in any one of them would throw. See Ingredients.
        for (Holder<Item> holder : vstorage.crafting.Ingredients.itemsOf(ingredient.get())) {
            return new ItemStack(holder);
        }
        return ItemStack.EMPTY;
    }

    // ---------------------------------------------------------------- queries

    /** The tier step that produced this item, or {@code null} if it was crafted rather than upgraded. */
    public @Nullable TierStep tierStep(Item item) {
        return this.tierSteps.get(item);
    }

    /**
     * The base-tier item under this one, following the chain all the way down.
     *
     * <p>{@link #tierStep} answers one step; this answers "and what was it originally", which is the item whose
     * crafting recipe names the materials a salvage scales. Bounded by {@link #MAX_TIER_DEPTH} rather than
     * trusting the data: a datapack can write a cycle, and a bench that hung on one would take the server with
     * it.
     */
    public Item baseTier(Item item) {
        Item current = item;
        for (int depth = 0; depth < MAX_TIER_DEPTH; depth++) {
            TierStep step = this.tierSteps.get(current);
            if (step == null || step.base() == current) {
                return current;
            }
            current = step.base();
        }
        return current;
    }

    /** The item an armour trim's material is made of, or {@code null} if nothing provides it. */
    public @Nullable Item trimMaterialItem(Holder<TrimMaterial> material) {
        return this.trimMaterialItems.get(material);
    }

    /** The smithing template that applies a pattern, or {@code null} if no loaded recipe does. */
    public @Nullable Item trimTemplateItem(Holder<TrimPattern> pattern) {
        return this.trimTemplateItems.get(pattern);
    }

    /** The uncraft chain for an item, or {@code null} if no datapack defines one (§4.15). */
    public @Nullable UncraftRecipe chainFor(ItemStack stack) {
        UncraftRecipe direct = this.uncraftChains.get(stack.getItem());
        if (direct != null) {
            return direct;
        }
        for (UncraftRecipe chain : this.patternChains) {
            if (chain.input().test(stack)) {
                return chain;
            }
        }
        return null;
    }

    /** Whether any chain at all is loaded, which is what decides whether the Uncraft tab has anything to show. */
    public boolean hasChains() {
        return !this.uncraftChains.isEmpty() || !this.patternChains.isEmpty();
    }
}
