package vstorage.crafting;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;

/**
 * A recipe's grid, collapsed to the ingredients the planner reasons about (OVERVIEW §4.6).
 *
 * <p><b>Slots that want the same thing are one ingredient with a count.</b> A chest is "planks, eight of them",
 * not eight ingredients that each happen to be planks. The difference is not cosmetic: the planner rounds up to a
 * whole craft <em>per ingredient</em>, so eight separate "one plank" ingredients each paid for a whole log. A
 * chest from logs cost eight logs and left twenty-four planks behind, a furnace's worth of stone was crafted
 * eight times over, and the leftovers grew with every level of the tree — which is what was reported ("crafts way
 * too much if the recipe gives more than one; the leftovers multiply").
 *
 * <p><b>That was a wrong assumption about the game, not about arithmetic.</b> The index used to believe vanilla's
 * {@code PlacementInfo} listed each distinct ingredient once and pointed grid slots at it, and it counted slots
 * accordingly. It does not: both {@code PlacementInfo.create} and {@code createFromOptionals} add one ingredient
 * per non-empty slot and point each slot at its own entry (API-NOTES §51), so every count came out as one. The
 * planner's own tests never saw it, because they build their ingredients by hand with the counts already right.
 * The collapse is done here, where it can be tested without a recipe, rather than trusted to the game.
 *
 * <p>Two slots are the same ingredient when they offer the same alternatives in the same order. That is exact
 * for the ordinary case — every slot keyed by one symbol in a shaped recipe is one {@code Ingredient}, and a
 * tag lists its items in the same order every time — and it stays <b>safe</b> when the alternatives were
 * truncated to the index's cap: whichever item the planner picks is in both lists, so it satisfies every slot
 * that was merged. Comparing the game's {@code Ingredient} objects instead would miss a shapeless recipe that
 * spells the same ingredient out twice, which is two objects for one choice.
 *
 * <p>The price, and it is deliberate: <b>one ingredient is filled from one item</b>. A chest planned as "eight
 * planks" takes eight oak or eight birch, never four of each, because a step carries one chosen item per
 * ingredient (see {@link CraftingSchedule.Step}). That is the rule {@link CraftingPlanner}'s class comment
 * already states for alternatives; the per-slot version only broke it by accident, and paid for the accident
 * with the waste above.
 *
 * @param ingredients  one per distinct choice, in order of first appearance, with how many slots want it
 * @param ingredientOf for each of the recipe's placement ingredients, the index into {@code ingredients} that
 *                     stands for it, or {@link #NONE} for one no slot uses
 */
public record RecipeShape(List<PlanIngredient> ingredients, IntList ingredientOf) {
    /** No planner ingredient: the placement entry is unused, or the index is out of range. */
    public static final int NONE = -1;

    /** A recipe the planner cannot use: nothing is placeable, or some slot wants something nothing satisfies. */
    public static final RecipeShape UNPLANNABLE = new RecipeShape(List.of(), IntList.of());

    public RecipeShape {
        ingredients = List.copyOf(ingredients);
        ingredientOf = new IntArrayList(ingredientOf);
    }

    /**
     * Collapses a recipe's placement into planner ingredients.
     *
     * @param alternatives for each placement ingredient, the items that satisfy it
     * @param slots        for each grid slot, which placement ingredient it holds; negative for an empty slot
     */
    public static RecipeShape of(List<IntList> alternatives, IntList slots) {
        int[] slotCounts = new int[alternatives.size()];
        for (int slot = 0; slot < slots.size(); slot++) {
            int placement = slots.getInt(slot);
            if (placement >= 0 && placement < slotCounts.length) {
                slotCounts[placement]++;
            }
        }

        List<IntList> distinct = new ArrayList<>();
        IntArrayList counts = new IntArrayList();
        IntArrayList ingredientOf = new IntArrayList(alternatives.size());
        for (int placement = 0; placement < alternatives.size(); placement++) {
            if (slotCounts[placement] <= 0) {
                ingredientOf.add(NONE);
                continue;
            }
            IntList choice = alternatives.get(placement);
            if (choice.isEmpty()) {
                // A slot nothing satisfies makes the whole recipe unplannable, and saying so is better than
                // planning a step that can never run.
                return UNPLANNABLE;
            }
            // A linear search, because a crafting grid has at most nine entries: a map would cost more to build
            // than this costs to run.
            int found = distinct.indexOf(choice);
            if (found < 0) {
                found = distinct.size();
                distinct.add(choice);
                counts.add(0);
            }
            counts.set(found, counts.getInt(found) + slotCounts[placement]);
            ingredientOf.add(found);
        }

        if (distinct.isEmpty()) {
            return UNPLANNABLE;
        }
        List<PlanIngredient> ingredients = new ArrayList<>(distinct.size());
        for (int index = 0; index < distinct.size(); index++) {
            ingredients.add(new PlanIngredient(distinct.get(index), counts.getInt(index)));
        }
        return new RecipeShape(ingredients, ingredientOf);
    }

    /** Which planner ingredient a placement ingredient stands for, or {@link #NONE}. */
    public int ingredientFor(int placement) {
        return placement >= 0 && placement < this.ingredientOf.size() ? this.ingredientOf.getInt(placement) : NONE;
    }
}
