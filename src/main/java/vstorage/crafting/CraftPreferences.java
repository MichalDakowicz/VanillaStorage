package vstorage.crafting;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;

/**
 * Which recipe a player prefers for an item (OVERVIEW §4.6).
 *
 * <p>§4.6 asks for the alternative chips to be remembered — "click to choose the path; choices are remembered
 * per player as preferences for next time" — so this is that memory, saved on the player.
 *
 * <p><b>Keyed by identifiers, not by the planner's integer keys.</b> The planner's option ids are built by
 * scanning the loaded recipes and are therefore only meaningful for one recipe set: a preference stored as an
 * option id would silently mean a different recipe after any datapack change. A recipe's identifier
 * ({@code minecraft:oak_planks}) means the same thing forever, which is what a saved preference has to.
 */
public record CraftPreferences(Map<Identifier, Identifier> byItem) {
    public static final CraftPreferences EMPTY = new CraftPreferences(Map.of());

    /**
     * A {@link MapCodec} rather than a {@link Codec}, because that is what a data attachment takes: the
     * attachment writes its fields into the block of NBT it is given rather than owning a tag of its own.
     */
    public static final MapCodec<CraftPreferences> CODEC = Codec.unboundedMap(Identifier.CODEC, Identifier.CODEC)
            .fieldOf("by_item")
            .xmap(CraftPreferences::new, CraftPreferences::byItem);

    public CraftPreferences {
        byItem = Map.copyOf(byItem);
    }

    /** The recipe this player prefers for an item, or {@code null}. */
    public Identifier forItem(Identifier item) {
        return this.byItem.get(item);
    }

    /**
     * Records a choice.
     *
     * <p>Choosing the recipe that was already preferred clears the preference instead of re-storing it, so the
     * chips are a toggle: clicking the highlighted one goes back to letting the planner decide.
     */
    public CraftPreferences with(Identifier item, Identifier recipe) {
        Map<Identifier, Identifier> updated = new HashMap<>(this.byItem);
        if (recipe.equals(updated.get(item))) {
            updated.remove(item);
        } else {
            updated.put(item, recipe);
        }
        return new CraftPreferences(updated);
    }
}
