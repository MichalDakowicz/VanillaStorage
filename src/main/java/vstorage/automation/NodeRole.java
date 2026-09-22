package vstorage.automation;

import net.minecraft.util.StringRepresentable;
import vstorage.settings.ItemFilter;

/**
 * Which of the three automation nodes a block is (OVERVIEW §4.7).
 *
 * <p>One block class covers all three, because the difference between them is four lines of behaviour and not
 * four hundred: they share the frame, the facing, the filter, the redstone modes and the rate. What the role
 * actually decides is listed here rather than scattered through the block entity.
 *
 * <p><b>The important asymmetry is what an empty filter means.</b> It is not a stylistic choice:
 *
 * <ul>
 *   <li>An <b>Import Node</b> with no filter takes whatever the container in front of it holds. That is a
 *       hopper, and a hopper that needed configuring before it did anything would be a worse hopper.</li>
 *   <li>An <b>Export Node</b> with no filter does <em>nothing</em>. The other reading — push anything the
 *       network holds into that chest — is how a player empties their entire base into one barrel by placing a
 *       block, and no amount of undo gets the sort order back. §5.6's "reject, never void" has a sibling here:
 *       never act on an instruction nobody gave.</li>
 *   <li>A <b>Stock Node</b> with no filter likewise does nothing, and it only ever reads the filter's explicit
 *       item entries: "keep 64 of this here" needs a specific item, and {@code #logs} does not name one.</li>
 * </ul>
 */
public enum NodeRole implements StringRepresentable {
    /** Pulls from the container it faces into the network. */
    IMPORT("import"),

    /** Pushes filtered network items into the container it faces. */
    EXPORT("export"),

    /** Keeps a set amount of each listed item in the container it faces. */
    STOCK("stock");

    private final String serializedName;

    NodeRole(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    /** The block and item registry name, and the stem of every translation key the role owns. */
    public String blockName() {
        return this.serializedName + "_node";
    }

    /** The registry name of the same role's slim form (OVERVIEW §4.16). */
    public String cableName() {
        return this.serializedName + "_cable";
    }

    /** Whether this role may act at all with the filter it has been given. */
    public boolean canActOn(ItemFilter filter) {
        return this == IMPORT || !filter.isEmpty();
    }

    /** Whether the role can express itself through a {@code #tag} or {@code @mod} entry, or needs real items. */
    public boolean acceptsPatternEntries() {
        return this != STOCK;
    }
}
