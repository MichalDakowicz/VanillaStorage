package vstorage.crafting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What the four Artisan Bench slots add up to (OVERVIEW §4.6). */
class UpgradeSetTest {
    @Test
    @DisplayName("a bare bench does one-step crafts, whatever the server's depth cap says")
    void noSubRecipeMeansDepthOne() {
        assertEquals(1, UpgradeSet.NONE.maxDepth(16));
        assertEquals(1, UpgradeSet.NONE.maxDepth(6));
    }

    @Test
    @DisplayName("the Sub-recipe Upgrade hands depth over to the server config")
    void subRecipeUnlocksConfiguredDepth() {
        UpgradeSet set = UpgradeSet.NONE.plus(CraftingUpgrade.SUB_RECIPE, 1);
        assertEquals(6, set.maxDepth(6));
        assertEquals(16, set.maxDepth(16));
    }

    @Test
    @DisplayName("a server that configured depth 0 still gets a working bench, not a broken one")
    void depthNeverFallsBelowOne() {
        UpgradeSet set = UpgradeSet.NONE.plus(CraftingUpgrade.SUB_RECIPE, 1);
        assertEquals(1, set.maxDepth(0));
    }

    @Test
    @DisplayName("speed runs 20, 12, 8, 4 and stops there")
    void speedLadder() {
        assertEquals(20, UpgradeSet.NONE.stepTicks());
        assertEquals(12, UpgradeSet.NONE.plus(CraftingUpgrade.SPEED, 1).stepTicks());
        assertEquals(8, UpgradeSet.NONE.plus(CraftingUpgrade.SPEED, 2).stepTicks());
        assertEquals(4, UpgradeSet.NONE.plus(CraftingUpgrade.SPEED, 3).stepTicks());
    }

    @Test
    @DisplayName("a fourth speed upgrade cannot make a step time negative")
    void speedIsClamped() {
        UpgradeSet set = UpgradeSet.NONE.plus(CraftingUpgrade.SPEED, 9);
        assertEquals(3, set.speed());
        assertEquals(4, set.stepTicks());
    }

    @Test
    @DisplayName("every non-speed upgrade tops out at one")
    void singleUseUpgradesAreClamped() {
        for (CraftingUpgrade upgrade : CraftingUpgrade.all()) {
            if (upgrade == CraftingUpgrade.SPEED) {
                continue;
            }
            assertEquals(1, UpgradeSet.NONE.plus(upgrade, 5).count(upgrade), upgrade.name());
        }
    }

    @Test
    @DisplayName("count answers what plus wrote, for every upgrade")
    void countMatchesPlus() {
        for (CraftingUpgrade upgrade : CraftingUpgrade.all()) {
            assertEquals(1, UpgradeSet.NONE.plus(upgrade, 1).count(upgrade), upgrade.name());
            assertEquals(0, UpgradeSet.NONE.count(upgrade), upgrade.name());
        }
    }

    @Test
    @DisplayName("bulk raises the job cap and turns queueing on together")
    void bulkDoesBothThings() {
        assertEquals(64, UpgradeSet.NONE.itemsPerJob(64, 1024));
        assertFalse(UpgradeSet.NONE.queuesJobs());

        UpgradeSet bulk = UpgradeSet.NONE.plus(CraftingUpgrade.BULK, 1);
        assertEquals(1024, bulk.itemsPerJob(64, 1024));
        assertTrue(bulk.queuesJobs());
    }

    @Test
    @DisplayName("a bulk cap set below the ordinary one never shrinks a job")
    void bulkNeverLowersTheCap() {
        UpgradeSet bulk = UpgradeSet.NONE.plus(CraftingUpgrade.BULK, 1);
        assertEquals(64, bulk.itemsPerJob(64, 16));
    }

    @Test
    @DisplayName("workstation steps need the upgrade and the server's permission")
    void workstationNeedsBothGates() {
        UpgradeSet fitted = UpgradeSet.NONE.plus(CraftingUpgrade.WORKSTATION, 1);
        assertTrue(fitted.workstationSteps(true));
        assertFalse(fitted.workstationSteps(false), "a server may forbid it whatever is in the bench");
        assertFalse(UpgradeSet.NONE.workstationSteps(true));
    }

    @Test
    @DisplayName("two benches pool their upgrades, and the pool is still clamped")
    void mergePoolsAndClamps() {
        UpgradeSet a = UpgradeSet.NONE.plus(CraftingUpgrade.SUB_RECIPE, 1).plus(CraftingUpgrade.SPEED, 2);
        UpgradeSet b = UpgradeSet.NONE.plus(CraftingUpgrade.SPEED, 2).plus(CraftingUpgrade.BULK, 1);

        UpgradeSet merged = a.merge(b);

        assertEquals(3, merged.speed(), "four speed upgrades across two benches are still three");
        assertEquals(1, merged.subRecipe());
        assertEquals(1, merged.bulk());
        assertTrue(merged.queuesJobs());
    }

    @Test
    @DisplayName("an empty set knows it is empty; anything in it does not")
    void emptiness() {
        assertTrue(UpgradeSet.NONE.isEmpty());
        assertFalse(UpgradeSet.NONE.plus(CraftingUpgrade.SPEED, 1).isEmpty());
    }
}
