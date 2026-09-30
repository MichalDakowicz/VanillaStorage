package vstorage.compat.jei;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.client.screen.ItemDropTarget;

/**
 * Dragging an item out of JEI and into one of our filters (OVERVIEW §9.3).
 *
 * <p>Round 4: <i>"everywhere where an item can be selected allow dragging from jei and searching with a list of
 * items in the network"</i>. Every filter in the mod was written by clicking an item in your own inventory — a
 * good gesture that cannot reach an item you are not carrying, which for a filter is most of the point.
 *
 * <p><b>One handler for every screen, because the screens agree on a seam rather than on a superclass.</b>
 * {@link ItemDropTarget} is a two-method interface in the client package that names nothing of JEI's; this class
 * is the only one that knows a recipe viewer exists. A per-screen handler each would have been three copies of
 * the same eight lines, and the fourth screen would have got a slightly different one.
 *
 * @param <T> the screen, offering drop zones itself or through an embedded terminal tab
 */
public class GhostFilterHandler<T extends Screen> implements IGhostIngredientHandler<T> {
    private final Function<T, List<ItemDropTarget.Zone>> zones;

    public GhostFilterHandler() {
        this(screen -> screen instanceof ItemDropTarget target ? target.itemDropZones() : List.of());
    }

    public GhostFilterHandler(Function<T, List<ItemDropTarget.Zone>> zones) {
        this.zones = zones;
    }

    @Override
    public <I> List<Target<I>> getTargetsTyped(T screen, ITypedIngredient<I> ingredient, boolean doStart) {
        // Items only. JEI drags fluids and modded ingredient types through the same handler, and a filter that
        // accepted a bucket of lava as "an item" would be storing something it can never match.
        ItemStack stack = ingredient.getItemStack().orElse(ItemStack.EMPTY);
        if (stack.isEmpty()) {
            return List.of();
        }

        ItemResource resource = ItemResource.of(stack);
        List<ItemDropTarget.Zone> zones = this.zones.apply(screen);
        List<Target<I>> targets = new ArrayList<>(zones.size());
        for (ItemDropTarget.Zone zone : zones) {
            targets.add(new Target<>() {
                @Override
                public Rect2i getArea() {
                    return zone.area();
                }

                @Override
                public void accept(I ignored) {
                    // The resource resolved above rather than the value handed back: I is the ingredient type's
                    // own value, and for the item type it is the same stack we already normalised. Re-deriving
                    // it here would mean casting a generic we deliberately did not constrain.
                    zone.accept().accept(resource);
                }
            });
        }
        return targets;
    }

    @Override
    public void onComplete() {
        // Nothing to undo. Every zone's action is one payload to the server, which either applies or does not;
        // there is no half-finished drag state on this side to clean up.
    }

    @Override
    public boolean shouldHighlightTargets() {
        return true;
    }
}
