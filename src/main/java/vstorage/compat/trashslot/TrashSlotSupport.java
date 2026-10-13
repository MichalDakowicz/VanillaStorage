package vstorage.compat.trashslot;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.blay09.mods.trashslot.api.event.RegisterTrashSlotContainerLayoutsEvent;
import net.blay09.mods.trashslot.api.layout.ScreenBoundsProvider;
import net.blay09.mods.trashslot.api.layout.Snap;
import net.blay09.mods.trashslot.api.layout.TrashContainerLayout;
import net.blay09.mods.trashslot.api.layout.TrashSlotAvailability;
import net.blay09.mods.trashslot.api.layout.TrashSlotContainerContext;
import net.blay09.mods.trashslot.client.TrashContainerLayoutManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import vstorage.menu.HubMenu;
import vstorage.registry.VSMenus;
import vstorage.settings.TerminalGeometry;

/** TrashSlot attaches its whole component to the actual inventory card, not a detached screen envelope (§7). */
public final class TrashSlotSupport {
    private TrashSlotSupport() {}

    /** Called only after a client-side ModList guard. Native registration repeats on resource reload. */
    public static void register() {
        RegisterTrashSlotContainerLayoutsEvent.EVENT.register(event -> {
            var layout = new InventoryLayout(TrashContainerLayoutManager.getDefaultLayout());
            event.registerLayout(VSMenus.TERMINAL.get(), layout);
            event.registerLayout(VSMenus.HUB.get(), layout);
            event.registerLayout(VSMenus.ARMORY_RACK.get(), layout);
            event.registerLayout(VSMenus.ARTISAN_BENCH.get(), layout);
        });
    }

    private record InventoryLayout(TrashContainerLayout fallback) implements TrashContainerLayout {
        @Override public List<Rect2i> getAllBounds(TrashSlotContainerContext context) {
            return List.of(bounds(context));
        }

        @Override public Optional<Rect2i> getBounds(TrashSlotContainerContext context, Identifier id) {
            return ScreenBoundsProvider.SCREEN_ID.equals(id) ? Optional.of(bounds(context)) : Optional.empty();
        }

        @Override public Optional<Snap> getSnap(TrashSlotContainerContext context, Identifier id) {
            return this.fallback.getSnap(context, id);
        }

        @Override public Map<Identifier, Snap> getSnaps(TrashSlotContainerContext context) {
            return this.fallback.getSnaps(context);
        }

        @Override public Optional<Snap> getDefaultSnap(TrashSlotContainerContext context) {
            return this.fallback.getDefaultSnap(context);
        }

        @Override public TrashSlotAvailability getAvailability() { return this.fallback.getAvailability(); }
    }

    private static Rect2i bounds(TrashSlotContainerContext context) {
        var screen = context.screen();
        var player = Minecraft.getInstance().player;
        if (player == null) return new Rect2i(screen.getLeftPos(), screen.getTopPos(), screen.getImageWidth(), screen.getImageHeight());
        int slotX = Integer.MAX_VALUE;
        int slotY = Integer.MAX_VALUE;
        for (Slot slot : screen.getMenu().slots) {
            if (slot.container == player.getInventory() && slot.getContainerSlot() >= 9 && slot.getContainerSlot() < 36) {
                slotX = Math.min(slotX, slot.x);
                slotY = Math.min(slotY, slot.y);
            }
        }
        if (slotX == Integer.MAX_VALUE) return new Rect2i(screen.getLeftPos(), screen.getTopPos(), screen.getImageWidth(), screen.getImageHeight());
        int pad = screen.getMenu() instanceof HubMenu ? HubMenu.CARD_PAD : TerminalGeometry.CARD_PAD;
        // Derive from the real slots so terminal resize and station pages cannot leave the icon behind.
        return new Rect2i(screen.getLeftPos() + slotX - TerminalGeometry.inventorySlotsLeft(pad),
                screen.getTopPos() + slotY - TerminalGeometry.inventorySlotsTop(pad),
                TerminalGeometry.inventoryCardWidth(pad), TerminalGeometry.inventoryCardHeight(pad));
    }
}
