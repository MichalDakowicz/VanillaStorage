package vstorage.crafting;

/**
 * The five Artisan Bench upgrades (OVERVIEW §4.6).
 *
 * <p>Minecraft-free, like {@link vstorage.routing.ClusterMode} and {@link vstorage.settings.RedstoneMode}: what
 * an upgrade <em>does</em> is arithmetic over an {@link UpgradeSet}, and that is worth testing without a world.
 * The items that carry them are registered elsewhere and found by this enum's serialized name.
 *
 * <p>{@link #maxUseful} is the honest part of the design. Only the Speed upgrade stacks, and it stacks exactly
 * three times; a second Sub-recipe Upgrade does nothing at all, so the bench refuses it rather than accepting a
 * slot's worth of decoration.
 */
public enum CraftingUpgrade {
    /** Unlocks tree depth beyond one step — i.e. the whole multi-step planner. */
    SUB_RECIPE("sub_recipe", 1),

    /** Auto-picks an alternative path when the preferred one is short, instead of stopping to ask. */
    SUBSTITUTION("substitution", 1),

    /** Cuts per-step craft time. Three is the ceiling, and three is where 20 ticks becomes 4. */
    SPEED("speed", 3),

    /** Raises the per-job item cap, and lets jobs queue while you walk away. */
    BULK("bulk", 1),

    /** Lets the planner use Tool Link workstations as recipe steps (§4.10, Phase 4). */
    WORKSTATION("workstation", 1);

    private static final CraftingUpgrade[] VALUES = values();

    private final String serializedName;
    private final int maxUseful;

    CraftingUpgrade(String serializedName, int maxUseful) {
        this.serializedName = serializedName;
        this.maxUseful = maxUseful;
    }

    public String getSerializedName() {
        return this.serializedName;
    }

    /** The item and translation-key stem: {@code sub_recipe_upgrade}, and so on. */
    public String itemName() {
        return this.serializedName + "_upgrade";
    }

    /** How many of this upgrade change anything. Everything but Speed answers one. */
    public int maxUseful() {
        return this.maxUseful;
    }

    public static CraftingUpgrade[] all() {
        return VALUES.clone();
    }

    /** The upgrade with this serialized name, or {@code null}. */
    public static CraftingUpgrade byName(String name) {
        for (CraftingUpgrade upgrade : VALUES) {
            if (upgrade.serializedName.equals(name)) {
                return upgrade;
            }
        }
        return null;
    }
}
