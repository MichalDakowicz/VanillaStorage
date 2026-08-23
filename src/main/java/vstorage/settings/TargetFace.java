package vstorage.settings;

/**
 * Which face of its container an automation node reaches through (OVERVIEW §4.7).
 *
 * <p><b>Why this exists.</b> A node used to reach its container from exactly one side: the geometric opposite of
 * the way the node faces, which for a hopper-like container is the only sensible default. It is also the only
 * side a player cannot choose, and for a furnace that matters more than it sounds — vanilla maps a furnace's
 * three slots onto three faces, so the side you reach it from <em>is</em> the slot you get:
 *
 * <table border="1">
 *   <caption>Vanilla's own mapping, from {@code AbstractFurnaceBlockEntity.getSlotsForFace}</caption>
 *   <tr><th>Face</th><th>Furnace slot</th></tr>
 *   <tr><td>{@link #TOP}</td><td>the input — what gets smelted</td></tr>
 *   <tr><td>{@link #SIDE}</td><td>the fuel</td></tr>
 *   <tr><td>{@link #BOTTOM}</td><td>the result</td></tr>
 * </table>
 *
 * <p>A Stock Node placed against a furnace therefore fed its <em>fuel</em> slot and nothing else, whichever way
 * it was turned, because a node beside a furnace is reaching it from a horizontal face. Round 4 reported it as
 * "works but make it better by allowing to input into the top slot also", which is exactly right: holding 64
 * coal in a furnace is useful and holding 64 iron ore in one is the other half of the job.
 *
 * <p><b>Faces rather than slot numbers, deliberately.</b> The alternative — a slot index — would work for a
 * vanilla furnace and break for every modded smelter that numbers its slots differently. Faces are the contract
 * every container already implements for hoppers, so "the top" means the same thing to a blast furnace, a
 * modded crusher and a chest. A container that treats all its faces alike simply ignores the setting, which is
 * the honest outcome and the reason {@link #AUTO} stays the default.
 *
 * <p>Minecraft-free, like {@link RedstoneMode} and {@link vstorage.routing.ClusterMode}, so the mapping can be
 * reasoned about without a world. Turning a constant into a {@code Direction} is the block entity's job — that
 * is the one step that needs to know which way the node is pointing.
 */
public enum TargetFace {
    /**
     * The face the node is pointing at, which is what every node did before this setting existed.
     *
     * <p>Still the default, and still right for a chest, a barrel, a drawer or anything else with one inventory:
     * asking a player to choose a face before their Import Node will empty a chest would be a setting standing
     * between them and the obvious behaviour.
     */
    AUTO("auto"),

    /** Straight down into the container's top. A furnace's input; a hopper's only way in. */
    TOP("top"),

    /** Horizontally, from the direction the node is on. A furnace's fuel slot. */
    SIDE("side"),

    /** Up into the container's underside, which is where a hopper pulls from. A furnace's result. */
    BOTTOM("bottom");

    private static final TargetFace[] VALUES = values();

    private final String serializedName;

    TargetFace(String serializedName) {
        this.serializedName = serializedName;
    }

    public String getSerializedName() {
        return this.serializedName;
    }

    /** The next one, for the screen's cycling button. */
    public TargetFace next() {
        return VALUES[(this.ordinal() + 1) % VALUES.length];
    }

    /**
     * The face with this name, or {@link #AUTO} if there is none.
     *
     * <p>Falling back rather than throwing, for the same reason {@link Rounding#byName} does: this is read from
     * saved data and from Config Cards that may predate the setting, and "behave as you always did" is the only
     * safe answer to a name from the future.
     */
    public static TargetFace byName(String name) {
        for (TargetFace face : VALUES) {
            if (face.serializedName.equals(name)) {
                return face;
            }
        }
        return AUTO;
    }

    /** The translation key the node screen shows for this face. */
    public String translationKey() {
        return "gui.vstorage.node.face." + this.serializedName;
    }
}
