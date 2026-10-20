package vstorage.compat.sophisticated;

import java.util.Set;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import vstorage.menu.TerminalMenu;
import vstorage.network.payload.KeepListPayload;
import vstorage.registry.VSAttachments;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeContainerBase;
import net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeContainerRegistry;
import net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeContainerType;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;
import net.p3pp3rf1y.sophisticatedcore.settings.memory.MemorySettingsCategory;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;
import vstorage.network.payload.StripActionPayload;
import vstorage.wireless.WirelessLink;

/**
 * Everything that names a Sophisticated type (OVERVIEW §9.1).
 *
 * <p>Loaded only from inside {@link SophisticatedSupport}'s {@code loaded()} branches, which is what keeps a game
 * without Sophisticated from ever resolving one of these classes — see that class for why the guard has to be
 * somewhere else rather than here.
 *
 * <p><b>The registration is keyed by our own item id.</b> {@code UpgradeContainerRegistry} maps an
 * {@link net.minecraft.resources.Identifier} to a container factory and looks it up by the registry name of the
 * upgrade item it finds installed, so a third-party upgrade needs no cooperation from Sophisticated beyond being
 * an {@code IUpgradeItem}: there is no allow list to be added to and no per-version shim. That is the answer to
 * spike S1, and it is a better answer than the question assumed.
 */
public final class SophisticatedHooks {
    private record Page(ServerPlayer player, BackpackWorkstationMenu menu) {}
    private static final Map<UUID, Page> PAGES = new HashMap<>();
    private SophisticatedHooks() {}

    /** The upgrade's container type, registered under the upgrade item's own id. */
    public static final UpgradeContainerType<
                    net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeWrapper,
                    net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeContainer>
            CONTAINER_TYPE = new UpgradeContainerType<>(BackpackTerminalContainer::new);

    /**
     * Registers the container type, from common setup.
     *
     * <p>Called by {@link SophisticatedSupport} rather than listening for the event itself, because the decision
     * of <em>whether</em> to call it has to be made in a class that names no Sophisticated type.
     *
     * <p>{@code enqueueWork} because the registry is a plain map with no synchronisation of its own and setup
     * listeners run in parallel. One put, on the main thread, once.
     */
    static void registerContainerType(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            UpgradeContainerRegistry.register(VanillaStorage.id("backpack_terminal_upgrade"), CONTAINER_TYPE);
            VanillaStorage.LOGGER.info("Backpack terminal strip registered with Sophisticated Core");
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SophisticatedHooks::onStorageOpened);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SophisticatedHooks::onServerTick);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SophisticatedHooks::onStorageClosed);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SophisticatedHooks::onServerStopped);
        });
    }

    /** So the probe below is one block of lines per game rather than one per backpack opened. */
    private static boolean probed;

    /**
     * Asks the gates the upgrade slot asks, when a storage screen opens, and writes down the answers.
     *
     * <p><b>A self-test rather than a log line, because the interesting failure is one where nothing happens.</b>
     * The slot refuses in silence, and instrumentation on our own {@code canAddUpgradeTo} printed nothing at all
     * — which says the method is never reached and leaves "where does the click go" as the open question. Asking
     * the same questions from the outside, with a stack we build ourselves, separates "the gates refuse this
     * item" from "the gates are never asked", and needs no clicking to do it.
     *
     * <p>Prints once per game. It reports what the storage says it has and what it says about our item; if the
     * answer is "accepted" and a real click still does nothing, the fault is in the screen rather than in
     * eligibility, which is a different search entirely.
     */
    private static void onStorageOpened(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open event) {
        if (probed || !(event.getContainer() instanceof StorageContainerMenuBase<?> menu)) {
            return;
        }
        probed = true;

        IStorageWrapper wrapper = menu.getStorageWrapper();
        ItemStack probe = new ItemStack(vstorage.registry.VSItems.BACKPACK_TERMINAL_UPGRADE.get());
        boolean upgradeItem = probe.getItem() instanceof net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem;

        String verdict;
        if (!upgradeItem) {
            verdict = "not an IUpgradeItem at all";
        } else {
            net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem<?> item =
                    (net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem<?>) probe.getItem();
            net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeSlotChangeResult result =
                    item.canAddUpgradeTo(wrapper, probe, menu.isFirstLevelStorage(), false);
            verdict = result.successful()
                    ? "accepted"
                    : "refused — "
                            + result.getErrorMessage()
                                    .map(net.minecraft.network.chat.Component::getString)
                                    .orElse("no reason given");
        }

        VanillaStorage.LOGGER.info(
                "Storage opened: type={}, menu={}, upgradeSlots={} (first at {}), upgradeContainers={};"
                        + " our upgrade is an IUpgradeItem={}, canAddUpgradeTo says: {}",
                wrapper.getStorageType(),
                menu.getClass().getName(),
                menu.getNumberOfUpgradeSlots(),
                menu.getFirstUpgradeSlot(),
                menu.getUpgradeContainers().size(),
                upgradeItem,
                verdict);
    }

    /** The upgrade item itself. Declared as {@link Item} so the caller's verifier never sees the real type. */
    static Item upgradeItem(Item.Properties properties) {
        BackpackTerminalUpgradeItem item = new BackpackTerminalUpgradeItem(properties);
        // Sophisticated's upgrade slot's very first gate is `getItem() instanceof IUpgradeItem`, and it refuses
        // in silence when that is false. The only way it can be false for a class that extends UpgradeItemBase
        // is if our module and Sophisticated's resolve two different copies of the interface — which is exactly
        // the sort of thing that is invisible from the outside and obvious from one line. Logged once, at
        // registration, and kept: it is the fact that makes every later "the slot refused" report readable.
        VanillaStorage.LOGGER.info(
                "Backpack Terminal Upgrade: instanceof IUpgradeItem = {}; item module {}, IUpgradeItem module {}",
                item instanceof net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem,
                item.getClass().getModule(),
                net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem.class.getModule());
        return item;
    }

    /**
     * Turns a strip request into a network operation (§9.1).
     *
     * <p><b>This is where the packet stops being trusted.</b> The player's open menu has to be a Sophisticated
     * storage menu, it has to contain one of our upgrade containers, and the link comes from <em>that</em>
     * upgrade rather than from anything the client said. A request that fails any of those is dropped without a
     * word: there is no legitimate client state that produces one, so it is either stale or forged, and the
     * mod's rule for both is silence.
     */
    static void handleStrip(ServerPlayer player, StripActionPayload payload) {
        if (!(player.containerMenu instanceof StorageContainerMenuBase<?> menu)) {
            return;
        }
        BackpackTerminalContainer container = containerIn(menu);
        if (container == null) {
            return;
        }
        if (payload.action() == StripActionPayload.Action.DEPOSIT_PLAYER_TO_BACKPACK) {
            depositPlayerToBackpack(player, menu, container);
            return;
        }
        if (payload.action() == StripActionPayload.Action.DEPOSIT_PLAYER
                && (!container.isOpen() || !menu.stillValid(player) || !menu.getCarried().isEmpty())) return;
        WirelessLink link = container.getUpgradeWrapper().link();
        if (payload.action() == StripActionPayload.Action.KEEP_SETTINGS) {
            PacketDistributor.sendToPlayer(player,
                    new KeepListPayload(menu.containerId, player.getData(VSAttachments.KEEP_LIST.get())));
            return;
        }
        if (payload.action() == StripActionPayload.Action.REFILL_GRID
                || payload.action() == StripActionPayload.Action.CLEAR_GRID) {
            container.manageGrid(player, payload.action() == StripActionPayload.Action.CLEAR_GRID);
            BackpackStrip.handle(player, StripActionPayload.refresh(Long.MIN_VALUE), link, bagOf(menu, player));
            return;
        }
        BackpackStrip.handle(player, payload, link, bagOf(menu, player));
    }

    private static void depositPlayerToBackpack(ServerPlayer player, StorageContainerMenuBase<?> menu,
            BackpackTerminalContainer terminal) {
        if (!terminal.isOpen() || !menu.stillValid(player) || !menu.getCarried().isEmpty()) return;
        var keep = player.getData(VSAttachments.KEEP_LIST.get());
        var destination = menu.getStorageWrapper().getInventoryHandler();
        var source = net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper.of(player);
        var visited = new java.util.HashSet<Integer>();
        for (var slot : menu.slots) {
            int index = slot.getContainerSlot();
            if (slot.container != player.getInventory() || !visited.add(index) || !slot.mayPickup(player)
                    || !slot.hasItem() || keep.keepsSlot(player.getInventory(), index) || keep.keeps(slot.getItem())) continue;
            var resource = net.neoforged.neoforge.transfer.item.ItemResource.of(slot.getItem());
            // Both sides share one transaction. A refusing/full backpack leaves the source untouched, and
            // partial capacity removes only what actually arrived. Native handler enforces backpack slot rules.
            try (var transaction = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
                int moved = destination.insert(resource, slot.getItem().getCount(), transaction);
                if (moved > 0 && source.extract(index, resource, moved, transaction) == moved) transaction.commit();
            }
        }
        menu.broadcastChanges();
    }

    static boolean ownsTerminal(Player player, int containerId) {
        return player.containerMenu.containerId == containerId
                && player.containerMenu instanceof StorageContainerMenuBase<?> menu && containerIn(menu) != null;
    }

    static @Nullable Predicate<ServerPlayer> backpackReturn(Player player) {
        return player.containerMenu instanceof StorageContainerMenuBase<?> menu ? BackpackReturnTarget.capture(menu) : null;
    }

    static void handleDeposit(ServerPlayer player, vstorage.network.payload.BackpackDepositPayload payload) {
        if (player.containerMenu.containerId != payload.containerId()
                || !(player.containerMenu instanceof StorageContainerMenuBase<?> menu)
                || !menu.stillValid(player) || !menu.getCarried().isEmpty()
                || payload.slot() < 0 || payload.slot() >= menu.slots.size()) return;
        BackpackTerminalContainer terminal = containerIn(menu);
        if (terminal == null || !terminal.isOpen() || terminal.getUpgradeWrapper().link() == null) return;
        var slot = menu.getSlot(payload.slot());
        // Never treat a generated crafting result or the backpack's own locked owner slot as inventory.
        // The client config chooses a gesture, not permission: every deposit rechecks the real open menu.
        if (slot.container != player.getInventory() || !slot.mayPickup(player) || !slot.hasItem()) return;
        var link = terminal.getUpgradeWrapper().link();
        var reach = vstorage.wireless.WirelessReach.resolve(player.level(), link, player);
        if (!reach.connected()) return;
        var level = player.level().getServer().getLevel(link.dimension());
        if (level == null) return;
        var data = vstorage.network.NetworkGraphData.get(level);
        ItemStack stack = slot.getItem();
        var result = vstorage.routing.NetworkRouter.insert(level, data, reach.network(),
                net.neoforged.neoforge.transfer.item.ItemResource.of(stack), stack.getCount(), false, false);
        if (result.moved() <= 0) return;
        slot.setByPlayer(stack.copyWithCount(stack.getCount() - result.moved()));
        slot.setChanged();
        menu.broadcastChanges();
        BackpackStrip.handle(player, StripActionPayload.refresh(Long.MIN_VALUE), link, bagOf(menu, player));
    }

    static void handleKeepMark(ServerPlayer player, vstorage.network.payload.KeepMarkPayload payload) {
        if (player.containerMenu.containerId != payload.containerId()
                || !(player.containerMenu instanceof StorageContainerMenuBase<?> menu)
                || !menu.stillValid(player) || payload.slot() < 0 || payload.slot() >= menu.slots.size()) return;
        var terminal = containerIn(menu);
        var slot = menu.getSlot(payload.slot());
        if (terminal == null || !terminal.isOpen() || slot.container != player.getInventory()) return;
        var keep = vstorage.settings.KeepMarks.toggle(player, slot.getContainerSlot());
        PacketDistributor.sendToPlayer(player, new KeepListPayload(menu.containerId, keep));
        menu.broadcastChanges();
    }

    static void handleRecipeTransfer(ServerPlayer player, vstorage.network.payload.RecipeTransferPayload payload) {
        if (player.containerMenu.containerId != payload.containerId()
                || !(player.containerMenu instanceof StorageContainerMenuBase<?> menu)) return;
        var crafting = containerIn(menu);
        if (crafting != null) BackpackRecipeTransfer.fill(player, menu, crafting, payload);
    }

    static void handleKeepList(ServerPlayer player, KeepListPayload payload) {
        if (ownsTerminal(player, payload.containerId())) {
            var next = player.getData(VSAttachments.KEEP_LIST.get()).withTogglesFrom(payload.keepList());
            player.setData(VSAttachments.KEEP_LIST.get(), next);
            PacketDistributor.sendToPlayer(player, new KeepListPayload(payload.containerId(), next));
        }
    }

    static Optional<TerminalMenu> workstationMenu(Player player, int containerId) {
        if (player.containerMenu.containerId != containerId
                || !(player.containerMenu instanceof StorageContainerMenuBase<?> menu)) {
            return Optional.empty();
        }
        var container = containerIn(menu);
        if (container == null || !container.isOpen()) {
            return Optional.empty();
        }
        BackpackWorkstationMenu delegate = container.workstations(menu);
        if (player instanceof ServerPlayer serverPlayer) {
            Page previous = PAGES.get(player.getUUID());
            if (previous != null && previous.menu() != delegate) {
                PAGES.remove(player.getUUID());
                previous.menu().closeStationPage(serverPlayer);
            }
        }
        return Optional.ofNullable(delegate);
    }

    static void trackPage(ServerPlayer player, BackpackWorkstationMenu menu) {
        Page previous = PAGES.put(player.getUUID(), new Page(player, menu));
        if (previous != null && previous.menu() != menu) {
            previous.menu().closeStationPage(player);
        }
    }

    private static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (PAGES.isEmpty()) {
            return;
        }
        var iterator = PAGES.values().iterator();
        while (iterator.hasNext()) {
            var page = iterator.next();
            if (!page.menu().stillValid(page.player()) || page.menu().inlineStation() == null) {
                page.menu().closeStationPage(page.player());
                iterator.remove();
            } else {
                page.menu().tickInlineStation();
            }
        }
    }

    private static void onStorageClosed(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Page page = PAGES.remove(player.getUUID());
            if (page != null) {
                page.menu().closeStationPage(player);
            }
        }
    }

    private static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        PAGES.clear();
    }

    private static @Nullable BackpackTerminalContainer containerIn(StorageContainerMenuBase<?> menu) {
        if (menu.getOpenContainer().orElse(null) instanceof BackpackTerminalContainer open) {
            return open;
        }
        for (UpgradeContainerBase<?, ?> upgrade : menu.getUpgradeContainers().values()) {
            if (upgrade instanceof BackpackTerminalContainer container && container.isOpen()) {
                return container;
            }
        }
        // A closed tab can still request the full-screen fallback when the side window will not fit.
        for (UpgradeContainerBase<?, ?> upgrade : menu.getUpgradeContainers().values()) {
            if (upgrade instanceof BackpackTerminalContainer container) {
                return container;
            }
        }
        return null;
    }

    /**
     * The open storage's inventory, as much of it as a deposit needs.
     *
     * <p><b>Memory slots are the whole reason this adapter exists.</b> §9.1 promises quick deposit from a
     * backpack leaves the loadout alone, and Sophisticated expresses that as a settings category listing slot
     * indexes — a property of the slot, not of the stack in it, so no item-handler view of the pack could
     * express it.
     *
     * <p>Inaccessible slots count as kept too. A pack whose capacity has been reduced by an upgrade still has
     * the slots; they are simply blocked, and writing an empty stack into one would be a change to a slot the
     * player cannot see.
     */
    private static BackpackStrip.Bag bagOf(StorageContainerMenuBase<?> menu, Player player) {
        IStorageWrapper wrapper = menu.getStorageWrapper();
        InventoryHandler inventory = wrapper.getInventoryHandler();
        MemorySettingsCategory memory = wrapper.getSettingsHandler().getTypeCategory(MemorySettingsCategory.class);
        Set<Integer> remembered = memory == null ? Set.of() : Set.copyOf(memory.getSlotIndexes());
        Set<Integer> lockedPlayerSlots = new java.util.HashSet<>();
        for (var slot : java.util.stream.Stream.concat(menu.slots.stream(), menu.upgradeSlots.stream()).toList()) {
            if (slot.container == player.getInventory() && !slot.mayPickup(player)) {
                lockedPlayerSlots.add(slot.getSlotIndex());
            }
        }

        return new BackpackStrip.Bag() {
            @Override
            public int size() {
                return inventory.size();
            }

            @Override
            public ItemStack get(int slot) {
                return inventory.getInternalStack(slot);
            }

            @Override
            public void set(int slot, ItemStack stack) {
                inventory.setStackInSlot(slot, stack);
            }

            @Override
            public boolean kept(int slot) {
                return remembered.contains(slot) || !inventory.isSlotAccessible(slot);
            }

            @Override
            public boolean keepsPlayerSlot(int slot) { return lockedPlayerSlots.contains(slot); }
        };
    }
}
