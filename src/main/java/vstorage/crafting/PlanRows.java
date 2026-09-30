package vstorage.crafting;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.network.sync.PlanEntry;

/**
 * Turns a plan into the rows a screen draws (OVERVIEW §4.6).
 *
 * <p>The only place the planner's integer keys become items and its option ids become recipe identifiers. Kept
 * apart from both the planner (which must stay Minecraft-free) and the menu (which has enough to do), because it
 * is the seam where the two numbering systems meet and a mistake here is a diagram naming the wrong item.
 */
public final class PlanRows {
    private PlanRows() {}

    /** The tree, pre-order with a depth on each row: the order it is read in, top to bottom. */
    public static List<PlanEntry> flatten(PlanNode root, VanillaRecipeIndex index) {
        List<PlanEntry> rows = new ArrayList<>();
        emit(root, 0, index, rows);
        return rows;
    }

    private static void emit(PlanNode node, int depth, VanillaRecipeIndex index, List<PlanEntry> rows) {
        Item item = VanillaRecipeIndex.itemOf(node.itemKey());
        if (item != null) {
            rows.add(new PlanEntry(
                    depth,
                    ItemResource.of(item),
                    node.needed(),
                    node.fromStock(),
                    node.toCraft(),
                    node.status(),
                    recipeIdOrNone(index, node.optionId()),
                    chipsFor(node, index)));
        }
        for (PlanNode child : node.children()) {
            emit(child, depth + 1, index, rows);
        }
    }

    /**
     * The alternative chips for one row (§4.6).
     *
     * <p>Only where there is a genuine choice: a single-recipe item gets no chips, because a chip you cannot
     * click is a control that lies. Each chip is named after its option's label item — "planks from birch log" —
     * and the in-stock count the player sees beside it is filled in client-side from the terminal's own list.
     */
    private static List<PlanEntry.Chip> chipsFor(PlanNode node, VanillaRecipeIndex index) {
        IntList options = node.options();
        if (options.size() <= 1) {
            return List.of();
        }

        List<PlanEntry.Chip> chips = new ArrayList<>(options.size());
        for (int position = 0; position < options.size(); position++) {
            int optionId = options.getInt(position);
            Identifier recipe = index.recipeIdOf(optionId);
            if (recipe == null) {
                continue;
            }
            Item label = labelItemOf(index, node.itemKey(), optionId);
            if (label == null) {
                continue;
            }
            chips.add(new PlanEntry.Chip(recipe, ItemResource.of(label)));
        }
        return chips;
    }

    private static @Nullable Item labelItemOf(VanillaRecipeIndex index, int itemKey, int optionId) {
        for (RecipeOption option : index.allOptionsFor(itemKey)) {
            if (option.optionId() == optionId) {
                return VanillaRecipeIndex.itemOf(option.labelItem());
            }
        }
        return null;
    }

    private static Identifier recipeIdOrNone(VanillaRecipeIndex index, int optionId) {
        if (optionId == PlanNode.NO_OPTION) {
            return PlanEntry.NO_RECIPE;
        }
        Identifier recipe = index.recipeIdOf(optionId);
        return recipe == null ? PlanEntry.NO_RECIPE : recipe;
    }

    /**
     * How much of each item a plan takes off the shelf, by item key.
     *
     * <p>Used to work out whether running the plan would break an item reserve (§5.3), which is a question about
     * the total across the whole tree rather than about any one node.
     */
    public static Int2IntMap stockDraw(PlanNode root) {
        Int2IntMap draw = new Int2IntOpenHashMap();
        accumulate(root, draw);
        return draw;
    }

    private static void accumulate(PlanNode node, Int2IntMap draw) {
        if (node.fromStock() > 0) {
            draw.mergeInt(node.itemKey(), node.fromStock(), Integer::sum);
        }
        for (PlanNode child : node.children()) {
            accumulate(child, draw);
        }
    }
}
