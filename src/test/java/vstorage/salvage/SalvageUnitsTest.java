package vstorage.salvage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vstorage.crafting.PlanIngredient;
import vstorage.crafting.RecipeIndex;
import vstorage.crafting.RecipeOption;
import vstorage.crafting.RecipeShape;

/** How the Salvage Bench finds a material's nugget from the recipes alone (OVERVIEW §4.14). */
class SalvageUnitsTest {
    private static final int IRON_INGOT = 1;
    private static final int IRON_NUGGET = 2;
    private static final int IRON_BLOCK = 3;
    private static final int STRING = 4;
    private static final int WOOL = 5;
    private static final int OAK_LOG = 6;
    private static final int PLANKS = 7;
    private static final int DIAMOND = 8;
    private static final int DIAMOND_BLOCK = 9;
    private static final int OTHER_NUGGET = 10;

    private static final class Recipes implements RecipeIndex {
        private final Int2ObjectMap<List<RecipeOption>> byOutput = new Int2ObjectOpenHashMap<>();
        private int nextId = 100;

        Recipes add(int output, int outputCount, PlanIngredient... ingredients) {
            return this.add(output, outputCount, List.of(ingredients));
        }

        Recipes add(int output, int outputCount, List<PlanIngredient> ingredients) {
            this.byOutput
                    .computeIfAbsent(output, key -> new ArrayList<>())
                    .add(new RecipeOption(this.nextId++, outputCount, output, ingredients));
            return this;
        }

        @Override
        public List<RecipeOption> optionsFor(int itemKey) {
            return this.byOutput.getOrDefault(itemKey, List.of());
        }
    }

    /** The ingot-from-nuggets recipe the way the game hands it over: nine slots, collapsed by RecipeShape. */
    private static List<PlanIngredient> nineOf(int item) {
        List<IntList> perSlot = new ArrayList<>();
        for (int slot = 0; slot < 9; slot++) {
            perSlot.add(IntList.of(item));
        }
        return RecipeShape.of(perSlot, IntList.of(0, 1, 2, 3, 4, 5, 6, 7, 8)).ingredients();
    }

    /** Vanilla's iron: nuggets, ingot and block, each crafting both ways. */
    private static Recipes iron() {
        return new Recipes()
                .add(IRON_INGOT, 1, nineOf(IRON_NUGGET))
                .add(IRON_NUGGET, 9, PlanIngredient.of(IRON_INGOT, 1))
                .add(IRON_BLOCK, 1, nineOf(IRON_INGOT))
                .add(IRON_INGOT, 9, PlanIngredient.of(IRON_BLOCK, 1));
    }

    @Test
    @DisplayName("an ingot's part is the nugget it round-trips with, nine to one")
    void anIngotSplitsIntoNuggets() {
        SalvageUnits.Part part = SalvageUnits.partOf(iron(), IRON_INGOT);

        assertTrue(part.divides());
        assertEquals(IRON_NUGGET, part.part());
        assertEquals(9, part.perUnit());
    }

    @Test
    @DisplayName("a block's part is the ingot, and only one step is taken")
    void aBlockSplitsIntoIngots() {
        SalvageUnits.Part part = SalvageUnits.partOf(iron(), IRON_BLOCK);

        assertEquals(IRON_INGOT, part.part());
        assertEquals(9, part.perUnit());
    }

    @Test
    @DisplayName("a nugget has no part of its own")
    void aNuggetIsTheSmallest() {
        SalvageUnits.Part part = SalvageUnits.partOf(iron(), IRON_NUGGET);

        assertFalse(part.divides());
        assertEquals(IRON_NUGGET, part.part());
        assertEquals(1, part.perUnit());
    }

    @Test
    @DisplayName("a one-way compression is not a part: wool does not craft back into string")
    void oneWayIsNotAPart() {
        Recipes recipes = new Recipes().add(WOOL, 1, PlanIngredient.of(STRING, 4));

        assertFalse(SalvageUnits.partOf(recipes, WOOL).divides());
    }

    @Test
    @DisplayName("a one-to-many recipe is not a part: planks are made from a log, not a smaller log")
    void oneToManyIsNotAPart() {
        Recipes recipes = new Recipes().add(PLANKS, 4, PlanIngredient.of(OAK_LOG, 1));

        assertFalse(SalvageUnits.partOf(recipes, PLANKS).divides());
        assertFalse(SalvageUnits.partOf(recipes, OAK_LOG).divides());
    }

    @Test
    @DisplayName("a gem with a block but no nugget has no part")
    void aGemHasNoPart() {
        Recipes recipes = new Recipes()
                .add(DIAMOND_BLOCK, 1, nineOf(DIAMOND))
                .add(DIAMOND, 9, PlanIngredient.of(DIAMOND_BLOCK, 1));

        assertFalse(SalvageUnits.partOf(recipes, DIAMOND).divides(), "a diamond comes back whole or not at all");
        assertEquals(DIAMOND, SalvageUnits.partOf(recipes, DIAMOND_BLOCK).part());
    }

    @Test
    @DisplayName("the counts must agree both ways")
    void mismatchedCountsAreNotAPart() {
        Recipes recipes = new Recipes()
                .add(IRON_INGOT, 1, nineOf(IRON_NUGGET))
                .add(IRON_NUGGET, 4, PlanIngredient.of(IRON_INGOT, 1));

        assertFalse(SalvageUnits.partOf(recipes, IRON_INGOT).divides());
    }

    @Test
    @DisplayName("a compress side that takes any of a tag is not a statement about each of them")
    void aTagCompressIsNotAPart() {
        Recipes recipes = new Recipes()
                .add(IRON_INGOT, 1, new PlanIngredient(IntList.of(IRON_NUGGET, OTHER_NUGGET), 9))
                .add(IRON_NUGGET, 9, PlanIngredient.of(IRON_INGOT, 1));

        assertFalse(SalvageUnits.partOf(recipes, IRON_INGOT).divides());
    }

    @Test
    @DisplayName("a split side may name the material through a tag")
    void aTagSplitStillCounts() {
        Recipes recipes = new Recipes()
                .add(IRON_INGOT, 1, nineOf(IRON_NUGGET))
                .add(IRON_NUGGET, 9, new PlanIngredient(IntList.of(DIAMOND, IRON_INGOT), 1));

        assertEquals(IRON_NUGGET, SalvageUnits.partOf(recipes, IRON_INGOT).part());
    }

    @Test
    @DisplayName("with two candidates the finer one wins")
    void theFinestPartWins() {
        Recipes recipes = new Recipes()
                .add(IRON_INGOT, 1, PlanIngredient.of(OTHER_NUGGET, 4))
                .add(OTHER_NUGGET, 4, PlanIngredient.of(IRON_INGOT, 1))
                .add(IRON_INGOT, 1, nineOf(IRON_NUGGET))
                .add(IRON_NUGGET, 9, PlanIngredient.of(IRON_INGOT, 1));

        assertEquals(IRON_NUGGET, SalvageUnits.partOf(recipes, IRON_INGOT).part());
        assertEquals(9, SalvageUnits.partOf(recipes, IRON_INGOT).perUnit());
    }

    @Test
    @DisplayName("a material with no recipes at all is its own unit")
    void noRecipesIsItsOwnUnit() {
        SalvageUnits.Part part = SalvageUnits.partOf(new Recipes(), STRING);

        assertEquals(STRING, part.part());
        assertEquals(1, part.perUnit());
    }
}
