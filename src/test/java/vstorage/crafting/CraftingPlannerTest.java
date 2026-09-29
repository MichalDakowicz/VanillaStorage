package vstorage.crafting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntMaps;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The recipe-tree resolution of OVERVIEW §4.6. */
class CraftingPlannerTest {
    // A small, made-up item set. The numbers are only identities: the planner never looks anything up.
    private static final int TORCH = 1;
    private static final int STICK = 2;
    private static final int COAL = 3;
    private static final int PLANKS = 4;
    private static final int OAK_LOG = 5;
    private static final int BIRCH_LOG = 6;
    private static final int IRON = 7;
    private static final int GEAR = 8;

    /** A {@link RecipeIndex} built by hand, which is the whole point of the interface. */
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

    private static CraftingPlan plan(Recipes recipes, Int2IntMap stock, int item, int amount, int depth) {
        return plan(recipes, stock, item, amount, depth, false, Int2IntMaps.EMPTY_MAP);
    }

    private static CraftingPlan plan(
            Recipes recipes,
            Int2IntMap stock,
            int item,
            int amount,
            int depth,
            boolean substitute,
            Int2IntMap preferences) {
        return CraftingPlanner.plan(
                new CraftingPlanner.Request(item, amount, depth, substitute), recipes, stock, preferences);
    }

    // ------------------------------------------------------------------ basics

    @Test
    @DisplayName("Craft means craft: the request is made even when the network already holds it")
    void theRootIsAlwaysCrafted() {
        Recipes recipes = new Recipes()
                .add(TORCH, 4, COAL, PlanIngredient.of(STICK, 1), PlanIngredient.of(COAL, 1));

        // Sixty-four torches already sitting in the network, and a request for thirty-two more.
        CraftingPlan plan = plan(recipes, stock(TORCH, 64, STICK, 64, COAL, 64), TORCH, 32, 6);

        assertTrue(plan.isComplete());
        assertEquals(PlanNode.Status.CRAFTED, plan.root().status(), "the request is a craft, not a lookup");
        assertEquals(0, plan.root().fromStock(), "the root never takes from stock");
        assertEquals(8, plan.crafts(), "32 torches at 4 a craft");
    }

    @Test
    @DisplayName("ingredients still come from stock, which is the whole point of a planner")
    void ingredientsStillComeFromStock() {
        Recipes recipes = new Recipes()
                .add(TORCH, 4, COAL, PlanIngredient.of(STICK, 1), PlanIngredient.of(COAL, 1))
                .add(STICK, 4, PLANKS, PlanIngredient.of(PLANKS, 2));

        CraftingPlan plan = plan(recipes, stock(STICK, 64, COAL, 64), TORCH, 32, 6);

        assertTrue(plan.isComplete());
        for (PlanNode child : plan.root().children()) {
            assertEquals(
                    PlanNode.Status.IN_STOCK,
                    child.status(),
                    "the sticks are in the network, so the plan uses them rather than making planks");
        }
        assertEquals(8, plan.crafts(), "eight torch crafts and nothing else");
    }

    @Test
    @DisplayName("an item with no recipe is a dead end for the whole amount, whatever is in stock")
    void noRecipeIsADeadEnd() {
        CraftingPlan plan = plan(new Recipes(), stock(TORCH, 10), TORCH, 32, 6);

        assertFalse(plan.isComplete());
        assertEquals(PlanNode.Status.MISSING, plan.root().status());
        // Ten in the network does not make the request nine-tenths possible: nothing can craft a torch here, so
        // all thirty-two are missing. The old behaviour reported 22, which was the shortfall of a question
        // ("do I own 32") that the Craft button does not ask.
        assertEquals(0, plan.root().fromStock());
        assertEquals(32, plan.root().shortfall());
        assertEquals(32, plan.missing().get(TORCH));
    }

    @Test
    @DisplayName("a one-step craft off the shelf: 32 torches from sticks and coal")
    void oneStepCraft() {
        Recipes recipes = new Recipes()
                .add(TORCH, 4, COAL, PlanIngredient.of(STICK, 1), PlanIngredient.of(COAL, 1));

        CraftingPlan plan = plan(recipes, stock(STICK, 64, COAL, 64), TORCH, 32, 6);

        assertTrue(plan.isComplete());
        assertEquals(PlanNode.Status.CRAFTED, plan.root().status());
        assertEquals(8, plan.root().crafts(), "4 torches a craft, so 32 is eight crafts");
        assertEquals(8, plan.crafts());
        assertEquals(2, plan.root().children().size());
    }

    @Test
    @DisplayName("a craft rounds up, and the plan does not pretend the surplus was asked for")
    void craftsRoundUp() {
        Recipes recipes = new Recipes().add(TORCH, 4, COAL, PlanIngredient.of(COAL, 1));

        CraftingPlan plan = plan(recipes, stock(COAL, 64), TORCH, 5, 6);

        assertEquals(2, plan.root().crafts(), "5 torches at 4 a craft is two crafts");
        assertEquals(5, plan.root().toCraft(), "the plan is still for the five that were asked for");
        assertTrue(plan.isComplete());
    }

    @Test
    @DisplayName("a chest from logs is two log crafts, not one per plank slot")
    void aChestFromLogsDoesNotCraftPerSlot() {
        // Built through RecipeShape from a per-slot placement, the way the game hands it over, rather than with
        // the counts written in by hand. Hand-written counts are why this test file never saw the real bug: a
        // chest planned as eight one-plank ingredients rounded each one up to a whole log, so it cost eight logs
        // and left twenty-four planks behind.
        IntList planks = IntList.of(PLANKS);
        List<IntList> perSlot = new ArrayList<>();
        for (int slot = 0; slot < 8; slot++) {
            perSlot.add(planks);
        }
        RecipeShape chest = RecipeShape.of(perSlot, IntList.of(0, 1, 2, 3, -1, 4, 5, 6, 7));

        Recipes recipes = new Recipes()
                .add(GEAR, 1, PLANKS, chest.ingredients().toArray(PlanIngredient[]::new))
                .add(PLANKS, 4, OAK_LOG, PlanIngredient.of(OAK_LOG, 1));

        CraftingPlan plan = plan(recipes, stock(OAK_LOG, 64), GEAR, 1, 6);

        assertTrue(plan.isComplete());
        assertEquals(1, plan.root().children().size(), "one ingredient: planks, eight of them");
        PlanNode plankNode = plan.root().children().get(0);
        assertEquals(8, plankNode.needed());
        assertEquals(2, plankNode.crafts(), "eight planks at four a log is two crafts");
        assertEquals(2, plankNode.children().get(0).fromStock(), "two logs off the shelf, not eight");
        assertEquals(3, plan.crafts(), "two plank crafts and the chest");
    }

    // ------------------------------------------------------------------- depth

    @Test
    @DisplayName("depth 1 is a real bench, not a broken one: it crafts from stock and says what is missing")
    void depthOneCraftsFromStockOnly() {
        Recipes recipes = new Recipes()
                .add(TORCH, 4, COAL, PlanIngredient.of(STICK, 1), PlanIngredient.of(COAL, 1))
                .add(STICK, 4, PLANKS, PlanIngredient.of(PLANKS, 2));

        CraftingPlan withoutUpgrade = plan(recipes, stock(COAL, 64, PLANKS, 64), TORCH, 4, 1);
        assertFalse(withoutUpgrade.isComplete(), "sticks would have to be crafted, and depth 1 forbids it");
        assertEquals(1, withoutUpgrade.missing().get(STICK));

        CraftingPlan withUpgrade = plan(recipes, stock(COAL, 64, PLANKS, 64), TORCH, 4, 6);
        assertTrue(withUpgrade.isComplete(), "with depth, the sticks are made");
        assertEquals(2, withUpgrade.crafts());
    }

    @Test
    @DisplayName("a chain deeper than the limit stops at the limit rather than half-resolving")
    void depthLimitStops() {
        Recipes recipes = new Recipes()
                .add(TORCH, 1, STICK, PlanIngredient.of(STICK, 1))
                .add(STICK, 1, PLANKS, PlanIngredient.of(PLANKS, 1))
                .add(PLANKS, 1, OAK_LOG, PlanIngredient.of(OAK_LOG, 1));

        assertFalse(plan(recipes, stock(OAK_LOG, 64), TORCH, 1, 2).isComplete());
        assertTrue(plan(recipes, stock(OAK_LOG, 64), TORCH, 1, 3).isComplete());
    }

    @Test
    @DisplayName("a recipe loop is a dead end, not a stack overflow")
    void recipeLoopTerminates() {
        Recipes recipes = new Recipes()
                .add(PLANKS, 1, OAK_LOG, PlanIngredient.of(OAK_LOG, 1))
                .add(OAK_LOG, 1, PLANKS, PlanIngredient.of(PLANKS, 1));

        CraftingPlan plan = plan(recipes, stock(), PLANKS, 1, 16);

        assertFalse(plan.isComplete());
        assertFalse(plan.missing().isEmpty());
    }

    // ------------------------------------------------------------ alternatives

    @Test
    @DisplayName("an ingredient's alternatives follow what is in stock, with no upgrade needed")
    void alternativesFollowStock() {
        Recipes recipes = new Recipes()
                .add(PLANKS, 4, OAK_LOG, new PlanIngredient(IntList.of(OAK_LOG, BIRCH_LOG), 1));

        // Only birch on the network. Taking the first alternative would have failed here.
        CraftingPlan plan = plan(recipes, stock(BIRCH_LOG, 8), PLANKS, 4, 6);

        assertTrue(plan.isComplete());
        assertEquals(BIRCH_LOG, plan.root().children().getFirst().itemKey());
    }

    @Test
    @DisplayName("without the Substitution Upgrade a short recipe stops rather than switching path")
    void noSubstitutionMeansOnePath() {
        Recipes recipes = new Recipes()
                .add(PLANKS, 4, OAK_LOG, PlanIngredient.of(OAK_LOG, 1))
                .add(PLANKS, 4, BIRCH_LOG, PlanIngredient.of(BIRCH_LOG, 1));

        // The preference names the oak recipe, and there is no oak. With substitution off that is the answer.
        Int2IntMap preferences = stock(PLANKS, 100);
        CraftingPlan stopped = plan(recipes, stock(BIRCH_LOG, 8), PLANKS, 4, 6, false, preferences);
        assertFalse(stopped.isComplete());
        assertEquals(1, stopped.missing().get(OAK_LOG));

        CraftingPlan substituted = plan(recipes, stock(BIRCH_LOG, 8), PLANKS, 4, 6, true, preferences);
        assertTrue(substituted.isComplete(), "with the upgrade it takes the other recipe");
    }

    @Test
    @DisplayName("a remembered choice is tried first even when the other option looks better stocked")
    void preferenceWins() {
        Recipes recipes = new Recipes()
                .add(PLANKS, 4, OAK_LOG, PlanIngredient.of(OAK_LOG, 1))
                .add(PLANKS, 4, BIRCH_LOG, PlanIngredient.of(BIRCH_LOG, 1));

        int birchOption = recipes.optionsFor(PLANKS).get(1).optionId();
        Int2IntMap preferences = stock(PLANKS, birchOption);

        // Far more oak than birch, so the score would have picked oak.
        CraftingPlan plan = plan(recipes, stock(OAK_LOG, 640, BIRCH_LOG, 1), PLANKS, 4, 6, false, preferences);

        assertTrue(plan.isComplete());
        assertEquals(BIRCH_LOG, plan.root().children().getFirst().itemKey());
    }

    @Test
    @DisplayName("every option for an item is listed, so the screen can draw the chips")
    void optionsAreReported() {
        Recipes recipes = new Recipes()
                .add(PLANKS, 4, OAK_LOG, PlanIngredient.of(OAK_LOG, 1))
                .add(PLANKS, 4, BIRCH_LOG, PlanIngredient.of(BIRCH_LOG, 1));

        CraftingPlan plan = plan(recipes, stock(OAK_LOG, 8), PLANKS, 4, 6);

        assertEquals(2, plan.root().options().size());
        assertTrue(plan.root().options().contains(plan.root().optionId()));
    }

    // ----------------------------------------------------------------- budgets

    @Test
    @DisplayName("two branches cannot both spend the same ingot")
    void stockIsSpentOnce() {
        Recipes recipes = new Recipes()
                .add(GEAR, 1, IRON, PlanIngredient.of(IRON, 4))
                .add(TORCH, 1, GEAR, PlanIngredient.of(GEAR, 1), PlanIngredient.of(IRON, 4));

        // Exactly enough for one of the two halves, and the plan must notice.
        CraftingPlan plan = plan(recipes, stock(IRON, 4), TORCH, 1, 6);

        assertFalse(plan.isComplete());
        assertEquals(4, plan.missing().values().intStream().sum(), "the four it could not find");
    }

    @Test
    @DisplayName("a rolled-back attempt gives its claims back, so the next option sees the real network")
    void failedAttemptsReleaseTheirClaims() {
        Recipes recipes = new Recipes()
                // First option wants a gear it cannot get, and four iron on the way.
                .add(TORCH, 1, GEAR, PlanIngredient.of(GEAR, 1), PlanIngredient.of(IRON, 4))
                // Second option wants only the four iron, which the first attempt had claimed.
                .add(TORCH, 1, IRON, PlanIngredient.of(IRON, 4));

        CraftingPlan plan = plan(recipes, stock(IRON, 4), TORCH, 1, 6, true, Int2IntMaps.EMPTY_MAP);

        assertTrue(plan.isComplete(), "the second option must not fail for iron the first only borrowed");
        assertEquals(IRON, plan.root().children().getFirst().itemKey());
    }

    @Test
    @DisplayName("asking for nothing is not a plan")
    void zeroAmount() {
        CraftingPlan plan = plan(new Recipes(), stock(TORCH, 64), TORCH, 0, 6);

        assertFalse(plan.isComplete());
        assertEquals(0, plan.crafts());
    }

    @Test
    @DisplayName("a runaway tree is truncated rather than allowed to run away")
    void runawayIsTruncated() {
        // Each item is made from nine of the next one down, with nothing in stock anywhere: a branching factor
        // of nine passes five hundred nodes by the fourth level, long before any depth limit would stop it.
        Recipes recipes = new Recipes();
        int chainTop = 100;
        for (int level = 0; level < 12; level++) {
            PlanIngredient[] ingredients = new PlanIngredient[9];
            for (int slot = 0; slot < 9; slot++) {
                ingredients[slot] = PlanIngredient.of(chainTop + level + 1, 1);
            }
            recipes.add(chainTop + level, 1, chainTop + level + 1, ingredients);
        }

        CraftingPlan plan = plan(recipes, stock(), chainTop, 1, 16);

        assertTrue(plan.truncated());
        assertFalse(plan.isComplete(), "a truncated plan is never runnable");
    }

    @Test
    @DisplayName("a wide but shallow tree is not truncated — the limit is for runaways, not for big recipes")
    void wideTreeIsFine() {
        Recipes recipes = new Recipes();
        PlanIngredient[] ingredients = new PlanIngredient[9];
        for (int slot = 0; slot < 9; slot++) {
            ingredients[slot] = PlanIngredient.of(IRON, 1);
        }
        recipes.add(GEAR, 1, IRON, ingredients);

        CraftingPlan plan = plan(recipes, stock(IRON, 640), GEAR, 8, 6);

        assertFalse(plan.truncated());
        assertTrue(plan.isComplete());
    }

    // ------------------------------------------------------------- the summary

    @Test
    @DisplayName("the time estimate is the step count times the bench's step time")
    void timeEstimate() {
        Recipes recipes = new Recipes().add(TORCH, 4, COAL, PlanIngredient.of(COAL, 1));

        CraftingPlan plan = plan(recipes, stock(COAL, 64), TORCH, 32, 6);

        assertEquals(8, plan.crafts());
        assertEquals(160, plan.estimatedTicks(20));
        assertEquals(32, plan.estimatedTicks(UpgradeSet.NONE.plus(CraftingUpgrade.SPEED, 3).stepTicks()));
    }

    @Test
    @DisplayName("a plan's depth is what it actually resolved, not the limit it was given")
    void depthReported() {
        Recipes recipes = new Recipes()
                .add(TORCH, 1, STICK, PlanIngredient.of(STICK, 1))
                .add(STICK, 1, PLANKS, PlanIngredient.of(PLANKS, 1));

        CraftingPlan plan = plan(recipes, stock(PLANKS, 8), TORCH, 1, 16);

        assertEquals(3, plan.root().depth(), "torch, stick, planks");
    }
}
