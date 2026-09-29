package vstorage.crafting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * How a recipe grid collapses into planner ingredients (OVERVIEW §4.6).
 *
 * <p>The inputs here are shaped the way 26.2's {@code PlacementInfo} really is — one entry per non-empty slot —
 * because that is the shape the index was wrong about. See {@link RecipeShape}.
 */
class RecipeShapeTest {
    private static final int OAK_PLANKS = 1;
    private static final int BIRCH_PLANKS = 2;
    private static final int COAL = 3;
    private static final int CHARCOAL = 4;
    private static final int STICK = 5;
    private static final int IRON = 6;

    private static final IntList PLANKS = IntList.of(OAK_PLANKS, BIRCH_PLANKS);

    /** A placement the way {@code createFromOptionals} builds it: each present slot gets the next index. */
    private static RecipeShape shaped(IntList... grid) {
        List<IntList> perSlot = new ArrayList<>();
        int[] slots = new int[grid.length];
        for (int cell = 0; cell < grid.length; cell++) {
            if (grid[cell] == null) {
                slots[cell] = -1;
            } else {
                slots[cell] = perSlot.size();
                perSlot.add(grid[cell]);
            }
        }
        return RecipeShape.of(perSlot, IntList.of(slots));
    }

    @Test
    @DisplayName("a chest is eight planks, not eight ingredients of one plank")
    void aChestIsOneIngredient() {
        RecipeShape chest = shaped(
                PLANKS, PLANKS, PLANKS,
                PLANKS, null, PLANKS,
                PLANKS, PLANKS, PLANKS);

        assertEquals(1, chest.ingredients().size());
        assertEquals(8, chest.ingredients().get(0).count());
        assertEquals(PLANKS, chest.ingredients().get(0).alternatives());
        for (int placement = 0; placement < 8; placement++) {
            assertEquals(0, chest.ingredientFor(placement), "every plank slot is the one ingredient");
        }
    }

    @Test
    @DisplayName("different choices stay apart, in the order the grid first names them")
    void differentChoicesStayApart() {
        IntList fuel = IntList.of(COAL, CHARCOAL);
        IntList stick = IntList.of(STICK);
        RecipeShape torch = shaped(fuel, stick);

        assertEquals(2, torch.ingredients().size());
        assertEquals(fuel, torch.ingredients().get(0).alternatives());
        assertEquals(1, torch.ingredients().get(0).count());
        assertEquals(stick, torch.ingredients().get(1).alternatives());
        assertEquals(1, torch.ingredients().get(1).count());
        assertEquals(0, torch.ingredientFor(0));
        assertEquals(1, torch.ingredientFor(1));
    }

    @Test
    @DisplayName("a pickaxe is three iron and two sticks, whatever the slots in between")
    void aPickaxeCountsBothIngredients() {
        IntList iron = IntList.of(IRON);
        IntList stick = IntList.of(STICK);
        RecipeShape pickaxe = shaped(
                iron, iron, iron,
                null, stick, null,
                null, stick, null);

        assertEquals(2, pickaxe.ingredients().size());
        assertEquals(3, pickaxe.ingredients().get(0).count());
        assertEquals(2, pickaxe.ingredients().get(1).count());
        // Placements 0-2 are the iron, 3-4 the sticks: the empty cells never got a placement index.
        assertEquals(IntList.of(0, 0, 0, 1, 1), pickaxe.ingredientOf());
    }

    @Test
    @DisplayName("a shapeless recipe that spells one ingredient out twice is still one ingredient")
    void separateButEqualListsMerge() {
        // Two different list objects with the same contents — what two separate Ingredient entries in a
        // shapeless recipe's JSON become.
        RecipeShape shapeless = RecipeShape.of(
                List.of(IntList.of(OAK_PLANKS, BIRCH_PLANKS), IntList.of(OAK_PLANKS, BIRCH_PLANKS)),
                IntList.of(0, 1));

        assertEquals(1, shapeless.ingredients().size());
        assertEquals(2, shapeless.ingredients().get(0).count());
    }

    @Test
    @DisplayName("an overlapping but different choice is not merged")
    void overlappingChoicesStayApart() {
        RecipeShape mixed = RecipeShape.of(
                List.of(IntList.of(OAK_PLANKS, BIRCH_PLANKS), IntList.of(OAK_PLANKS)), IntList.of(0, 1));

        assertEquals(2, mixed.ingredients().size());
    }

    @Test
    @DisplayName("a slot nothing satisfies makes the whole recipe unplannable")
    void anUnsatisfiableSlotIsUnplannable() {
        RecipeShape broken = shaped(IntList.of(IRON), IntList.of());

        assertSame(RecipeShape.UNPLANNABLE, broken);
        assertEquals(RecipeShape.NONE, broken.ingredientFor(0));
    }

    @Test
    @DisplayName("a placement entry no slot points at gets no ingredient, and does not block the recipe")
    void anUnusedPlacementIsIgnored() {
        RecipeShape shape = RecipeShape.of(List.of(IntList.of(IRON), IntList.of()), IntList.of(0, -1));

        assertEquals(1, shape.ingredients().size());
        assertEquals(0, shape.ingredientFor(0));
        assertEquals(RecipeShape.NONE, shape.ingredientFor(1));
        assertEquals(RecipeShape.NONE, shape.ingredientFor(7), "out of range is not an ingredient either");
    }

    @Test
    @DisplayName("an empty grid is unplannable")
    void anEmptyGridIsUnplannable() {
        assertSame(RecipeShape.UNPLANNABLE, RecipeShape.of(List.of(), IntList.of()));
        assertSame(RecipeShape.UNPLANNABLE, RecipeShape.of(List.of(IntList.of(IRON)), IntList.of(-1)));
    }
}
