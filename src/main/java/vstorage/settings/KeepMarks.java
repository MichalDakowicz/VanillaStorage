package vstorage.settings;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import vstorage.registry.VSDataComponents;

/**
 * Takes the keep mark off a stack the moment it moves (OVERVIEW §7).
 *
 * <p><b>The mark means "this stack, in this slot", and is only ever true where it was made.</b> It stores the
 * player-inventory index it was set in, and anywhere else — another inventory slot, a chest, the cursor put down
 * somewhere new, the ground, the network — it is stripped. The first version of the per-stack mark travelled with
 * the item, and that was the reason it was asked to stop: a kept sword put in a chest stayed a different item
 * from every other sword, would not stack with its twin, and sat in the terminal as a second row. An item that
 * has left the place it was kept in is not being kept any more, so it goes back to being an ordinary one.
 *
 * <p>Three doors, because there is no single "an item moved" event:
 * <ul>
 *   <li><b>Every server-side menu</b>, through a {@link ContainerListener}: the player's own inventory menu from
 *       login and respawn, everything opened with {@code openMenu} from {@link PlayerContainerEvent.Open}, and
 *       the terminal's embedded workstation pages, which are never opened that way. A listener fires only when a
 *       slot's contents actually changed, so an idle screen costs nothing (§10) — the alternative, scanning the
 *       inventory on every player tick, would be forty-one lookups a tick to catch an event that happens a few
 *       times a session.</li>
 *   <li><b>Item entities</b>, as they join a level: a thrown stack, a death drop, a cursor dropped outside a
 *       window, and anything an item frame or armour stand gives back when broken.</li>
 *   <li><b>The network itself</b>, in {@code NetworkRouter#insert}: the terminal's deposit gestures take the
 *       cursor straight into the router, and the cursor is not a slot, so no listener ever sees it.</li>
 * </ul>
 *
 * <p><b>Known gap, left rather than chased:</b> a block that hands an item straight back into the inventory —
 * a chiseled bookshelf, a decorated pot — puts it in the first free slot, and if that happens to be the very
 * slot the stack was kept in, the mark survives. It is a coincidence of indices on an item that never left the
 * player's hands for long, and closing it would need a hook into every such block.
 */
public final class KeepMarks {
    private KeepMarks() {}

    private static final ContainerListener LISTENER = new ContainerListener() {
        @Override
        public void slotChanged(AbstractContainerMenu menu, int index, ItemStack copy) {
            if (copy.has(VSDataComponents.KEPT.get())) {
                strayIn(menu.getSlot(index));
            }
        }

        @Override
        public void dataChanged(AbstractContainerMenu menu, int id, int value) {}
    };

    public static void register(IEventBus gameBus) {
        gameBus.addListener(KeepMarks::onLoggedIn);
        gameBus.addListener(KeepMarks::onRespawn);
        gameBus.addListener(KeepMarks::onContainerOpen);
        gameBus.addListener(KeepMarks::onEntityJoin);
    }

    /**
     * Puts the listener on a server-side menu. Public for the one menu nothing opens: the terminal's embedded
     * workstation page ({@code TerminalMenu}), and for the gametest, whose mock player never logs in.
     *
     * <p>Safe to call twice — {@code addSlotListener} refuses a listener it already has, which is why one shared
     * instance rather than one per menu. It also broadcasts on the spot; see API-NOTES §50 for why that is
     * harmless on either side of {@code setSynchronizer}.
     */
    public static void watch(AbstractContainerMenu menu) {
        menu.addSlotListener(LISTENER);
    }

    /** The mark for a stack kept in one player-inventory slot. */
    public static void mark(ItemStack stack, int inventorySlot) {
        stack.set(VSDataComponents.KEPT.get(), inventorySlot);
    }

    /** The same stack without the mark: the network's and the ground's view of it. */
    public static ItemStack stripped(ItemStack stack) {
        ItemStack copy = stack.copy();
        copy.remove(VSDataComponents.KEPT.get());
        return copy;
    }

    /**
     * Strips the mark from a slot's stack unless it is sitting in the inventory slot it was kept in.
     *
     * <p><b>Replaced through {@link Slot#set}, never changed in place, and that is load-bearing.</b> A listener
     * runs inside {@code broadcastChanges}, which hands it the same memoised copy it is about to send to the
     * client and record as "what the client has". Mutating the live stack here would send the client the
     * marked copy while recording the stripped original as delivered, so the next broadcast would see nothing
     * to correct and the client would show a mark the server no longer has, for as long as the slot sat still.
     * A new stack object differs from both records, so the next broadcast sends it — one tick later, and right.
     */
    static void strayIn(Slot slot) {
        ItemStack stack = slot.getItem();
        Integer keptAt = stack.get(VSDataComponents.KEPT.get());
        if (keptAt == null) {
            return;
        }
        if (slot.container instanceof Inventory && slot.getContainerSlot() == keptAt) {
            return;
        }
        slot.set(stripped(stack));
    }

    private static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        watch(event.getEntity().inventoryMenu);
    }

    /** A respawn is a new player object with a new inventory menu; the old one's listener went with it. */
    private static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        watch(event.getEntity().inventoryMenu);
    }

    private static void onContainerOpen(PlayerContainerEvent.Open event) {
        watch(event.getContainer());
    }

    private static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ItemEntity item)) {
            return;
        }
        ItemStack stack = item.getItem();
        if (stack.has(VSDataComponents.KEPT.get())) {
            item.setItem(stripped(stack));
        }
    }
}
