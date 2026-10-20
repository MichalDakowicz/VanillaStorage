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
 * Migrates legacy keep components into player-owned slot locks (OVERVIEW §7).
 *
 * <p><b>New locks never write an item component.</b> Old marks still need a registered reader so existing saves
 * load safely. A mark in its original player slot reserves that position, then is stripped from the stack.
 * Stray marks in other slots, item entities and network inserts are stripped without creating reservations.
 *
 * <p>Menu listeners piggyback on real slot changes; an initial pass runs only when a menu opens. There is no
 * player-tick inventory scan. Login, respawn and native container-open events cover normal menus, and embedded
 * workstation pages install the same listener explicitly. Slot locks themselves persist on the player.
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
        // Migrate before the initial keep-list snapshot. Later listeners handle old stacks introduced by
        // a save, command or another container without adding an inventory scan to each player tick (§10).
        for (Slot slot : menu.slots) strayIn(slot);
        menu.addSlotListener(LISTENER);
    }

    /** Legacy fixture writer; production lock controls use toggle and never add this component. */
    public static void mark(ItemStack stack, int inventorySlot) {
        stack.set(VSDataComponents.KEPT.get(), inventorySlot);
    }

    /** New locks live on the player so resource identity and refill matching stay unchanged. */
    public static vstorage.settings.KeepList toggle(net.minecraft.world.entity.player.Player player, int inventorySlot) {
        ItemStack stack = player.getInventory().getItem(inventorySlot);
        var keep = player.getData(vstorage.registry.VSAttachments.KEEP_LIST.get());
        keep = keep.pins().contains(stack.getItem())
                ? keep.withoutPin(stack.getItem()).withSlot(inventorySlot, true) : keep.toggleSlot(inventorySlot);
        stack.remove(VSDataComponents.KEPT.get());
        player.getInventory().setChanged();
        player.setData(vstorage.registry.VSAttachments.KEEP_LIST.get(), keep);
        return keep;
    }

    /** The same stack without the mark: the network's and the ground's view of it. */
    public static ItemStack stripped(ItemStack stack) {
        ItemStack copy = stack.copy();
        copy.remove(VSDataComponents.KEPT.get());
        return copy;
    }

    /**
     * Migrates a correctly placed legacy mark, then strips the component from every marked stack.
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
        if (slot.container instanceof Inventory inventory && slot.getContainerSlot() == keptAt
                && inventory.player instanceof net.minecraft.server.level.ServerPlayer player) {
            var keep = player.getData(vstorage.registry.VSAttachments.KEEP_LIST.get());
            player.setData(vstorage.registry.VSAttachments.KEEP_LIST.get(), keep.withSlot(keptAt, true));
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new vstorage.network.payload.KeepListPayload(player.containerMenu.containerId,
                            player.getData(vstorage.registry.VSAttachments.KEEP_LIST.get())));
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
