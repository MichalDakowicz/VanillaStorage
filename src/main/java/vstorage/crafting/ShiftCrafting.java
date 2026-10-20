package vstorage.crafting;

/** Output-count limits shared by terminal and backpack shift-crafting (OVERVIEW §4.5, §9.1). */
public final class ShiftCrafting {
    private ShiftCrafting() {}

    /** Whole recipe runs only: a three-item result stops at 63, never spills into a second stack. */
    public static int limit(int outputCount, int stackSize, boolean maximum) {
        if (outputCount <= 0 || stackSize <= 0) return 0;
        // Bulk remains bounded per packet even against a network containing millions of ingredients (§10).
        return maximum ? 64 : Math.min(64, stackSize / outputCount);
    }
}
