package vstorage.crafting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Assigns real resources to recipe ingredients without spending the same item twice (OVERVIEW §9.3).
 *
 * <p>A greedy choice can spend the only oak plank on "any plank" before reaching "oak plank", even with
 * birch available. Augmenting paths move earlier choices aside when necessary. The graph has at most nine
 * ingredients, so this remains bounded by the recipe and available alternatives, not their stack counts.
 */
public final class IngredientAssignment {
    private IngredientAssignment() {}

    /** One resource per ingredient, or null for an unsupplied ingredient. The caller's stock is unchanged. */
    public static <T> List<T> choose(List<List<T>> alternatives, Map<T, Integer> stock) {
        List<T> chosen = new ArrayList<>(Collections.nCopies(alternatives.size(), null));
        Map<T, List<Integer>> owners = new HashMap<>();
        for (int ingredient = 0; ingredient < alternatives.size(); ingredient++) {
            assign(ingredient, alternatives, stock, owners, chosen, new HashSet<>());
        }
        return Collections.unmodifiableList(chosen);
    }

    private static <T> boolean assign(int ingredient, List<List<T>> alternatives, Map<T, Integer> stock,
            Map<T, List<Integer>> owners, List<T> chosen, Set<T> visited) {
        for (T resource : alternatives.get(ingredient)) {
            int available = stock.getOrDefault(resource, 0);
            if (available <= 0 || !visited.add(resource)) continue;
            List<Integer> assigned = owners.computeIfAbsent(resource, ignored -> new ArrayList<>());
            if (assigned.size() < available) {
                assigned.add(ingredient);
                chosen.set(ingredient, resource);
                return true;
            }
            for (int index = 0; index < assigned.size(); index++) {
                if (assign(assigned.get(index), alternatives, stock, owners, chosen, visited)) {
                    assigned.set(index, ingredient);
                    chosen.set(ingredient, resource);
                    return true;
                }
            }
        }
        return false;
    }
}
