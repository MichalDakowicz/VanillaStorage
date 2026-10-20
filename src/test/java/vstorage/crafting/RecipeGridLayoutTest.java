package vstorage.crafting;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecipeGridLayoutTest {
    @Test
    void shapelessThreeAndFourUseTwoByTwoDisplay() {
        assertEquals(3, RecipeGridLayout.displaySlot(2, 0, 0, 3));
        assertEquals(4, RecipeGridLayout.displaySlot(3, 0, 0, 4));
        assertEquals(2, RecipeGridLayout.terminalSlot(2, 3));
    }

    @Test
    void oneIngredientIsCentredInDisplay() {
        assertEquals(4, RecipeGridLayout.displaySlot(0, 0, 0, 1));
        assertEquals(0, RecipeGridLayout.terminalSlot(0, 3));
    }

    @Test
    void narrowAndShortShapedRecipesAreCentredInDisplay() {
        assertEquals(4, RecipeGridLayout.displaySlot(1, 1, 2, 2));
        assertEquals(4, RecipeGridLayout.displaySlot(1, 2, 1, 2));
        assertEquals(8, RecipeGridLayout.displaySlot(5, 3, 2, 6));
        assertEquals(4, RecipeGridLayout.displaySlot(3, 2, 2, 4));
    }

    @Test
    void invalidTerminalPlacementIsRejected() {
        assertEquals(-1, RecipeGridLayout.terminalSlot(9, 3));
        assertEquals(-1, RecipeGridLayout.terminalSlot(0, 0));
        assertEquals(-1, RecipeGridLayout.terminalSlot(-1, 3));
    }
}
