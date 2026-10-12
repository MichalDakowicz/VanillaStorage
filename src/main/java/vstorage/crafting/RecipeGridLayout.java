package vstorage.crafting;

/** Recipe placement and JEI display use different cells in their 3×3 grids (OVERVIEW §9.3). */
public final class RecipeGridLayout {
    private RecipeGridLayout() {}

    public static int terminalSlot(int index, int width) {
        if (index < 0 || width < 1 || width > 3 || index / width >= 3) return -1;
        return index / width * 3 + index % width;
    }

    /** Mirrors JEI's ICraftingGridHelper placement, including its compact shapeless square. */
    public static int displaySlot(int index, int width, int height, int ingredientCount) {
        if (width <= 0 || height <= 0) {
            width = height = ingredientCount > 4 ? 3 : ingredientCount > 1 ? 2 : 1;
        }
        if (width == 1) return height == 1 ? 4 : index * 3 + 1;
        if (height == 1) return index + 3;
        if (width == 2) return terminalSlot(index, width);
        return height == 2 ? index + 3 : index;
    }
}
