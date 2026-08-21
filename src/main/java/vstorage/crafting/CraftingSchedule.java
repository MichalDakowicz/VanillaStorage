package vstorage.crafting;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns a plan into an order of work (OVERVIEW §4.6, §4.9 of the roadmap).
 *
 * <p>A plan is a tree; a job is a queue. The only rule turning one into the other is <b>children before
 * parents</b>: the sticks have to exist before the torches are made, so the tree is walked depth-first and each
 * node is emitted after everything it depends on. That is the whole algorithm, and it is here rather than inside
 * the job runner because it is pure — the interesting property, "no step ever runs before its ingredients", is
 * something a test can check without a world.
 *
 * <p>Each step carries <b>the items that were actually chosen</b>, not just the recipe. The planner may have
 * decided to use birch because birch is what the network had; a runner that re-derived the choice at execution
 * time could pick oak, and then the plan a player confirmed is not the plan that ran.
 */
public final class CraftingSchedule {
    private CraftingSchedule() {}

    /**
     * One unit of work: run this recipe this many times, with these ingredients.
     *
     * @param optionId    the recipe option, resolvable through {@link VanillaRecipeIndex}
     * @param times       how many times to run it
     * @param ingredients the chosen item for each of the recipe's distinct ingredients, in recipe order
     */
    public record Step(int optionId, int times, IntList ingredients) {
        public Step {
            times = Math.max(1, times);
            ingredients = new IntArrayList(ingredients);
        }
    }

    /**
     * The steps of a plan, in the order they must run.
     *
     * <p>Nodes that are satisfied from stock contribute nothing: there is no work in an item you already have.
     * A plan with a red node in it still flattens — the caller decides whether to run an incomplete plan, and
     * refusing to flatten one would make "show me how far this gets" impossible.
     */
    public static List<Step> flatten(PlanNode root) {
        List<Step> steps = new ArrayList<>();
        emit(root, steps);
        return steps;
    }

    private static void emit(PlanNode node, List<Step> steps) {
        for (PlanNode child : node.children()) {
            emit(child, steps);
        }
        if (node.status() != PlanNode.Status.CRAFTED || node.optionId() == PlanNode.NO_OPTION) {
            return;
        }

        IntArrayList ingredients = new IntArrayList(node.children().size());
        for (PlanNode child : node.children()) {
            ingredients.add(child.itemKey());
        }
        steps.add(new Step(node.optionId(), node.crafts(), ingredients));
    }

    /**
     * Total craft steps in a schedule, which is what a time estimate multiplies.
     *
     * <p>Counted from the schedule rather than from the tree so the number a player is shown and the number of
     * times the runner will act are the same number by construction.
     */
    public static int totalCrafts(List<Step> steps) {
        int total = 0;
        for (Step step : steps) {
            total += step.times();
        }
        return total;
    }
}
