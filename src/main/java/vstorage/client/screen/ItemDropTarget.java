package vstorage.client.screen;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.Rect2i;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * A screen with somewhere an item can be dropped into (OVERVIEW §9.3).
 *
 * <p>Round 4 asked for this: <i>"everywhere where an item can be selected allow dragging from jei and searching
 * with a list of items in the network"</i>. This is the dragging half. Every filter in the mod is written by
 * clicking an item in your own inventory, which is a good gesture and cannot reach an item you are not carrying —
 * and a filter is exactly the place you want an item you have never held.
 *
 * <p><b>Nothing here names JEI, deliberately.</b> A screen says where its drop zones are and what to do with an
 * item dropped in one; {@code compat/jei/GhostFilterHandler} is the only class that knows a recipe viewer exists,
 * which keeps the soft dependency where §9.3 puts it. It also means the same zones are available to anything else
 * that ever wants them — a second recipe viewer, or a keybind.
 *
 * <p>The rectangles are in <b>screen</b> coordinates, because that is the space the drag is happening in.
 */
public interface ItemDropTarget {
    /**
     * One place an item may be dropped, and what happens when it is.
     *
     * <p>A consumer rather than a slot index, because these targets are not slots: a filter list, a reserve
     * table and an automation whitelist all want different things done with the same drop, and the screen is the
     * only thing that knows which.
     */
    record Zone(Rect2i area, Consumer<ItemResource> accept) {}

    /**
     * Where this screen currently accepts a dropped item.
     *
     * <p>Asked at the moment a drag starts, so it may depend on which tab is open and on whether the screen has
     * anything to apply the drop to. Returning an empty list is the correct answer for "not right now" — a zone
     * that accepted a drop and silently did nothing would be worse than no zone.
     */
    List<Zone> itemDropZones();
}
