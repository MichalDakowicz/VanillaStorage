package vstorage.salvage;

/**
 * The Salvage Bench's return formula (OVERVIEW §4.14).
 *
 * <p>Minecraft-free on purpose. §4.14 promises that <b>crafting then salvaging is a loss at every durability
 * level, for every item</b>, and calls that a CI test rather than a hope — so the arithmetic that has to hold
 * that promise lives where a test can hit every count, every durability and every rounding mode in a
 * millisecond, without a world. {@link SalvageResolver} is the half that knows what a recipe is.
 *
 * <p>The formula from §4.14, and one clamp it does not spell out:
 *
 * <pre>
 * return = count × durabilityFraction × efficiency, rounded per config
 * </pre>
 *
 * <p>Rounding is configurable, and {@code ceil} with an efficiency near 1 would hand back exactly what a craft
 * consumed — one ingot in, one ingot out, forever. So the last step is a cap at {@code count − 1}: whatever the
 * config says, an ingredient never comes back whole. With the default floor at three quarters it never bites
 * (efficiency is below one, so floor is already below the cost), and it is the reason the invariant is a property
 * of this class rather than of a particular config file. Returns are counted in the material's smallest unit —
 * nuggets, for an ingot — before any of that happens; see {@link #partsReturn}.
 *
 * <p><b>Tier and trim materials do not go through this at all.</b> §4.14 returns those in full because vanilla
 * cannot recover them and scaling them would read as a punishment; they were never <em>consumed</em> by the
 * craft in the sense the formula is about, so they are not part of what the formula bounds. See
 * {@link #fullReturn}.
 */
public final class SalvageMath {
    /**
     * The most efficient a bench may be, whatever the config says.
     *
     * <p>§4.14: "{@code efficiency < 1.0} is enforced in code; setting it to 1 or higher clamps to 0.99."
     */
    public static final double MAX_EFFICIENCY = 0.99;

    /**
     * §4.14's default: three quarters of what you put in, before durability is considered.
     *
     * <p>It was a half, and at a half the bench paid out so little that it read as broken rather than lossy — an
     * undamaged iron pickaxe was one ingot, and a worn one was a stick. The report that raised it asked for
     * "more than is returned currently" in the same breath as nuggets, and the two are one change: a half
     * rounded in nuggets would already have returned more, but a bench whose best case is still half the
     * materials is not worth walking to. Nothing about the loss promise depends on this number — the cap in
     * {@link #partsReturn} does — so raising it costs no safety.
     */
    public static final double DEFAULT_EFFICIENCY = 0.75;

    /**
     * Slack for the cap, so a product that should be a whole number but came out a hair over it is still capped
     * below it. {@code (1.0 / 3.0) * 9} is not guaranteed to be exactly 3.0, and a cap computed as {@code ceil}
     * of 3.0000000000000004 would allow three ninths back from a cost of a third — an exact break-even, which is
     * the one thing the cap exists to rule out.
     */
    private static final double CAP_SLACK = 1.0e-9;

    private SalvageMath() {}

    /** The efficiency a bench will actually use, clamped into range. */
    public static double efficiency(double configured) {
        if (Double.isNaN(configured)) {
            return 0.0;
        }
        return Math.clamp(configured, 0.0, MAX_EFFICIENCY);
    }

    /**
     * How much of an item is left, as a fraction.
     *
     * <p>An item that cannot be damaged is whole by definition — a block of iron has no durability bar and
     * salvaging it should not be treated as salvaging a broken one.
     */
    public static float durabilityFraction(int damage, int maxDamage) {
        if (maxDamage <= 0) {
            return 1.0F;
        }
        int remaining = Math.clamp(maxDamage - damage, 0, maxDamage);
        return (float) remaining / (float) maxDamage;
    }

    /**
     * What one ingredient of a recipe returns.
     *
     * <p>{@code consumed} is a {@code double} rather than a count because a recipe's output is not always one
     * item: four planks from one log means a plank cost a quarter of a log, and salvaging a plank has to reason
     * about that quarter rather than about the whole log the recipe named. Callers therefore divide the
     * ingredient count by the recipe's output count before getting here.
     *
     * @param consumed             how much of this material one of the item cost
     * @param durabilityFraction   remaining durability, 0..1
     * @param configuredEfficiency the server's setting, clamped here rather than by the caller
     * @param rounding             the server's rounding mode
     * @return never negative, and always strictly less than {@code consumed} — see the class note on the cap
     */
    public static int materialReturn(
            double consumed, float durabilityFraction, double configuredEfficiency, Rounding rounding) {
        return partsReturn(consumed, durabilityFraction, configuredEfficiency, rounding, 1);
    }

    /**
     * What one ingredient returns, counted in the smallest unit the material comes in (§4.14).
     *
     * <p><b>Why parts.</b> Rounding a return to whole ingots threw away everything below one: three ingots at
     * half durability were 0.75 of an ingot, which floor rounding made nothing, and most worn gear came back
     * as a stick or not at all. An ingot is nine nuggets, so the same 0.75 is six nuggets. The formula is the
     * same one — it is only counted in a finer unit before it is rounded — so the rounding mode still means
     * what it says, and applying it once, at the finest unit, is what keeps floor, round and ceil comparable
     * with and without a nugget. The caller splits the answer back into whole items and parts.
     *
     * <p><b>The loss promise is unchanged, only finer.</b> The cap is one part below the whole cost: three
     * ingots can come back as at most 26 nuggets, never 27. With no smaller unit, {@code partsPerUnit} is one
     * and this is exactly the old whole-item cap.
     *
     * @param partsPerUnit how many of the material's smallest unit make one of it: nine for an ingot with a
     *                     nugget, one for anything without. Found from the recipes, never written down — see
     *                     {@link SalvageUnits}
     * @return the return in parts, never negative, and always strictly less than {@code consumed × partsPerUnit}
     */
    public static int partsReturn(
            double consumed,
            float durabilityFraction,
            double configuredEfficiency,
            Rounding rounding,
            int partsPerUnit) {
        if (consumed <= 0.0) {
            return 0;
        }
        double inParts = consumed * Math.max(1, partsPerUnit);
        double fraction = Math.clamp(durabilityFraction, 0.0F, 1.0F);
        double raw = inParts * fraction * efficiency(configuredEfficiency);
        return Math.clamp(rounding.apply(raw), 0, capInParts(inParts));
    }

    /**
     * The most parts a cost of {@code inParts} may return: one part below the whole, rounded up first.
     *
     * <p>Ceil-minus-one is what makes it right for a fractional cost too: a quarter of a log caps at nothing,
     * and two logs' worth caps at one.
     */
    private static int capInParts(double inParts) {
        return Math.max(0, (int) Math.ceil(inParts - CAP_SLACK) - 1);
    }

    /**
     * What a tier upgrade or trim material returns: all of it (§4.14).
     *
     * <p>A method rather than the caller writing {@code count}, so that "this one is deliberately not scaled" is
     * a thing the code says out loud at every call site.
     */
    public static int fullReturn(int count) {
        return Math.max(0, count);
    }

    /**
     * Which ingredient may be handed back as a single unit of scrap when the formula returned nothing at all.
     *
     * <p><b>Why this exists.</b> §4.14 used to refuse an item whose whole yield rounded to zero, with "Too worn
     * to return anything", and the fourth test round rejected that as a design: <i>"there should be no case as
     * such"</i>. It was also far more common than anyone had noticed. At the default half efficiency and floor
     * rounding, three iron ingots only survive rounding above about two-thirds durability, so nine of the ten
     * test pickaxes — and most real worn gear — hit it, and the bench looked broken rather than strict. The spec
     * changed with the report: a worn tool now always gives <em>something</em> back, even if it is one stick.
     *
     * <p><b>Why it does not break the loss promise.</b> §4.14's invariant is per-ingredient and strict:
     * {@code returned < consumed}. So the floor may only ever be granted for an ingredient the item consumed
     * <em>more than one</em> of, where returning a single unit is still a strict loss. Among those, the one with
     * the <b>smallest</b> consumption wins — the cheapest thing in the recipe, which for every vanilla tool is
     * the sticks. Handing back one of the three iron ingots instead would be a third of a pickaxe for a pickaxe
     * with 1% left, which is the opposite of what §4.14 is for.
     *
     * <p>If no ingredient qualifies — flint and steel is one flint and one iron, and a single unit of either
     * would be the whole cost back — there is genuinely nothing that can be returned without making the bench
     * profitable, and {@link SalvageRefusal#NO_YIELD} is still the honest answer. That is now a property of the
     * recipe rather than of the item's durability, which is the part that made it feel arbitrary.
     *
     * @param consumed how much of each ingredient one of the item cost, in recipe order
     * @return the index into {@code consumed} to grant one of, or {@code -1} when no grant would be a loss
     */
    public static int scrapFloorIndex(double[] consumed) {
        return scrapFloorIndex(consumed, new int[consumed.length]);
    }

    /**
     * The scrap floor, when some materials come in parts (§4.14).
     *
     * <p>The grant is now <b>one part</b> — a nugget where the material has one — and the choice is <b>the
     * smallest part first, then the cheapest ingredient</b>. Both halves of that are the old rule's own reason
     * carried one step further. The old rule gave one stick rather than one ingot so the floor could not become
     * a third of a pickaxe's iron; a nugget is a twenty-seventh of it, so a nearly-dead iron pickaxe gives a
     * nugget. It also stops the floor being worth more than the formula just below it: a 1% iron sword used
     * to get one whole ingot back from its floor while a 10% one got a nugget from the formula.
     *
     * <p>A material with a part also qualifies where its whole unit did not: one nugget back from an item that
     * cost one ingot is still a loss, so flint and steel is no longer refused. Where no ingredient has a part the
     * answer is exactly the old one — smallest consumption among those costing more than one — which is what
     * keeps a spent <em>diamond</em> pickaxe giving a stick rather than a diamond. Ranking a part below a whole
     * unit of a different material is a guess about value the recipes cannot confirm; it is a safe one, because
     * a part is by construction a fraction of something, and what it is a fraction of never comes back whole
     * from the floor.
     *
     * @param consumed     how much of each ingredient one of the item cost, in recipe order
     * @param partsPerUnit for each ingredient, how many parts make one unit; zero or one for "no smaller unit"
     * @return the index to grant one part of, or {@code -1} when no grant would be a loss
     */
    public static int scrapFloorIndex(double[] consumed, int[] partsPerUnit) {
        int best = -1;
        int bestParts = 0;
        for (int index = 0; index < consumed.length; index++) {
            double cost = consumed[index];
            int parts = index < partsPerUnit.length ? Math.max(1, partsPerUnit[index]) : 1;
            // The cap partsReturn applies, needing to allow at least one part: the same as needing the item to
            // have cost more than one part of this ingredient.
            if (capInParts(cost * parts) < 1) {
                continue;
            }
            if (best < 0 || parts > bestParts || (parts == bestParts && cost < consumed[best])) {
                best = index;
                bestParts = parts;
            }
        }
        return best;
    }

    /**
     * The invariant, as a predicate.
     *
     * <p>Used by the CI test in both directions: {@code returned} must be a strict loss against what the craft
     * consumed. Kept here rather than only in the test so that any future caller can assert it too.
     */
    public static boolean isLoss(double consumed, int returned) {
        return consumed <= 0.0 ? returned <= 0 : returned < consumed;
    }

    /** The invariant for a return counted in parts: {@code returnedParts / partsPerUnit < consumed}. */
    public static boolean isLoss(double consumed, int returnedParts, int partsPerUnit) {
        int parts = Math.max(1, partsPerUnit);
        // Compared in parts rather than by dividing, so a return one part short of the whole is not rounded into
        // a break-even by the division.
        return consumed <= 0.0 ? returnedParts <= 0 : returnedParts < consumed * parts - CAP_SLACK;
    }
}
