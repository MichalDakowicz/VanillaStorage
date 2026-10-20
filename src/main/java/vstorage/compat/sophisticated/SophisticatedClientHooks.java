package vstorage.compat.sophisticated;

import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase;
import net.p3pp3rf1y.sophisticatedcore.client.gui.UpgradeGuiManager;

/**
 * The client half of the Sophisticated integration (OVERVIEW §9.1).
 *
 * <p>A class of its own rather than two methods on {@link SophisticatedHooks}, and the reason is the same one
 * that gave the mod a separate client entrypoint: <b>the JVM verifies a whole class when it loads it</b>, so a
 * single method mentioning {@code UpgradeGuiManager} — which reaches {@code StorageScreenBase} and through it
 * {@code AbstractContainerScreen} — would make the common class unloadable on a dedicated server, where that
 * vanilla class does not exist. Splitting on the dist line is not tidiness; it is the difference between a
 * server that boots and one that does not.
 */
public final class SophisticatedClientHooks {
    private SophisticatedClientHooks() {}

    /**
     * Registers the strip as the upgrade's settings tab, from client setup.
     *
     * <p>Called by {@link SophisticatedSupport} rather than listening for the event itself, for the same reason
     * the common half is: the decision of whether to call it belongs in a class that names no Sophisticated type.
     *
     * <p>{@code enqueueWork} because {@code UpgradeGuiManager}'s registry is a plain map and setup listeners run
     * in parallel — the same reason the container type is registered that way on the common side.
     */
    static void registerTab(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            UpgradeGuiManager.registerTab(SophisticatedHooks.CONTAINER_TYPE, BackpackTerminalTab::new);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SophisticatedClientHooks::onScreenOpened);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SophisticatedClientHooks::onShiftClick);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SophisticatedClientHooks::onDepositKey);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SophisticatedClientHooks::onDepositRelease);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SophisticatedClientHooks::onDrawLocks);
        });
    }

    /**
     * How many screen-opens still get a probe line.
     *
     * <p>A counter rather than a "done once" flag, because one reading per launch made the diagnostic almost
     * useless: the state that matters — whether the upgrade slot is empty — is one the player changes *between*
     * opens, and a single shot forces a full relaunch to see the other case. Several lets one session compare
     * an occupied slot with an empty one, which is the comparison that actually settles this.
     */
    private static void onDepositKey(net.neoforged.neoforge.client.event.ScreenEvent.KeyPressed.Pre event) {
        if (!(event.getScreen() instanceof StorageScreenBase<?> screen)) return;
        for (var child : screen.getUpgradeSettingsControl().children()) {
            if (child instanceof BackpackTerminalTab tab && tab.quickDeposit(event.getKeyEvent())) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private static void onDepositRelease(net.neoforged.neoforge.client.event.ScreenEvent.KeyReleased.Pre event) {
        if (event.getScreen() instanceof StorageScreenBase<?> screen)
            screen.getUpgradeSettingsControl().children().forEach(child -> {
                if (child instanceof BackpackTerminalTab tab) tab.releaseDeposit(event.getKeyEvent());
            });
    }

    private static int probesLeft = 5;

    private static void onDrawLocks(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post event) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null || !(event.getScreen() instanceof StorageScreenBase<?> screen)
                || screen.getUpgradeSettingsControl().children().stream()
                        .noneMatch(child -> child instanceof BackpackTerminalTab tab && tab.terminalOpen())) return;
        var keep = vstorage.client.BackpackStripView.keepList();
        for (var slot : screen.getMenu().slots) {
            if (slot.container == player.getInventory() && slot.isActive() && keep.lockedSlots().contains(slot.getContainerSlot())) {
                int x = screen.getLeftPos() + slot.x;
                int y = screen.getTopPos() + slot.y;
                event.getGuiGraphics().fill(x + 13, y - 1, x + 17, y + 3, 0xFFE0A030);
            }
        }
    }

    private static int quickMoveProbesLeft = 12;

    static boolean routeQuickMove(int containerId, int slotIndex, String source) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        var player = minecraft.player;
        if (!vstorage.config.VSConfig.CLIENT.backpackShiftClickToNetwork.get() || player == null
                || !(minecraft.gui.screen() instanceof StorageScreenBase<?> screen)
                || screen.getMenu() != player.containerMenu || screen.getMenu().containerId != containerId
                || slotIndex < 0 || slotIndex >= screen.getMenu().slots.size()
                || !screen.getMenu().getCarried().isEmpty()
                || screen.getUpgradeSettingsControl().children().stream()
                        .noneMatch(child -> child instanceof BackpackTerminalTab tab && tab.terminalOpen())) return false;
        var slot = screen.getMenu().getSlot(slotIndex);
        if (slot.container != player.getInventory() || !slot.hasItem() || !slot.mayPickup(player)) return false;
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                new vstorage.network.payload.BackpackDepositPayload(containerId, slotIndex));
        // Headless tests cannot exercise client mouse mods. A small per-launch budget records which live
        // entrypoint reached us, so another failed gesture has evidence instead of another guessed hook.
        if (quickMoveProbesLeft > 0) {
            quickMoveProbesLeft--;
            com.mojang.logging.LogUtils.getLogger().info("[vstorage] backpack system quick-move source={} menu={} slot={}",
                    source, containerId, slotIndex);
        }
        return true;
    }

    private static void onShiftClick(net.neoforged.neoforge.client.event.ScreenEvent.MouseButtonPressed.Pre event) {
        var click = event.getMouseButtonEvent();
        if (click.button() == 1 && click.hasShiftDown() && event.getScreen() instanceof StorageScreenBase<?> screen) {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player != null && screen.getUpgradeSettingsControl().children().stream()
                    .anyMatch(child -> child instanceof BackpackTerminalTab tab && tab.terminalOpen())) {
                for (var slot : screen.getMenu().slots) {
                    if (slot.container == player.getInventory() && screen.isMouseOverSlot(slot, click.x(), click.y())) {
                        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                                new vstorage.network.payload.KeepMarkPayload(screen.getMenu().containerId, slot.index));
                        event.setCanceled(true);
                        return;
                    }
                }
            }
        }
        if (!vstorage.config.VSConfig.CLIENT.backpackShiftClickToNetwork.get() || click.button() != 0
                || !click.hasShiftDown() || click.hasControlDown()
                || !(event.getScreen() instanceof StorageScreenBase<?> screen)) return;
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null || !screen.getMenu().getCarried().isEmpty()
                || screen.getUpgradeSettingsControl().children().stream()
                        .noneMatch(child -> child instanceof BackpackTerminalTab tab && tab.terminalOpen())) return;
        for (var slot : screen.getMenu().slots) {
            if (slot.container != player.getInventory() || !slot.hasItem() || !slot.mayPickup(player)
                    || !screen.isMouseOverSlot(slot, click.x(), click.y())) continue;
            if (routeQuickMove(screen.getMenu().containerId, slot.index, "mouse_press")) {
                event.setCanceled(true);
                return;
            }
        }
    }

    /**
     * The client's answer to the same questions the server's probe asks, plus where the slot actually is.
     *
     * <p><b>The server probe was only ever half the picture and it took too long to notice.</b>
     * {@code PlayerContainerEvent.Open} fires server-side only, so "canAddUpgradeTo says accepted" was an answer
     * about the server while the click being lost is a client-side event — the two were never compared. This is
     * the missing half: the same eligibility chain evaluated with {@code isClientSide = true}, next to the
     * geometry of the slot the click has to land on.
     *
     * <p>The slot's position is worth printing because upgrade slots are built at {@code x = -15} and only their
     * {@code y} is ever updated by the screen; a slot parked at {@code DISABLED_SLOT_X_POS} (−2000) is one that
     * cannot be hovered, and that is indistinguishable from "the click did nothing" from the player's side.
     */
    private static void onScreenOpened(net.neoforged.neoforge.client.event.ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof StorageScreenBase<?> screen)) {
            return;
        }
        // Rendering through Core's tab control still works after moving our tab left, but its input bounds
        // remain on the right. The screen's getChildAt rejects that parent before it can reach our children.
        // Give the left region its own root listener, with the same native tabs beneath it.
        event.addListener(new BackpackStripInput(screen));
        if (probesLeft <= 0) {
            return;
        }
        probesLeft--;

        var menu = screen.getMenu();
        net.minecraft.world.item.ItemStack probe =
                new net.minecraft.world.item.ItemStack(vstorage.registry.VSItems.BACKPACK_TERMINAL_UPGRADE.get());
        boolean upgradeItem = probe.getItem() instanceof net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem;

        String verdict = "not an IUpgradeItem on the client";
        if (upgradeItem) {
            net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem<?> item =
                    (net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem<?>) probe.getItem();
            var result = item.canAddUpgradeTo(
                    menu.getStorageWrapper(), probe, menu.isFirstLevelStorage(), true);
            verdict = result.successful()
                    ? "accepted"
                    : "refused — "
                            + result.getErrorMessage()
                                    .map(net.minecraft.network.chat.Component::getString)
                                    .orElse("no reason given");
        }

        // Gate 1 of mayPlace, asked directly. Everything above says this must be true and the observed
        // mayPlace=false says it is false; one of those is a misreading, and this is the line that says which.
        // The handler's identity and size come with it, because "isValid is true but the slot consults a
        // different handler" and "isValid is false" are different bugs with the same symptom.
        var upgradeHandler = menu.getStorageWrapper().getUpgradeHandler();
        String gate;
        try {
            var resource = net.neoforged.neoforge.transfer.item.ItemResource.of(probe);
            gate = "handler=" + upgradeHandler.getClass().getName()
                    + " size=" + upgradeHandler.size()
                    + " resourceEmpty=" + resource.isEmpty()
                    + " resourceItem=" + resource.getItem()
                    + " resourceItemIsUpgrade="
                    + (resource.getItem() instanceof net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem)
                    + " isValid(0)=" + upgradeHandler.isValid(0, resource);
        } catch (RuntimeException e) {
            gate = "threw " + e;
        }
        vstorage.VanillaStorage.LOGGER.info("Upgrade slot gate 1: {}", gate);

        int first = menu.getFirstUpgradeSlot();
        StringBuilder geometry = new StringBuilder();
        for (int i = 0; i < menu.getNumberOfUpgradeSlots(); i++) {
            net.minecraft.world.inventory.Slot slot = menu.getSlot(first + i);
            // The slot's current contents are the field that was missing, and its absence made the last
            // reading unreadable: mayPlace only consults *our* item when the slot is empty. With something in
            // it, it asks the installed upgrade whether it may be swapped and never reaches us at all — which
            // looks identical to "our item was refused" and is not the same thing.
            //
            // upgradeContainers=0 is not evidence of an empty slot either: an upgrade with no settings tab
            // builds no container, so a stack upgrade sitting in the only slot reports zero.
            net.minecraft.world.item.ItemStack held = slot.getItem();
            geometry.append(" [#")
                    .append(first + i)
                    .append(" x=")
                    .append(slot.x)
                    .append(" y=")
                    .append(slot.y)
                    .append(" active=")
                    .append(slot.isActive())
                    .append(" holds=")
                    .append(held.isEmpty() ? "empty" : held.getCount() + "x" + held.getItem())
                    .append(" mayPlace=")
                    .append(slot.mayPlace(probe))
                    .append(" class=")
                    .append(slot.getClass().getSimpleName())
                    .append(']');
        }

        vstorage.VanillaStorage.LOGGER.info(
                "Storage screen opened (client): screen={}, leftPos={}, topPos={}, upgradeSlots={};"
                        + " IUpgradeItem={}, canAddUpgradeTo says: {}; slots:{}",
                screen.getClass().getName(),
                screen.getLeftPos(),
                screen.getTopPos(),
                menu.getNumberOfUpgradeSlots(),
                upgradeItem,
                verdict,
                geometry.isEmpty() ? " none" : geometry.toString());
    }
}
