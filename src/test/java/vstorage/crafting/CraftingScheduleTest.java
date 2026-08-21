package vstorage.crafting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntMaps;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Turning a plan into an order of work (OVERVIEW §4.6). */
class CraftingScheduleTest {
    private static final int TORCH = 1;
    private static final int STICK = 2;
    private static final int COAL = 3;
    private static final int PLANKS = 4;
    private static final int OAK_LOG = 5;

    private static final class Recipes implements RecipeIndex {
        private final Int2ObjectMap<List<RecipeOption>> byOutput = new Int2ObjectOpenHashMap<>();
        private int nextId = 100;

        Recipes add(int output, int outputCount, int labelItem, PlanIngredient... ingredients) {
            this.byOutput
                    .computeIfAbsent(output, key -> new ArrayList<>())
                    .add(new RecipeOption(this.nextId++, outputCount, labelItem, List.of(ingredients)));
            return this;
        }

        @Override
        public List<RecipeOption> optionsFor(int itemKey) {
            return this.byOutput.getOrDefault(itemKey, List.of());
        }
    }

    private static Int2IntMap stock(int... pairs) {
        Int2IntMap map = new Int2IntOpenHashMap();
        for (int index = 0; index < pairs.length; index += 2) {
            map.put(pairs[index], pairs[index + 1]);
        }
        return map;
    }

    @Test
    @DisplayName("ingredients are made before the thing that needs them")
    void childrenComeFirst() {
        Recipes recipes = new Recipes()
                .add(TORCH, 4, COAL, PlanIngredient.of(STICK, 1), PlanIngredient.of(COAL, 1))
                .add(STICK, 4, PLANKS, PlanIngredient.of(PLANKS, 2))
                .add(PLANKS, 4, OAK_LOG, PlanIngredient.of(OAK_LOG, 1));

        CraftingPlan plan = CraftingPlanner.plan(
                new CraftingPlanner.Request(TORCH, 4, 6, false),
                recipes,
                stock(COAL, 64, OAK_LOG, 64),
                Int2IntMaps.EMPTY_MAP);
        assertTrue(plan.isComplete());

        List<CraftingSchedule.Step> steps = CraftingSchedule.flatten(plan.root());

        // planks, then sticks, then the torch: three steps, deepest first.
        assertEquals(3, steps.size());
        assertEquals(recipes.optionsFor(PLANKS).getFirst().optionId(), steps.get(0).optionId());
        assertEquals(recipes.optionsFor(STICK).getFirst().optionId(), steps.get(1).optionId());
        assertEquals(recipes.optionsFor(TORCH).getFirst().optionId(), steps.get(2).optionId());
    }

    @Test
    @DisplayName("an item taken off the shelf is not a step")
    void stockIsNotWork() {
        Recipes recipes = new Recipes()
                .add(TORCH, 4, COAL, PlanIngredient.of(STICK, 1), PlanIngredient.of(COAL, 1));

        CraftingPlan plan = CraftingPlanner.plan(
                new CraftingPlanner.Request(TORCH, 4, 6, false),
                recipes,
                stock(STICK, 64, COAL, 64),
                Int2IntMaps.EMPTY_MAP);

        List<CraftingSchedule.Step> steps = CraftingSchedule.flatten(plan.root());

        assertEquals(1, steps.size(), "only the torch is crafted; the sticks and coal were already there");
        assertEquals(1, CraftingSchedule.totalCrafts(steps));
    }

    @Test
    @DisplayName("a step remembers the item that was chosen, not just the recipe")
    void chosenIngredientsAreKept() {
        int birchLog = 6;
        Recipes recipes = new Recipes()
                .add(PLANKS, 4, OAK_LOG, new PlanIngredient(
                        it.unimi.dsi.fastutil.ints.IntList.of(OAK_LOG, birchLog), 1));

        CraftingPlan plan = CraftingPlanner.plan(
                new CraftingPlanner.Request(PLANKS, 4, 6, false),
                recipes,
                stock(birchLog, 8),
                Int2IntMaps.EMPTY_MAP);

        List<CraftingSchedule.Step> steps = CraftingSchedule.flatten(plan.root());

        assertEquals(1, steps.size());
        assertEquals(birchLog, steps.getFirst().ingredients().getInt(0), "the plan chose birch, so the job uses birch");
    }

    @Test
    @DisplayName("the craft count matches what the plan promised")
    void totalMatchesThePlan() {
        Recipes recipes = new Recipes()
                .add(TORCH, 4, COAL, PlanIngredient.of(STICK, 1), PlanIngredient.of(COAL, 1))
                .add(STICK, 4, PLANKS, PlanIngredient.of(PLANKS, 2));

        CraftingPlan plan = CraftingPlanner.plan(
                new CraftingPlanner.Request(TORCH, 32, 6, false),
                recipes,
                stock(COAL, 64, PLANKS, 64),
                Int2IntMaps.EMPTY_MAP);

        assertEquals(plan.crafts(), CraftingSchedule.totalCrafts(CraftingSchedule.flatten(plan.root())));
    }

    @Test
    @DisplayName("an incomplete plan still flattens, so a player can see how far it gets")
    void incompletePlansFlatten() {
        Recipes recipes = new Recipes()
                .add(TORCH, 4, COAL, PlanIngredient.of(STICK, 1), PlanIngredient.of(COAL, 1));

        CraftingPlan plan = CraftingPlanner.plan(
                new CraftingPlanner.Request(TORCH, 4, 6, false),
                recipes,
                stock(COAL, 64),
                Int2IntMaps.EMPTY_MAP);

        assertTrue(plan.missing().containsKey(STICK));
        assertEquals(1, CraftingSchedule.flatten(plan.root()).size());
    }
}
