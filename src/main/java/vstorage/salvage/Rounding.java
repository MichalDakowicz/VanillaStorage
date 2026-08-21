package vstorage.salvage;

/**
 * How a fractional material return becomes a whole item (OVERVIEW §4.14).
 *
 * <p>Minecraft-free, like {@link vstorage.settings.RedstoneMode} and {@link vstorage.routing.ClusterMode}, and
 * for the same reason: this is arithmetic that decides whether a feature is exploitable, so it is worth testing
 * without a world. The codec that puts it in the config is a plain string in {@link vstorage.config.VSConfig}.
 *
 * <p>Floor is the default because it is the only one that needs no defending. The other two exist because a pack
 * author may want a bench that feels generous, and {@link SalvageMath} keeps <em>all three</em> honest by
 * capping the result below the input — which is what stops {@link #CEIL} from turning one ingot into one ingot
 * forever.
 */
public enum Rounding {
    /** Round down. 0.75 of an ingot is no ingot. */
    FLOOR("floor"),

    /** Round to nearest, halves up. */
    ROUND("round"),

    /** Round up, so any fraction at all is one item. Still bounded by the loss invariant. */
    CEIL("ceil");

    private static final Rounding[] VALUES = values();

    private final String serializedName;

    Rounding(String serializedName) {
        this.serializedName = serializedName;
    }

    public String getSerializedName() {
        return this.serializedName;
    }

    /** The mode with this serialized name, or {@link #FLOOR} if there is none. */
    public static Rounding byName(String name) {
        for (Rounding rounding : VALUES) {
            if (rounding.serializedName.equals(name)) {
                return rounding;
            }
        }
        return FLOOR;
    }

    /**
     * Whether a string names a mode.
     *
     * <p>Separate from {@link #byName} because the two questions have different right answers: a <em>read</em>
     * of a mangled config value should carry on with {@link #FLOOR}, while the config spec's validator has to be
     * able to say "that is not one of these" so NeoForge replaces it with the default. Null is not a name, and
     * saying so here rather than in a collection's {@code contains} is what stops a config file that predates
     * this section from crashing the server — see the note in {@code VSConfig}.
     */
    public static boolean isName(String name) {
        if (name == null) {
            return false;
        }
        for (Rounding rounding : VALUES) {
            if (rounding.serializedName.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Applies this rounding. Negative inputs are not a thing a return can be, so they come out zero. */
    public int apply(double value) {
        if (value <= 0.0) {
            return 0;
        }
        return switch (this) {
            case FLOOR -> (int) Math.floor(value);
            case ROUND -> (int) Math.round(value);
            case CEIL -> (int) Math.ceil(value);
        };
    }
}
