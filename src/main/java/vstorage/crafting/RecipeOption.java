package vstorage.crafting;

import java.util.List;

/**
 * One way to make one item (OVERVIEW §4.6).
 *
 * <p>Where an item has more than one of these, the planner's tree shows them as the alternative chips of §4.6 —
 * "planks from oak log / birch log / bamboo" — and {@link #labelItem} is what the chip is named after: the
 * option's most characteristic ingredient, so the player is choosing between recognisable things rather than
 * between recipe ids.
 *
 * @param optionId    stable identity for this option, so a player's choice can be remembered
 * @param outputCount how many the recipe yields per craft
 * @param labelItem   the item this option is known by, for the chip
 * @param ingredients what one craft consumes
 */
public record RecipeOption(int optionId, int outputCount, int labelItem, List<PlanIngredient> ingredients) {
    public RecipeOption {
        outputCount = Math.max(1, outputCount);
        ingredients = List.copyOf(ingredients);
    }
}
