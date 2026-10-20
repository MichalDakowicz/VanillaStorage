package vstorage.crafting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

class ShiftCraftingTest {
    @Test void singleClickCountsOutputItemsRatherThanRecipeRuns() {
        assertEquals(16, ShiftCrafting.limit(4, 64, false));
        assertEquals(21, ShiftCrafting.limit(3, 64, false));
        assertEquals(16, ShiftCrafting.limit(1, 16, false));
        assertEquals(1, ShiftCrafting.limit(1, 1, false));
        assertEquals(1, ShiftCrafting.limit(64, 64, false));
    }

    @Test void maximumRemainsBoundedAndInvalidResultsDoNothing() {
        assertEquals(64, ShiftCrafting.limit(4, 64, true));
        assertEquals(64, ShiftCrafting.limit(1, 1, true));
        assertEquals(0, ShiftCrafting.limit(0, 64, true));
        assertEquals(0, ShiftCrafting.limit(1, 0, false));
    }
}
