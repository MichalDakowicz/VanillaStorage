package vstorage.crafting;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The crafting planner (OVERVIEW §4.6) — "request 32 torches, get a tree".
 *
 * <p>Minecraft-free on purpose, and this is the class that most needed to be: recipe-tree resolution is the one
 * piece of Phase 3 that is genuinely an algorithm, with cycles, budgets, alternatives and a depth limit in it,
 * and a bug in it is a plan that either fails on a network that could have made the thing or claims it can make
 * something it cannot. Both are invisible until a player tries it. Here it is ordinary arithmetic over integer
 * keys and a {@link RecipeIndex}, so the interesting cases are tests rather than play sessions.
 *
 * <p>Four rules decide everything:
 *
 * <ul>
 *   <li><b>Stock first for ingredients, never for the request itself.</b> A node claims what the network already
 *       holds before it considers crafting, and a claim is <em>spent</em> — two branches wanting the same iron
 *       ingot do not both get it. That is what stops a plan that looks complete and then runs dry halfway
 *       through. <b>The root is the exception</b>, and deliberately: "craft 32 torches" is an instruction to
 *       make 32 torches, not a request to end up owning 32. The first version satisfied the root from stock
 *       too, so asking for something the network already had produced an empty plan and the message "nothing to
 *       craft" — which is a correct answer to a question nobody asked. See {@link Session#resolveRoot}.</li>
 *   <li><b>An ingredient's alternatives are not a path choice.</b> "Any log" with only birch in stock should
 *       quietly use birch, so alternatives are always tried in order of what is actually available. What the
 *       Substitution Upgrade governs is switching <em>recipe</em> — the difference §4.6 draws between "which
 *       log" and "which way of making planks".</li>
 *   <li><b>Depth is a hard limit and a feature.</b> Without a Sub-recipe Upgrade the limit is one, so the plan
 *       is "craft this from what you have" and anything deeper comes back red with a number — which is exactly
 *       the bare bench's behaviour in §4.6, not a degraded version of it.</li>
 *   <li><b>A failed branch is rolled back, not abandoned.</b> Trying an option claims stock; if the option
 *       turns out not to work, those claims are released so the next option sees the network as it really is.
 *       Without that, the second option fails for lack of items the first one only pretended to use.</li>
 * </ul>
 */
public final class CraftingPlanner {
    /**
     * The most resolution steps one plan may take.
     *
     * <p>A depth limit alone does not bound a tree: one recipe with nine ingredients at depth 6 is a lot of
     * nodes, and abandoned attempts cost steps too. This is the backstop that keeps a request from becoming a
     * stack overflow or a megabyte of packet, and hitting it marks the plan {@code truncated} rather than
     * pretending the answer is complete. Counting attempts rather than surviving nodes is deliberate: the cost
     * to bound is the work, and a plan that needed four hundred tries to find a path is one to refuse either
     * way.
     */
    public static final int MAX_NODES = 512;

    private CraftingPlanner() {}

    /**
     * What is being asked for.
     *
     * @param itemKey    the item wanted
     * @param amount     how many
     * @param maxDepth   from {@link UpgradeSet#maxDepth}
     * @param substitute from {@link UpgradeSet#substitutes}
     */
    public record Request(int itemKey, int amount, int maxDepth, boolean substitute) {}

    /**
     * Resolves a request into a plan.
     *
     * @param stock       what the network holds, by item key. Not modified
     * @param preferences the player's remembered recipe choices, item key to option id (§4.6). May be empty
     */
    public static CraftingPlan plan(
            Request request, RecipeIndex recipes, Int2IntMap stock, Int2IntMap preferences) {
        if (request.amount() <= 0) {
            return CraftingPlan.nothing(request.itemKey(), Math.max(0, request.amount()));
        }

        Session session = new Session(recipes, stock, preferences, Math.max(1, request.maxDepth()), request.substitute());
        PlanNode root = session.resolveRoot(request.itemKey(), request.amount());

        Int2IntMap missing = new Int2IntOpenHashMap();
        collectMissing(root, missing);
        return new CraftingPlan(root, missing, root.totalCrafts(), session.truncated);
    }

    private static void collectMissing(PlanNode node, Int2IntMap missing) {
        int shortfall = node.shortfall();
        if (shortfall > 0) {
            missing.mergeInt(node.itemKey(), shortfall, Integer::sum);
        }
        for (PlanNode child : node.children()) {
            collectMissing(child, missing);
        }
    }

    /**
     * One planning run.
     *
     * <p>Mutable, and deliberately not shared: the claim ledger and the path set are the run, and a planner that
     * kept them between requests would answer the second one against the first one's leftovers.
     */
    private static final class Session {
        private final RecipeIndex recipes;
        private final Int2IntMap stock;
        private final Int2IntMap preferences;
        private final int maxDepth;
        private final boolean substitute;

        /** How much of each item the plan has already promised to itself. */
        private final Int2IntMap claimed = new Int2IntOpenHashMap();

        /** The claim ledger, so a failed option can give back exactly what it took. */
        private final IntArrayList claimKeys = new IntArrayList();
        private final IntArrayList claimAmounts = new IntArrayList();

        /** Items currently being resolved, so a recipe loop is a dead end rather than a stack overflow. */
        private final IntSet path = new IntOpenHashSet();

        private int nodes;
        private boolean truncated;

        private Session(
                RecipeIndex recipes,
                Int2IntMap stock,
                Int2IntMap preferences,
                int maxDepth,
                boolean substitute) {
            this.recipes = recipes;
            this.stock = stock;
            this.preferences = preferences;
            this.maxDepth = maxDepth;
            this.substitute = substitute;
        }

        /**
         * The request itself, which is the one node that never takes from stock.
         *
         * <p>Everything below it does, and must: the whole value of a planner is that it uses the iron you have
         * rather than mining more. But the <em>root</em> is what the player typed a number into, and a Craft
         * button that quietly did nothing because the network already held the thing is a button that ignores
         * its own label. So the root is resolved as a craft of the full amount, with {@code fromStock} of zero.
         *
         * <p>An item that is its own ingredient is still safe: the path set is entered here, so a recipe loop
         * through the root is a dead end exactly as it is anywhere else in the tree.
         */
        private PlanNode resolveRoot(int itemKey, int needed) {
            this.nodes++;
            List<RecipeOption> options = this.recipes.optionsFor(itemKey);
            IntList optionIds = optionIdsOf(options);
            if (options.isEmpty() || !this.path.add(itemKey)) {
                return PlanNode.missing(itemKey, needed, 0, optionIds);
            }
            try {
                return this.craft(itemKey, needed, 0, needed, 0, options, optionIds);
            } finally {
                this.path.remove(itemKey);
            }
        }

        private PlanNode resolve(int itemKey, int needed, int depth) {
            this.nodes++;
            if (this.nodes > MAX_NODES) {
                this.truncated = true;
                return PlanNode.missing(itemKey, needed, 0, IntList.of());
            }

            int fromStock = this.claim(itemKey, needed);
            int remaining = needed - fromStock;
            if (remaining <= 0) {
                return PlanNode.inStock(itemKey, needed);
            }

            List<RecipeOption> options = this.recipes.optionsFor(itemKey);
            IntList optionIds = optionIdsOf(options);

            // A recipe loop — planks from logs from planks — is a dead end, not an error. Reporting it as one
            // would make a perfectly ordinary datapack unable to plan anything.
            if (options.isEmpty() || depth >= this.maxDepth || !this.path.add(itemKey)) {
                return PlanNode.missing(itemKey, needed, fromStock, optionIds);
            }

            try {
                return this.craft(itemKey, needed, fromStock, remaining, depth, options, optionIds);
            } finally {
                this.path.remove(itemKey);
            }
        }

        /**
         * Tries the recipes for an item, best first.
         *
         * <p>The preferred option — a player's remembered choice — always goes first. Without the Substitution
         * Upgrade that is the only one tried, which is §4.6's "stops and asks" rather than a silent second
         * choice; with it, each is tried until one resolves. Either way the tree kept on failure is the
         * <em>first</em> attempt, because that is the path the player asked about and the one whose red nodes
         * they will recognise.
         */
        private PlanNode craft(
                int itemKey,
                int needed,
                int fromStock,
                int remaining,
                int depth,
                List<RecipeOption> options,
                IntList optionIds) {
            List<RecipeOption> ordered = this.order(itemKey, options);
            PlanNode firstAttempt = null;

            for (RecipeOption option : ordered) {
                int claimMark = this.claimKeys.size();
                int crafts = ceilDiv(remaining, option.outputCount());

                List<PlanNode> children = new ArrayList<>(option.ingredients().size());
                boolean complete = true;
                for (PlanIngredient ingredient : option.ingredients()) {
                    PlanNode child = this.resolveIngredient(ingredient, crafts * ingredient.count(), depth + 1);
                    children.add(child);
                    complete &= child.isComplete();
                }

                PlanNode node = new PlanNode(
                        itemKey,
                        needed,
                        fromStock,
                        Math.min(remaining, crafts * option.outputCount()),
                        crafts,
                        PlanNode.Status.CRAFTED,
                        option.optionId(),
                        optionIds,
                        children);

                if (complete) {
                    return node;
                }
                if (firstAttempt == null) {
                    firstAttempt = node;
                }
                // Give back what this attempt claimed before trying the next one, or the next one fails for
                // want of items nothing is really using.
                this.rollbackTo(claimMark);
                if (!this.substitute) {
                    break;
                }
            }

            // Nothing worked. The first attempt is kept so the tree explains itself; its claims are re-taken so
            // the rest of the plan sees the same network the tree describes.
            if (firstAttempt != null) {
                this.reclaim(firstAttempt);
                return firstAttempt;
            }
            return PlanNode.missing(itemKey, needed, fromStock, optionIds);
        }

        /**
         * One ingredient: try its alternatives in order of what the network actually has.
         *
         * <p>Not gated on the Substitution Upgrade, and that distinction is the design: choosing birch because
         * birch is what is in the chest is not choosing a different path, it is reading the ingredient
         * correctly. A planner that always took the first alternative would fail on "any log" for a base with
         * nothing but birch.
         */
        private PlanNode resolveIngredient(PlanIngredient ingredient, int amount, int depth) {
            IntList alternatives = this.byAvailability(ingredient.alternatives());
            PlanNode firstAttempt = null;

            for (int index = 0; index < alternatives.size(); index++) {
                int candidate = alternatives.getInt(index);
                int claimMark = this.claimKeys.size();
                PlanNode node = this.resolve(candidate, amount, depth);
                if (node.isComplete()) {
                    return node;
                }
                if (firstAttempt == null) {
                    firstAttempt = node;
                }
                this.rollbackTo(claimMark);
            }

            if (firstAttempt != null) {
                this.reclaim(firstAttempt);
                return firstAttempt;
            }
            return PlanNode.missing(0, amount, 0, IntList.of());
        }

        /** Recipe options, preferred first and then by how many crafts the shelf could cover outright. */
        private List<RecipeOption> order(int itemKey, List<RecipeOption> options) {
            int preferred = this.preferences.getOrDefault(itemKey, PlanNode.NO_OPTION);
            List<RecipeOption> ordered = new ArrayList<>(options);
            ordered.sort(Comparator.comparingInt((RecipeOption option) ->
                            option.optionId() == preferred ? Integer.MAX_VALUE : this.score(option))
                    .reversed());
            return ordered;
        }

        /**
         * How many crafts of an option the network could cover from stock alone.
         *
         * <p>A cheap, shallow score — it does not recurse — and that is the right depth for a tiebreak: its job
         * is to try the plausible option first, not to be right about the whole subtree. Being wrong costs one
         * rolled-back attempt.
         */
        private int score(RecipeOption option) {
            int worst = Integer.MAX_VALUE;
            for (PlanIngredient ingredient : option.ingredients()) {
                int best = 0;
                for (int index = 0; index < ingredient.alternatives().size(); index++) {
                    best = Math.max(best, this.available(ingredient.alternatives().getInt(index)));
                }
                worst = Math.min(worst, best / ingredient.count());
            }
            return worst == Integer.MAX_VALUE ? 0 : worst;
        }

        private IntList byAvailability(IntList alternatives) {
            if (alternatives.size() <= 1) {
                return alternatives;
            }
            IntArrayList sorted = new IntArrayList(alternatives);
            sorted.sort((a, b) -> Integer.compare(this.available(b), this.available(a)));
            return sorted;
        }

        // ------------------------------------------------------------- claims

        private int available(int itemKey) {
            return Math.max(0, this.stock.getOrDefault(itemKey, 0) - this.claimed.getOrDefault(itemKey, 0));
        }

        private int claim(int itemKey, int amount) {
            int taken = Math.min(amount, this.available(itemKey));
            if (taken > 0) {
                this.claimed.mergeInt(itemKey, taken, Integer::sum);
                this.claimKeys.add(itemKey);
                this.claimAmounts.add(taken);
            }
            return taken;
        }

        private void rollbackTo(int mark) {
            for (int index = this.claimKeys.size() - 1; index >= mark; index--) {
                this.claimed.mergeInt(this.claimKeys.getInt(index), -this.claimAmounts.getInt(index), Integer::sum);
                this.claimKeys.removeInt(index);
                this.claimAmounts.removeInt(index);
            }
        }

        /** Re-takes the stock a kept-but-failed attempt describes, so the tree and the ledger agree. */
        private void reclaim(PlanNode node) {
            if (node.fromStock() > 0) {
                this.claim(node.itemKey(), node.fromStock());
            }
            for (PlanNode child : node.children()) {
                this.reclaim(child);
            }
        }
    }

    private static IntList optionIdsOf(List<RecipeOption> options) {
        if (options.isEmpty()) {
            return IntList.of();
        }
        IntArrayList ids = new IntArrayList(options.size());
        for (RecipeOption option : options) {
            ids.add(option.optionId());
        }
        return ids;
    }

    private static int ceilDiv(int amount, int per) {
        return (amount + per - 1) / per;
    }
}
