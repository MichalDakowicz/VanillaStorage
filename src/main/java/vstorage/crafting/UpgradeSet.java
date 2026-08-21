package vstorage.crafting;

/**
 * What an Artisan Bench has been given, and therefore what it can do (OVERVIEW §4.6).
 *
 * <p>Five counts and the handful of answers derived from them. Every one of those answers is arithmetic, which
 * is why this class knows nothing about Minecraft: "does depth 4 need a Sub-recipe Upgrade" and "is 20 ticks
 * really 4 ticks now" are exactly the questions a test should be able to ask without a world.
 *
 * <p><b>Counts are clamped on construction.</b> A bench with four Speed Upgrades in it is a bench with three,
 * because the third is where 20 ticks became 4 and there is nothing below that. Clamping here rather than at
 * every reader means a set loaded from an older save, or built from a bench somebody filled before the limit
 * existed, cannot make a step time negative.
 */
public record UpgradeSet(int subRecipe, int substitution, int speed, int bulk, int workstation) {
    /** A bench with nothing in it: one-step crafts, twenty ticks each, no substitutions. */
    public static final UpgradeSet NONE = new UpgradeSet(0, 0, 0, 0, 0);

    /**
     * Ticks per craft step, by Speed Upgrade count.
     *
     * <p>§4.6 fixes both ends — twenty ticks bare, four at three upgrades — and the two in between are chosen so
     * each upgrade is visibly worth having: the first is the biggest single jump, which is the one a player
     * decides whether to build.
     */
    private static final int[] STEP_TICKS = {20, 12, 8, 4};

    public UpgradeSet {
        subRecipe = Math.clamp(subRecipe, 0, CraftingUpgrade.SUB_RECIPE.maxUseful());
        substitution = Math.clamp(substitution, 0, CraftingUpgrade.SUBSTITUTION.maxUseful());
        speed = Math.clamp(speed, 0, CraftingUpgrade.SPEED.maxUseful());
        bulk = Math.clamp(bulk, 0, CraftingUpgrade.BULK.maxUseful());
        workstation = Math.clamp(workstation, 0, CraftingUpgrade.WORKSTATION.maxUseful());
    }

    public int count(CraftingUpgrade upgrade) {
        return switch (upgrade) {
            case SUB_RECIPE -> this.subRecipe;
            case SUBSTITUTION -> this.substitution;
            case SPEED -> this.speed;
            case BULK -> this.bulk;
            case WORKSTATION -> this.workstation;
        };
    }

    public UpgradeSet plus(CraftingUpgrade upgrade, int amount) {
        return switch (upgrade) {
            case SUB_RECIPE -> new UpgradeSet(
                    this.subRecipe + amount, this.substitution, this.speed, this.bulk, this.workstation);
            case SUBSTITUTION -> new UpgradeSet(
                    this.subRecipe, this.substitution + amount, this.speed, this.bulk, this.workstation);
            case SPEED -> new UpgradeSet(
                    this.subRecipe, this.substitution, this.speed + amount, this.bulk, this.workstation);
            case BULK -> new UpgradeSet(
                    this.subRecipe, this.substitution, this.speed, this.bulk + amount, this.workstation);
            case WORKSTATION -> new UpgradeSet(
                    this.subRecipe, this.substitution, this.speed, this.bulk, this.workstation + amount);
        };
    }

    /**
     * The union of two benches' upgrades.
     *
     * <p>§4.6 puts the upgrades in a bench and does not say how many benches a network may have, and inventing a
     * second "exactly one of these" rule — the hub already owns that idea (§3.3) — would be a conflict warning
     * nobody asked for. So several benches simply pool what they have, and the clamp in the constructor stops
     * three benches with a Speed Upgrade each from becoming a four-tick step by accident.
     */
    public UpgradeSet merge(UpgradeSet other) {
        return new UpgradeSet(
                this.subRecipe + other.subRecipe,
                this.substitution + other.substitution,
                this.speed + other.speed,
                this.bulk + other.bulk,
                this.workstation + other.workstation);
    }

    // -------------------------------------------------------- what it can do

    /**
     * How deep the planner may resolve.
     *
     * <p>One without a Sub-recipe Upgrade, which is the whole gate of §4.6: a bare bench crafts what it has the
     * ingredients for and says "you are missing planks", rather than quietly building a tree.
     */
    public int maxDepth(int configuredMaxDepth) {
        return this.subRecipe > 0 ? Math.max(1, configuredMaxDepth) : 1;
    }

    /** Ticks one craft step takes. */
    public int stepTicks() {
        return STEP_TICKS[this.speed];
    }

    /** Whether the planner may pick an alternative path itself instead of stopping to ask (§4.6). */
    public boolean substitutes() {
        return this.substitution > 0;
    }

    /** The per-job item cap: the ordinary one, or the Bulk one. */
    public int itemsPerJob(int baseCap, int bulkCap) {
        return this.bulk > 0 ? Math.max(baseCap, bulkCap) : baseCap;
    }

    /** Whether jobs may queue and keep running while the player walks away (§4.6, Bulk). */
    public boolean queuesJobs() {
        return this.bulk > 0;
    }

    /**
     * Whether the planner may use a Tool Link workstation as a step.
     *
     * <p>Two gates, and both have to be open: the upgrade, and the server's {@code allowWorkstationSteps}. The
     * feature itself is Phase 4 (§4.10), so this answers a question nothing asks yet — which is the right shape
     * for it to be in when the Tool Link lands.
     */
    public boolean workstationSteps(boolean allowedByConfig) {
        return allowedByConfig && this.workstation > 0;
    }

    public boolean isEmpty() {
        return this.equals(NONE);
    }
}
