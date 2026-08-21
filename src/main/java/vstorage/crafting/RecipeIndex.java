package vstorage.crafting;

import java.util.List;

/**
 * "How could I make this?" — the planner's one question about recipes (OVERVIEW §4.6).
 *
 * <p>An interface rather than a class because the planner must not know what a recipe is. The game side answers
 * it from the level's recipe manager; a test answers it from a map, which is the only way the tree algorithm —
 * the part that can actually be wrong — is testable at all.
 */
public interface RecipeIndex {
    /** Every way to make {@code itemKey}, or an empty list if there is none. */
    List<RecipeOption> optionsFor(int itemKey);
}
