package vstorage.salvage;

/**
 * Why the bench will not take something (OVERVIEW §4.14, §4.15).
 *
 * <p>An enum rather than a boolean, because §4.14's whole argument is that a refusal has to be <em>legible</em>:
 * "2 items skipped: enchanted" is a sentence a player can act on, and "cannot salvage" is not. Each constant is
 * one line of the spec, and the screen turns it into that sentence through
 * {@code gui.vstorage.salvage.refusal.<name>}.
 *
 * <p>Minecraft-free so it can travel on the wire and be reasoned about in tests. {@link #NONE} is here rather
 * than being modelled as an absent value: an outcome always has a verdict, and an {@code Optional} that is empty
 * in the good case reads backwards at every call site.
 */
public enum SalvageRefusal {
    /** Nothing wrong with it. */
    NONE("none"),

    /** {@code salvageBench.enabled = false} — the block is inert (§4.14). */
    DISABLED("disabled"),

    /** In {@code vstorage:unsalvageable}: an irreplaceable, or a pack author's decision (§4.14). */
    UNSALVAGEABLE("unsalvageable"),

    /** Enchanted. "Use a grindstone first" — the bench never destroys an enchantment (§4.14). */
    ENCHANTED("enchanted"),

    /** Renamed. A name is work someone did; the bench does not eat it (§4.14). */
    RENAMED("renamed"),

    /** Trimmed, and this is an automated pass. Manual salvage returns the trim in full instead (§4.14). */
    TRIMMED("trimmed"),

    /** No crafting recipe, so there are no materials to name (§4.14). */
    NO_RECIPE("no_recipe"),

    /** Its recipe returns nothing at this durability. Refused rather than consumed for zero. */
    NO_YIELD("no_yield"),

    /** Undamaged, and this is an automated pass: a loot pipeline that ate new gear would be a trap (§4.14). */
    NOT_DAMAGED("not_damaged"),

    /** Holds items. Salvaging a container would destroy what is inside it (§4.14, §4.15). */
    HAS_CONTENTS("has_contents"),

    /** Has upgrades installed, which must be removed first (§4.15). */
    HAS_UPGRADES("has_upgrades"),

    /** Pinned by a keep list or {@code vstorage:never_deposit} (§7, §4.14). */
    KEPT("kept"),

    /** Above the automation durability threshold: still too good to scrap (§4.14). */
    ABOVE_THRESHOLD("above_threshold"),

    /** Uncraft mode, and no {@code vstorage:uncraft} chain names this item (§4.15). */
    NO_CHAIN("no_chain"),

    /** A backpack, and this is an automated pass: §4.15 is manual-only, always (§4.14). */
    MANUAL_ONLY("manual_only"),

    /** A preview warning, not a resolver refusal: confirmed manual Uncraft will unload this backpack first. */
    CONTENTS_WILL_BE_EMPTIED("contents_will_be_emptied"),

    /** Its inventory belongs to a shared group rather than this physical item. */
    LINKED_STORAGE("linked_storage"),

    /** Preview warning: confirmed manual salvage uses a linked grindstone before consuming the item. */
    ENCHANTMENTS_WILL_BE_REMOVED("enchantments_will_be_removed"),
    RESERVED("reserved");

    private static final SalvageRefusal[] VALUES = values();

    private final String serializedName;

    SalvageRefusal(String serializedName) {
        this.serializedName = serializedName;
    }

    public String getSerializedName() {
        return this.serializedName;
    }

    /** Whether this verdict lets the item through. */
    public boolean allowed() {
        return this == NONE;
    }

    /** The translation key the screen shows for this refusal. */
    public String translationKey() {
        return "gui.vstorage.salvage.refusal." + this.serializedName;
    }

    public static SalvageRefusal byName(String name) {
        for (SalvageRefusal refusal : VALUES) {
            if (refusal.serializedName.equals(name)) {
                return refusal;
            }
        }
        return NONE;
    }
}
