package vstorage.salvage;

import vstorage.crafting.PlanIngredient;
import vstorage.crafting.RecipeIndex;
import vstorage.crafting.RecipeOption;

/**
 * The smallest unit a salvaged material can come back in — an ingot's nugget (OVERVIEW §4.14).
 *
 * <p>Minecraft-free: it reads the planner's {@link RecipeIndex}, which is integer keys and counts, so the rule is
 * tested against a hand-built recipe set rather than a world.
 *
 * <p><b>Found from the recipes, never listed.</b> A table saying "iron ingot → iron nugget, nine" would be right
 * for vanilla and wrong for every mod that adds a metal, and the bench's whole claim (§4.14: "works for modded
 * tools with no per-item table") is that it needs no such table. So a part is recognised by the shape its
 * recipes have: <b>N of one item craft into one of the material, and one of the material crafts back into N of
 * that item.</b> That round trip is what a nugget is — a denomination of the same stuff — and requiring both
 * directions is what keeps out every recipe that merely looks like one:
 *
 * <ul>
 *   <li>four string make a block of wool, but wool does not craft back into string — string is not a part of
 *       wool, it was consumed by it;</li>
 *   <li>a log crafts into four planks, but that is one-to-many only: planks are a different thing made from the
 *       log, not a smaller log;</li>
 *   <li>two planks make four sticks, which is neither shape.</li>
 * </ul>
 *
 * <p>An iron block is nine ingots by the same rule, so a salvaged block's remainder comes back in ingots. Only one
 * step is taken: the remainder of a block is not further split into nuggets. Every damageable vanilla item is
 * made of ingots, gems, planks, sticks, string or leather, so one step covers what the bench sees; going deeper
 * would be a loop over the recipe graph for a case nothing reaches.
 */
public final class SalvageUnits {
    private SalvageUnits() {}

    /**
     * One material and the part it splits into.
     *
     * @param part    the smaller item, or the material itself when it has none
     * @param perUnit how many parts make one of the material; one when it has none
     */
    public record Part(int part, int perUnit) {
        public Part {
            perUnit = Math.max(1, perUnit);
        }

        /** Whether there is a smaller unit at all. */
        public boolean divides() {
            return this.perUnit > 1;
        }
    }

    /**
     * The smallest unit of a material, or the material itself.
     *
     * <p>Where several items round-trip with it, the finest wins — the most parts per unit — because the point
     * is to lose as little to rounding as possible. Vanilla never offers two.
     */
    public static Part partOf(RecipeIndex recipes, int material) {
        Part best = new Part(material, 1);
        for (RecipeOption compress : recipes.optionsFor(material)) {
            int part = singleItem(compress);
            if (part < 0 || part == material || compress.outputCount() != 1) {
                continue;
            }
            int perUnit = compress.ingredients().get(0).count();
            if (perUnit <= best.perUnit() || !splitsBack(recipes, part, material, perUnit)) {
                continue;
            }
            best = new Part(part, perUnit);
        }
        return best;
    }

    /** Whether one of {@code material} crafts into exactly {@code perUnit} of {@code part}. */
    private static boolean splitsBack(RecipeIndex recipes, int part, int material, int perUnit) {
        for (RecipeOption split : recipes.optionsFor(part)) {
            if (split.outputCount() != perUnit || split.ingredients().size() != 1) {
                continue;
            }
            PlanIngredient only = split.ingredients().get(0);
            // The split side may name its input through a tag that includes the material, so this asks whether
            // the material is one of the alternatives rather than the only one.
            if (only.count() == 1 && only.alternatives().contains(material)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The one item a recipe is made from, or {@code -1} if it takes more than one kind.
     *
     * <p>The compress side must name exactly one item. Nine of "anything in a tag" crafting into one ingot is not
     * a statement that each of them is a ninth of an ingot, and handing back a ninth of an ingot as an arbitrary
     * member of the tag would be inventing which one.
     */
    private static int singleItem(RecipeOption option) {
        if (option.ingredients().size() != 1) {
            return -1;
        }
        PlanIngredient only = option.ingredients().get(0);
        return only.alternatives().size() == 1 ? only.alternatives().getInt(0) : -1;
    }
}
