package vstorage.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import net.p3pp3rf1y.sophisticatedcore.upgrades.FilterLogic;
import net.p3pp3rf1y.sophisticatedcore.upgrades.ITickableUpgrade;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.compat.sophisticated.BackpackTerminalContainer;
import vstorage.compat.sophisticated.SophisticatedSupport;
import vstorage.menu.TerminalMenu;
import vstorage.network.NetworkGraphData;
import vstorage.network.payload.KeepMarkPayload;
import vstorage.network.payload.StripActionPayload;
import vstorage.registry.VSAttachments;
import vstorage.registry.VSBlocks;
import vstorage.settings.KeepList;
import vstorage.settings.TerminalLayout;

/** Real backpack refill and both dump destinations must agree without modifying item components. */
final class BackpackDepositGameTests {
    private BackpackDepositGameTests() {}

    static void run(GameTestHelper helper, ServerPlayer player, StorageContainerMenuBase<?> menu,
            BackpackTerminalContainer terminal, ChestBlockEntity chest, BlockPos link) {
        var inventory = player.getInventory();
        var backpack = menu.getStorageWrapper().getInventoryHandler();
        List<ItemStack> playerBefore = new ArrayList<>();
        List<ItemStack> bagBefore = new ArrayList<>();
        List<ItemStack> chestBefore = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) playerBefore.add(inventory.getItem(i).copy());
        for (int i = 0; i < backpack.size(); i++) bagBefore.add(backpack.getInternalStack(i).copy());
        for (int i = 0; i < chest.getContainerSize(); i++) chestBefore.add(chest.getItem(i).copy());
        var keepBefore = player.getData(VSAttachments.KEEP_LIST.get());
        BlockPos terminalPos = new BlockPos(0, 1, 1);
        try {
            for (int i = 1; i < inventory.getContainerSize(); i++) inventory.setItem(i, ItemStack.EMPTY);
            for (int i = 0; i < backpack.size(); i++) backpack.setStackInSlot(i, ItemStack.EMPTY);
            player.setData(VSAttachments.KEEP_LIST.get(), new KeepList(false, false, false, Set.of()));
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            inventory.setItem(17, rocket.copyWithCount(16));
            helper.setBlock(terminalPos, VSBlocks.STORAGE_TERMINAL.get());
            var data = NetworkGraphData.get(helper.getLevel());
            data.flushPendingUpdates();
            var full = new TerminalMenu(45, inventory, helper.absolutePos(terminalPos), TerminalLayout.DEFAULT,
                    false, false, null, true);
            int slot = full.slots.stream().filter(s -> s.container == inventory && s.getContainerSlot() == 17)
                    .findFirst().orElseThrow().index;
            full.handle(new KeepMarkPayload(full.containerId, slot));
            int nativeSlot = menu.slots.stream().filter(s -> s.container == inventory && s.getContainerSlot() == 17)
                    .findFirst().orElseThrow().index;
            SophisticatedSupport.handleKeepMark(player, new KeepMarkPayload(menu.containerId + 1, nativeSlot));
            if (!player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(17))
                helper.fail("stale backpack lock request changed protection");
            SophisticatedSupport.handleKeepMark(player, new KeepMarkPayload(menu.containerId, nativeSlot));
            if (player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(17))
                helper.fail("native backpack lock control did not unlock slot");
            SophisticatedSupport.handleKeepMark(player, new KeepMarkPayload(menu.containerId, nativeSlot));
            if (!ItemResource.of(rocket).matches(inventory.getItem(17)))
                helper.fail("lock changed rocket identity before real refill");
            backpack.setStackInSlot(0, rocket.copyWithCount(48));
            try {
                var type = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.upgrades.refill.RefillUpgradeWrapper");
                var upgrade = new ItemStack(BuiltInRegistries.ITEM.getValue(
                        Identifier.fromNamespaceAndPath("sophisticatedbackpacks", "refill_upgrade")));
                Object refill = type.getConstructor(IStorageWrapper.class, ItemStack.class, Consumer.class)
                        .newInstance(menu.getStorageWrapper(), upgrade, (Consumer<ItemStack>) ignored -> {});
                var filters = (FilterLogic) type.getMethod("getFilterLogic").invoke(refill);
                filters.getFilterHandler().initFilters(List.of(rocket.copy()));
                filters.setMatchComponents(true);
                ((ITickableUpgrade) refill).tick(player, helper.getLevel(), player.blockPosition());
            } catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot construct real refill upgrade", e); }
            if (inventory.getItem(17).getCount() != 64 || inventory.countItem(Items.FIREWORK_ROCKET) != 64
                    || !backpack.getInternalStack(0).isEmpty())
                helper.fail("real backpack refill split locked rockets or did not fill original stack");

            inventory.setItem(18, new ItemStack(Items.DIRT, 5));
            dump(player, StripActionPayload.Action.DEPOSIT_PLAYER_TO_BACKPACK);
            if (!inventory.getItem(18).isEmpty() || inventory.getItem(17).getCount() != 64
                    || !inventory.getItem(0).getItem().equals(playerBefore.getFirst().getItem())
                    || backpack.getInternalStack(0).getCount() != 5 || !backpack.getInternalStack(0).is(Items.DIRT))
                helper.fail("Backpack dump ignored slot protection or locked owner backpack");

            for (int i = 0; i < backpack.size(); i++) backpack.setStackInSlot(i, new ItemStack(Items.STONE, 64));
            backpack.setStackInSlot(0, new ItemStack(Items.STONE, 63));
            inventory.setItem(18, new ItemStack(Items.STONE, 5));
            dump(player, StripActionPayload.Action.DEPOSIT_PLAYER_TO_BACKPACK);
            if (backpack.getInternalStack(0).getCount() != 64 || inventory.getItem(18).getCount() != 4)
                helper.fail("partial Backpack dump lost refused items");
            dump(player, StripActionPayload.Action.DEPOSIT_PLAYER_TO_BACKPACK);
            if (inventory.getItem(18).getCount() != 4) helper.fail("full Backpack dump consumed refused items");
            terminal.setIsOpen(false);
            backpack.setStackInSlot(0, ItemStack.EMPTY);
            dump(player, StripActionPayload.Action.DEPOSIT_PLAYER_TO_BACKPACK);
            if (inventory.getItem(18).getCount() != 4) helper.fail("closed terminal tab accepted Backpack dump");
            terminal.setIsOpen(true);
            for (int i = 0; i < backpack.size(); i++) backpack.setStackInSlot(i, ItemStack.EMPTY);
            chest.clearContent();
            data.index().refresh(helper.getLevel(), link.asLong(), data.clusters().membersOf(link.asLong()));
            dump(player, StripActionPayload.Action.DEPOSIT_PLAYER);
            if (!inventory.getItem(18).isEmpty() || chest.countItem(Items.STONE) != 4
                    || !backpack.getInternalStack(0).isEmpty() || inventory.getItem(17).getCount() != 64)
                helper.fail("System dump used backpack destination or ignored protected refill slot");
        } finally {
            terminal.setIsOpen(true);
            for (int i = 0; i < backpack.size(); i++) backpack.setStackInSlot(i, bagBefore.get(i));
            // Keep the owner stack object in slot zero: replacing it rebuilds Core's wrapper/containers and
            // would make the caller's native crafting-container reference stale even with the same UUID.
            for (int i = 1; i < inventory.getContainerSize(); i++) inventory.setItem(i, playerBefore.get(i));
            for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, chestBefore.get(i));
            player.setData(VSAttachments.KEEP_LIST.get(), keepBefore);
            helper.setBlock(terminalPos, Blocks.AIR);
            var data = NetworkGraphData.get(helper.getLevel());
            data.flushPendingUpdates();
            data.index().refresh(helper.getLevel(), link.asLong(), data.clusters().membersOf(link.asLong()));
            menu.broadcastChanges();
        }
    }

    private static void dump(ServerPlayer player, StripActionPayload.Action action) {
        SophisticatedSupport.handleStrip(player, new StripActionPayload(action, ItemResource.EMPTY, 0, false, Long.MIN_VALUE));
    }
}
