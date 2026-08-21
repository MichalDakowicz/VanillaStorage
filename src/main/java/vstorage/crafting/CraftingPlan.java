package vstorage.crafting;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntMaps;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;

/**
 * A finished plan: the tree, and the four things a player has to be told before pressing Craft (OVERVIEW §4.6).
 *
 * <p>§4.6 says "nothing runs until you press Craft and confirm the summarised plan", so the summary is part of
 * the plan rather than something the screen works out: whether it can be done at all, what is missing if not,
 * how many craft steps it is, and how many items come out of a reserve on the way (§5.3's confirmation).
 *
 * @param root       the requested item, at the top of the tree
 * @param missing    item to shortfall, gathered from every red node. Empty on a complete plan
 * @param crafts     total craft steps, for the time estimate
 * @param truncated  true when the plan hit the node limit and is therefore not the whole answer
 */
public record CraftingPlan(PlanNode root, Int2IntMap missing, int crafts, boolean truncated) {
    /** What a request for nothing, or for something with no recipe and no stock, comes back as. */
    public static CraftingPlan nothing(int itemKey, int amount) {
        return new CraftingPlan(
                PlanNode.missing(itemKey, amount, 0, it.unimi.dsi.fastutil.ints.IntList.of()),
                Int2IntMaps.EMPTY_MAP,
                0,
                false);
    }

    public CraftingPlan {
        missing = Int2IntMaps.unmodifiable(new Int2IntOpenHashMap(missing));
    }

    /** Whether every item in the tree is accounted for, and the plan therefore runnable. */
    public boolean isComplete() {
        return !this.truncated && this.missing.isEmpty() && this.root.isComplete();
    }

    /** How long the plan would take, in ticks, at this bench's step time. */
    public int estimatedTicks(int stepTicks) {
        return this.crafts * stepTicks;
    }
}
