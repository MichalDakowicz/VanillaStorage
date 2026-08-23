package vstorage.salvage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The Salvage Bench's return formula (OVERVIEW §4.14).
 *
 * <p>The first test here is roadmap item 3.13, and it is the reason this arithmetic is Minecraft-free at all.
 * §4.14 promises that <b>crafting then salvaging is a loss at every durability level, for every item</b> and says
 * that this is "a CI test, not a hope". So it is one, and it is exhaustive over the whole configurable space
 * rather than spot-checked at the defaults: every ingredient count up to a stack, every durability from empty to
 * full, every rounding mode, and efficiencies from zero through the clamp and past it.
 */
class SalvageMathTest {
    private static final double[] EFFICIENCIES = {0.0, 0.1, 0.5, 0.9, 0.99, 1.0, 2.0, 1_000.0};

    @Test
    @DisplayName("3.13 — crafting then salvaging is a loss at every durability level, for every item")
    void craftThenSalvageIsAlwaysALoss() {
        for (Rounding rounding : Rounding.values()) {
            for (double efficiency : EFFICIENCIES) {
                for (int count = 1; count <= 64; count++) {
                    for (int step = 0; step <= 100; step++) {
                        float fraction = step / 100.0F;
                        int returned = SalvageMath.materialReturn(count, fraction, efficiency, rounding);

                        assertTrue(
                                SalvageMath.isLoss(count, returned),
                                "returned " + returned + " of " + count + " at " + step + "%, "
                                        + rounding + ", efficiency " + efficiency);
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("the loss holds for a recipe whose output is more than one item")
    void lossHoldsForFractionalCost() {
        // One plank costs a quarter of a log; eight of something costing two logs each costs two. Both have to
        // stay strict losses, which is what the ceil-minus-one cap is for.
        for (Rounding rounding : Rounding.values()) {
            for (double efficiency : EFFICIENCIES) {
                double[] costs = {0.25, 0.5, 1.0 / 3.0, 1.0, 1.5, 2.0, 7.0 / 3.0};
                for (double cost : costs) {
                    int returned = SalvageMath.materialReturn(cost, 1.0F, efficiency, rounding);
                    assertTrue(
                            SalvageMath.isLoss(cost, returned),
                            "returned " + returned + " for a cost of " + cost + ", " + rounding);
                }
            }
        }
    }

    @Test
    @DisplayName("§4.14's worked example: an iron pickaxe is 1 ingot whole and none half-worn")
    void ironPickaxeMatchesTheSpec() {
        // "An iron pickaxe costs 3 ingots. Undamaged it salvages for 3 x 1.0 x 0.5 = 1.5 -> 1 ingot;
        //  half-worn, 3 x 0.5 x 0.5 = 0.75 -> 0."
        assertEquals(1, SalvageMath.materialReturn(3, 1.0F, 0.5, Rounding.FLOOR));
        assertEquals(0, SalvageMath.materialReturn(3, 0.5F, 0.5, Rounding.FLOOR));
    }

    @Test
    @DisplayName("efficiency is clamped below 1.0, whatever the config says")
    void efficiencyIsClamped() {
        assertEquals(SalvageMath.MAX_EFFICIENCY, SalvageMath.efficiency(1.0));
        assertEquals(SalvageMath.MAX_EFFICIENCY, SalvageMath.efficiency(4.5));
        assertEquals(0.0, SalvageMath.efficiency(-1.0));
        assertEquals(0.0, SalvageMath.efficiency(Double.NaN));
        assertEquals(0.5, SalvageMath.efficiency(0.5));
    }

    @Test
    @DisplayName("ceil rounding is generous but still cannot break even")
    void ceilIsStillALoss() {
        // The case the cap exists for: without it, ceil(1 x 1.0 x 0.99) would be 1 and one ingot would come back
        // whole forever.
        assertEquals(0, SalvageMath.materialReturn(1, 1.0F, 0.99, Rounding.CEIL));
        assertEquals(1, SalvageMath.materialReturn(2, 1.0F, 0.99, Rounding.CEIL));
        assertEquals(63, SalvageMath.materialReturn(64, 1.0F, 0.99, Rounding.CEIL));
    }

    @Test
    @DisplayName("round-to-nearest cannot break even either")
    void roundIsStillALoss() {
        assertEquals(0, SalvageMath.materialReturn(1, 1.0F, 0.99, Rounding.ROUND));
        assertFalse(SalvageMath.materialReturn(2, 1.0F, 0.99, Rounding.ROUND) >= 2);
    }

    @Test
    @DisplayName("a tier or trim material is returned whole, and is not what the invariant bounds")
    void fullReturnIsUnscaled() {
        assertEquals(1, SalvageMath.fullReturn(1));
        assertEquals(4, SalvageMath.fullReturn(4));
        assertEquals(0, SalvageMath.fullReturn(-3));
    }

    @Test
    @DisplayName("an item with no durability bar is whole, not broken")
    void undamageableIsWhole() {
        assertEquals(1.0F, SalvageMath.durabilityFraction(0, 0));
        assertEquals(1.0F, SalvageMath.durabilityFraction(37, 0));
        assertEquals(1.0F, SalvageMath.durabilityFraction(0, 250));
        assertEquals(0.0F, SalvageMath.durabilityFraction(250, 250));
        assertEquals(0.5F, SalvageMath.durabilityFraction(125, 250));
    }

    @Test
    @DisplayName("damage beyond the maximum is clamped rather than going negative")
    void overDamageIsClamped() {
        assertEquals(0.0F, SalvageMath.durabilityFraction(1_000, 250));
        assertEquals(0, SalvageMath.materialReturn(64, SalvageMath.durabilityFraction(1_000, 250), 0.99, Rounding.CEIL));
    }

    @Test
    @DisplayName("an unreadable rounding mode means floor, not a crash")
    void unknownRoundingFallsBack() {
        assertEquals(Rounding.FLOOR, Rounding.byName("nonsense"));
        assertEquals(Rounding.CEIL, Rounding.byName("ceil"));
        assertEquals(0, Rounding.FLOOR.apply(-4.0));
    }

    @Test
    @DisplayName("the scrap floor picks the cheapest ingredient the item cost more than one of")
    void scrapFloorPicksTheCheapestMultiCount() {
        // An iron pickaxe: three ingots and two sticks. The sticks are the cheaper of the two things a single
        // unit could honestly come back from, so a nearly-dead pickaxe gives a stick rather than an ingot.
        assertEquals(1, SalvageMath.scrapFloorIndex(new double[] {3.0, 2.0}));
        // Order does not decide it, cost does.
        assertEquals(0, SalvageMath.scrapFloorIndex(new double[] {2.0, 3.0}));
        // A tie goes to the first, so the answer is deterministic for a recipe with two equal ingredients.
        assertEquals(0, SalvageMath.scrapFloorIndex(new double[] {2.0, 2.0}));
    }

    @Test
    @DisplayName("the scrap floor refuses when a single unit would not be a loss")
    void scrapFloorRefusesWhenItWouldBreakEven() {
        // Flint and steel: one flint, one iron. Returning either is the whole cost back, so there is nothing
        // the bench can hand over and NO_YIELD is still the honest answer.
        assertEquals(-1, SalvageMath.scrapFloorIndex(new double[] {1.0, 1.0}));
        // A quarter of a log — a plank's share — is not a loss to round up to one either.
        assertEquals(-1, SalvageMath.scrapFloorIndex(new double[] {0.25}));
        assertEquals(-1, SalvageMath.scrapFloorIndex(new double[] {}));
    }

    @Test
    @DisplayName("whatever the scrap floor grants is still strictly less than the craft consumed")
    void scrapFloorIsAlwaysALoss() {
        for (double cost = 0.1; cost <= 64.0; cost += 0.1) {
            int index = SalvageMath.scrapFloorIndex(new double[] {cost});
            if (index >= 0) {
                assertTrue(SalvageMath.isLoss(cost, 1), "one unit back from a cost of " + cost);
            }
        }
    }
}
