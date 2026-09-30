package vstorage.client.screen;

import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.transfer.item.ItemResource;

/** A terminal host that can plan an item selected in a recipe viewer, without owning that item. */
public interface AutocraftTarget extends ItemDropTarget {
    boolean autocraftActive();

    /** Queues a preview; the player still starts the job with the planner's Craft button. */
    void requestAutocraft(ItemResource resource, Identifier recipe);
}
