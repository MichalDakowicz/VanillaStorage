package vstorage.crafting;

import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * The one safe way to ask an {@link Ingredient} which items satisfy it.
 *
 * <p><b>{@code Ingredient#getValues()} throws.</b> On 26.2 it is a plain accessor for the ingredient's
 * {@code HolderSet} and its first line is
 * {@code if (isCustom()) throw new IllegalStateException("Cannot retrieve values from custom ingredient!")} — a
 * custom ingredient (NeoForge's {@code ICustomIngredient}: Sophisticated's upgrade recipes, anything
 * component-sensitive, anything a pack author wrote) has no {@code HolderSet} to hand back. So a single modded
 * recipe in the loaded set is enough to make every walk of the recipe list throw, which is exactly what happened:
 * opening the Salvage Bench with an ordinary iron pickaxe in the network crashed the server, because the bench
 * asks "what did this cost to craft" and that builds the recipe index over <em>every</em> loaded recipe.
 *
 * <p>{@code items()} is the accessor that answers for both kinds — it resolves a custom ingredient through
 * {@code ICustomIngredient#items()} and caches the result on the ingredient. It carries {@code @Deprecated},
 * which is why the mod reached for {@code getValues()} in the first place; the deprecation is advice to prefer
 * {@code test(ItemStack)} where a predicate will do, and it is not advice that applies to the question this mod
 * asks. Every caller here needs a <em>list of candidates</em> — which items could satisfy this slot, what did
 * this recipe cost — and there is no non-deprecated accessor for that.
 *
 * <p>A caller that needs to know whether a specific stack is accepted must still use {@code test} rather than
 * checking membership of this list: a not-simple custom ingredient may accept only some stacks of an item it
 * lists. Nothing in the mod does that today, and this note is here so nothing starts by accident.
 */
public final class Ingredients {
    private Ingredients() {}

    /**
     * Every item that could satisfy {@code ingredient}, in the ingredient's own order.
     *
     * <p>Empty for an empty ingredient, and empty rather than throwing for anything else that will not describe
     * itself — the callers all treat "no candidates" as "this recipe cannot be planned", which is the right
     * answer for a recipe the mod cannot read.
     */
    @SuppressWarnings("deprecation") // items() is the only accessor that answers for a custom ingredient.
    public static List<Holder<Item>> itemsOf(Ingredient ingredient) {
        return ingredient.items().toList();
    }
}
