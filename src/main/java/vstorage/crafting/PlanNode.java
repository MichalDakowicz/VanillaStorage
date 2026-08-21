package vstorage.crafting;

import it.unimi.dsi.fastutil.ints.IntList;
import java.util.List;

/**
 * One item in a crafting plan, and how it is going to be obtained (OVERVIEW §4.6).
 *
 * <p>This is the thing the tree diagram draws, so it carries what the diagram has to say rather than the least
 * the algorithm needs: the amount wanted, how much of it comes off the shelf, how much has to be made, which
 * recipe was picked, and what the other recipes were. §4.6's three colours are {@link Status}, and every node
 * that is red can say what is missing and how much because {@code needed - fromStock - toCraft} is exactly that
 * number.
 *
 * @param itemKey     the item this node is about
 * @param needed      how many of it this branch of the plan wants
 * @param fromStock   how many are already on the network
 * @param toCraft     how many the plan will make
 * @param crafts      how many times the chosen recipe runs
 * @param status      green, amber or red (§4.6)
 * @param optionId    the recipe option chosen, or {@link #NO_OPTION}
 * @param options     the other options for this item, for the alternative chips
 * @param children    the ingredients of the chosen option, in recipe order
 */
public record PlanNode(
        int itemKey,
        int needed,
        int fromStock,
        int toCraft,
        int crafts,
        Status status,
        int optionId,
        IntList options,
        List<PlanNode> children) {

    /** No recipe was chosen: the node is either satisfied from stock or a dead end. */
    public static final int NO_OPTION = -1;

    /** §4.6's three node colours, and nothing else — a plan is only ever these three things. */
    public enum Status {
        /** Green: the network already holds it. */
        IN_STOCK,
        /** Amber: it will be crafted. */
        CRAFTED,
        /** Red: a dead end. {@link PlanNode#shortfall()} says by how much. */
        MISSING
    }

    public PlanNode {
        children = List.copyOf(children);
    }

    /** A leaf taken entirely off the shelf. */
    public static PlanNode inStock(int itemKey, int amount) {
        return new PlanNode(
                itemKey, amount, amount, 0, 0, Status.IN_STOCK, NO_OPTION, IntList.of(), List.of());
    }

    /** A dead end: what could be found, and the hole where the rest should be. */
    public static PlanNode missing(int itemKey, int needed, int fromStock, IntList options) {
        return new PlanNode(
                itemKey, needed, fromStock, 0, 0, Status.MISSING, NO_OPTION, options, List.of());
    }

    /** How many of this item the plan cannot account for. Zero unless the node is red. */
    public int shortfall() {
        return Math.max(0, this.needed - this.fromStock - this.toCraft);
    }

    /** Whether this node and everything under it is accounted for. */
    public boolean isComplete() {
        if (this.status == Status.MISSING) {
            return false;
        }
        for (PlanNode child : this.children) {
            if (!child.isComplete()) {
                return false;
            }
        }
        return true;
    }

    /** Every craft this node and its children will run, which is what a time estimate is made of. */
    public int totalCrafts() {
        int total = this.crafts;
        for (PlanNode child : this.children) {
            total += child.totalCrafts();
        }
        return total;
    }

    /** How many nodes deep this subtree goes, counting this one. */
    public int depth() {
        int deepest = 0;
        for (PlanNode child : this.children) {
            deepest = Math.max(deepest, child.depth());
        }
        return deepest + 1;
    }
}
