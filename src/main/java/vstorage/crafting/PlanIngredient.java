package vstorage.crafting;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

/**
 * One slot's worth of a recipe, as the planner sees it (OVERVIEW §4.6).
 *
 * <p>An ingredient is a <em>choice</em> plus a count: "any log, three of them". The alternatives are item keys
 * in whatever numbering the caller uses — the game side passes item registry ids, and a test passes 1, 2, 3 —
 * which is what keeps the planner itself free of Minecraft.
 *
 * @param alternatives the items that would satisfy this ingredient, in no particular order
 * @param count        how many are needed per craft
 */
public record PlanIngredient(IntList alternatives, int count) {
    public PlanIngredient {
        alternatives = new IntArrayList(alternatives);
        count = Math.max(1, count);
    }

    /** The single-item case, which is most of them. */
    public static PlanIngredient of(int itemKey, int count) {
        return new PlanIngredient(IntList.of(itemKey), count);
    }
}
