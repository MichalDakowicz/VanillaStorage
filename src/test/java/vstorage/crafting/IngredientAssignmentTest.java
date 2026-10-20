package vstorage.crafting;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IngredientAssignmentTest {
    @Test
    void broadIngredientDoesNotStealOnlySpecificItem() {
        assertEquals(List.of("birch", "oak"), IngredientAssignment.choose(
                List.of(List.of("oak", "birch"), List.of("oak")), Map.of("oak", 1, "birch", 1)));
    }

    @Test
    void choicesCanMoveThroughSeveralEarlierIngredients() {
        assertEquals(List.of("birch", "spruce", "oak"), IngredientAssignment.choose(
                List.of(List.of("oak", "birch"), List.of("birch", "spruce"), List.of("oak")),
                Map.of("oak", 1, "birch", 1, "spruce", 1)));
    }

    @Test
    void repeatedIngredientsSpendSeparateItems() {
        var stock = Map.of("iron", 2);
        assertEquals(Arrays.asList("iron", "iron", null), IngredientAssignment.choose(
                List.of(List.of("iron"), List.of("iron"), List.of("iron")), stock));
        assertEquals(2, stock.get("iron"));
    }

    @Test
    void missingIngredientDoesNotPreventLaterMatches() {
        assertEquals(Arrays.asList(null, "iron"), IngredientAssignment.choose(
                List.of(List.of("diamond"), List.of("iron")), Map.of("iron", 1)));
    }

    @Test
    void prefersExistingOrderAndIgnoresEmptyStock() {
        assertEquals(List.of("renamed oak"), IngredientAssignment.choose(
                List.of(List.of("oak", "renamed oak", "birch")),
                Map.of("oak", 0, "renamed oak", 2, "birch", 3)));
    }
}
