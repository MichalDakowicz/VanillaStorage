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
 * config says, an ingredient never comes back whole. With the default floor-and-a-half it never bites (three
 * ingots at full durability is already one), and it is the reason the invariant is a property of this class
 * rather than of a particular config file.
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

    /** §4.14's default. Half of what you put in, before durability is even considered. */
    public static final double DEFAULT_EFFICIENCY = 0.5;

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
        if (consumed <= 0.0) {
            return 0;
        }
        double fraction = Math.clamp(durabilityFraction, 0.0F, 1.0F);
        double raw = consumed * fraction * efficiency(configuredEfficiency);
        // The loss invariant, as one clamp, and ceil-minus-one is what makes it right for a fractional cost
        // too: a quarter of a log caps at nothing, and two logs' worth caps at one.
        int cap = (int) Math.ceil(consumed) - 1;
        return Math.clamp(rounding.apply(raw), 0, Math.max(0, cap));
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
     * The invariant, as a predicate.
     *
     * <p>Used by the CI test in both directions: {@code returned} must be a strict loss against what the craft
     * consumed. Kept here rather than only in the test so that any future caller can assert it too.
     */
    public static boolean isLoss(double consumed, int returned) {
        return consumed <= 0.0 ? returned <= 0 : returned < consumed;
    }
}
