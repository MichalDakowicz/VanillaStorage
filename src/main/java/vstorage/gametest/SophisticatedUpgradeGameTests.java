package vstorage.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import vstorage.compat.sophisticated.BackpackTerminalContainer;
import vstorage.registry.VSDataComponents;
import vstorage.registry.VSItems;
import vstorage.wireless.WirelessLink;

/**
 * Tests the installed backpack's actual menu rather than an imitation of its upgrade rules (OVERVIEW §9.1).
 *
 * <p>The factory is reflective because Backpacks is not a compile dependency: production only needs Core,
 * and adding another mod to the compile classpath just to construct a test fixture would obscure that boundary.
 * Everything after constructing the menu uses Core's public API, including the real slot and click handlers.
 * This class is reached only behind the Backpacks presence check in {@link VSGameTests}.
 */
final class SophisticatedUpgradeGameTests {
    private SophisticatedUpgradeGameTests() {}

    static void backpackUpgradeSlots(GameTestHelper helper) {
        // Sophisticated sends settings packets during menu construction. A gametest has no client to receive
        // them; attach a sink rather than logging in a fake player without a negotiated mod channel.
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.connection = new ServerGamePacketListenerImpl(helper.getLevel().getServer(),
                new Connection(PacketFlow.SERVERBOUND), player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override
            public void send(Packet<?> packet) {}
        };
        player.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.getValue(
                Identifier.fromNamespaceAndPath("sophisticatedbackpacks", "backpack"))));
        StorageContainerMenuBase<?> menu;
        try {
            Class<?> contextType = Class.forName(
                    "net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContext");
            Object context = Class.forName(contextType.getName() + "$Item")
                    .getConstructor(String.class, int.class).newInstance("main", 0);
            menu = (StorageContainerMenuBase<?>) Class.forName(
                    "net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContainer")
                    .getConstructor(int.class, Player.class, contextType).newInstance(1, player, context);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to construct the installed backpack menu", e);
        }
        player.containerMenu = menu;

        WirelessLink link = WirelessLink.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(1, 1, 1)));
        ItemStack upgrade = new ItemStack(VSItems.BACKPACK_TERMINAL_UPGRADE.get());
        upgrade.set(VSDataComponents.WIRELESS_LINK.get(), link);
        int target = menu.getFirstUpgradeSlot();
        if (menu.getNumberOfUpgradeSlots() == 0 || !menu.getSlot(target).mayPlace(upgrade)) {
            helper.fail("the real backpack upgrade slot refuses the terminal upgrade");
            return;
        }

        menu.setCarried(upgrade.copy());
        menu.clicked(target, 0, ContainerInput.PICKUP, player);
        if (!installed(helper, menu, target, link, "cursor insertion") || !menu.getCarried().isEmpty()) {
            helper.fail("cursor insertion did not move exactly one upgrade");
            return;
        }

        menu.clicked(target, 0, ContainerInput.PICKUP, player);
        if (!menu.getSlot(target).getItem().isEmpty() || !ItemStack.matches(menu.getCarried(), upgrade)) {
            helper.fail("removing the upgrade lost its link or item");
            return;
        }
        menu.setCarried(ItemStack.EMPTY);
        player.getInventory().setItem(9, upgrade.copy());
        int source = -1;
        for (var slot : menu.slots) {
            if (slot.container == player.getInventory() && slot.getContainerSlot() == 9) {
                source = slot.index;
                break;
            }
        }
        if (source < 0) {
            helper.fail("setup: backpack menu has no player inventory slot 9");
            return;
        }
        menu.clicked(source, 0, ContainerInput.QUICK_MOVE, player);
        if (!installed(helper, menu, target, link, "shift-click insertion")
                || !player.getInventory().getItem(9).isEmpty()) {
            helper.fail("shift-click did not move exactly one upgrade into its slot");
            return;
        }
        if (menu.getUpgradeContainers().values().stream().noneMatch(BackpackTerminalContainer.class::isInstance)) {
            helper.fail("the installed upgrade has no terminal tab container");
            return;
        }
        helper.succeed();
    }

    private static boolean installed(GameTestHelper helper, StorageContainerMenuBase<?> menu, int slot,
            WirelessLink link, String gesture) {
        ItemStack installed = menu.getSlot(slot).getItem();
        if (!installed.is(VSItems.BACKPACK_TERMINAL_UPGRADE.get()) || installed.getCount() != 1
                || !link.equals(installed.get(VSDataComponents.WIRELESS_LINK.get()))) {
            helper.fail(gesture + " failed to preserve the upgrade and its hub link");
            return false;
        }
        return true;
    }
}
