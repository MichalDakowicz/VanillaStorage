package vstorage.gametest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import vstorage.compat.sophisticated.SophisticatedSupport;
import vstorage.menu.TerminalMenu;
import vstorage.registry.VSDataComponents;
import vstorage.registry.VSItems;
import vstorage.wireless.WirelessSession;

/** Installed native backpack discovery skips unupgraded bags and preserves exact source/return identity. */
final class BackpackKeyGameTests {
    private BackpackKeyGameTests() {}

    static void run(GameTestHelper helper) {
        var player = TerminalHotkeyGameTests.player(helper);
        try {
            var linked = TerminalHotkeyGameTests.linked(helper);
            var bagItem = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("sophisticatedbackpacks", "backpack"));
            player.getInventory().setItem(0, new ItemStack(bagItem));
            var bag = new ItemStack(bagItem);
            IStorageWrapper wrapper;
            try {
                wrapper = (IStorageWrapper) Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper")
                        .getMethod("fromStack", ItemStack.class).invoke(null, bag);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            wrapper.getInventoryHandler().setStackInSlot(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
            var upgrade = new ItemStack(VSItems.BACKPACK_TERMINAL_UPGRADE.get());
            upgrade.set(VSDataComponents.WIRELESS_LINK.get(), linked.get(VSDataComponents.WIRELESS_LINK.get()));
            wrapper.getUpgradeHandler().setStackInSlot(0, upgrade);
            var identity = wrapper.getContentsUuid();
            player.getInventory().setItem(18, bag);
            vstorage.item.WirelessTerminalItem.openFromKey(player);
            if (!(player.containerMenu instanceof TerminalMenu full) || !full.hasCraftingGrid()
                    || !full.stillValid(player) || !full.canReturnToBackpack()) {
                helper.fail("shared key failed to fall back to an upgraded backpack and open full crafting terminal"); return;
            }
            var sourceSlot = full.slots.stream().filter(slot -> slot.container == player.getInventory()
                    && slot.getContainerSlot() == 18).findFirst().orElseThrow();
            full.clicked(sourceSlot.index, 0, ContainerInput.QUICK_MOVE, player);
            if (sourceSlot.mayPickup(player) || player.getInventory().getItem(18).isEmpty()) {
                helper.fail("backpack key source could be deposited while supplying access"); return;
            }
            vstorage.item.WirelessTerminalItem.reopen(player);
            if (!(player.containerMenu instanceof TerminalMenu resized) || !resized.stillValid(player)
                    || !resized.canReturnToBackpack()) { helper.fail("resize lost backpack source/return"); return; }
            if (!WirelessSession.returnToBackpack(player)
                    || !(player.containerMenu instanceof net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase<?> nativeBag)
                    || !identity.equals(nativeBag.getStorageWrapper().getContentsUuid())) {
                helper.fail("return opened a different backpack"); return;
            }
            player.closeContainer();
            SophisticatedSupport.openTerminalFromKey(player);
            if (!(player.containerMenu instanceof TerminalMenu removedUpgrade)) { helper.fail("second backpack key open failed"); return; }
            wrapper.getUpgradeHandler().setStackInSlot(0, ItemStack.EMPTY);
            if (removedUpgrade.stillValid(player)) { helper.fail("removed terminal upgrade retained network access"); return; }
            helper.succeed();
        } finally { player.closeContainer(); WirelessSession.clear(player); }
    }
}
