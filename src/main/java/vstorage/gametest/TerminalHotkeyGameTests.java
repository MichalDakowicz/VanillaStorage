package vstorage.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import vstorage.item.WirelessTerminalItem;
import vstorage.menu.TerminalMenu;
import vstorage.network.NetworkGraphData;
import vstorage.registry.VSBlocks;
import vstorage.registry.VSDataComponents;
import vstorage.registry.VSItems;
import vstorage.wireless.WirelessLink;
import vstorage.wireless.WirelessSession;

/** Actual key-request open/resize/source protection, plus optional equipped-item ownership. */
final class TerminalHotkeyGameTests {
    private TerminalHotkeyGameTests() {}

    static ServerPlayer player(GameTestHelper helper) {
        var player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(helper.getLevel().getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {}
        };
        player.setPos(net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
        return player;
    }

    static ItemStack linked(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), VSBlocks.NETWORK_HUB.get());
        helper.setBlock(new BlockPos(1, 2, 1), VSBlocks.RESONATOR.get());
        NetworkGraphData.get(helper.getLevel()).flushPendingUpdates();
        var stack = new ItemStack(VSItems.WIRELESS_CRAFTING_TERMINAL.get());
        stack.set(VSDataComponents.WIRELESS_LINK.get(), WirelessLink.of(helper.getLevel().dimension(),
                helper.absolutePos(new BlockPos(1, 1, 1))));
        return stack;
    }

    static void inventory(GameTestHelper helper) {
        var player = player(helper);
        try {
            WirelessTerminalItem.openFromKey(player);
            if (player.containerMenu != player.inventoryMenu) { helper.fail("missing source opened terminal"); return; }
            player.getInventory().setItem(18, linked(helper));
            player.setPos(player.position().add(10000, 0, 0));
            WirelessTerminalItem.openFromKey(player);
            if (player.containerMenu != player.inventoryMenu) { helper.fail("key bypassed wireless range"); return; }
            player.setPos(net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
            WirelessTerminalItem.openFromKey(player);
            if (!(player.containerMenu instanceof TerminalMenu menu) || !menu.hasCraftingGrid() || !menu.stillValid(player)) {
                helper.fail("inventory key source did not open a valid crafting terminal"); return;
            }
            var slot = menu.slots.stream().filter(candidate -> candidate.container == player.getInventory()
                    && candidate.getContainerSlot() == 18).findFirst().orElseThrow();
            for (var input : java.util.List.of(ContainerInput.PICKUP, ContainerInput.QUICK_MOVE, ContainerInput.THROW))
                menu.clicked(slot.index, 0, input, player);
            if (slot.mayPickup(player) || slot.mayPlace(ItemStack.EMPTY) || player.getInventory().getItem(18).isEmpty()
                    || !menu.getCarried().isEmpty()) { helper.fail("inventory hotkey source moved through slot actions"); return; }
            WirelessTerminalItem.reopen(player);
            if (!(player.containerMenu instanceof TerminalMenu resized) || resized == menu || !resized.hasCraftingGrid()
                    || !resized.stillValid(player)) { helper.fail("resize lost inventory source or crafting mode"); return; }
            // A second held terminal cannot keep the grant alive after its original source disappears.
            player.getInventory().setItem(0, player.getInventory().getItem(18).copy());
            player.getInventory().setSelectedSlot(0);
            player.getInventory().setItem(18, ItemStack.EMPTY);
            if (resized.stillValid(player)) { helper.fail("missing inventory source fell back to another terminal"); return; }
            helper.succeed();
        } finally { player.closeContainer(); WirelessSession.clear(player); }
    }

    static void curios(GameTestHelper helper) {
        if (net.neoforged.fml.ModList.get().isLoaded("curios")) CuriosTerminalGameTests.run(helper);
        else helper.succeed(); // The vanilla runner also proves source discovery does not load optional APIs.
    }

    static void backpack(GameTestHelper helper) {
        if (net.neoforged.fml.ModList.get().isLoaded("sophisticatedbackpacks")) BackpackKeyGameTests.run(helper);
        else {
            var player = player(helper);
            vstorage.compat.sophisticated.SophisticatedSupport.openTerminalFromKey(player);
            WirelessTerminalItem.openFromKey(player);
            if (player.containerMenu != player.inventoryMenu) helper.fail("absent backpack mod opened a terminal");
            else helper.succeed();
        }
    }
}
