package vstorage.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.GameType;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import vstorage.compat.sophisticated.BackpackTerminalContainer;
import vstorage.compat.sophisticated.SophisticatedSupport;
import vstorage.network.NetworkGraphData;
import vstorage.network.payload.StripActionPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.registry.VSBlocks;
import vstorage.registry.VSDataComponents;
import vstorage.registry.VSItems;
import vstorage.wireless.WirelessLink;
import vstorage.wireless.WirelessReach;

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
        crafting(helper, player, menu, target, link);
    }

    private static void crafting(GameTestHelper helper, ServerPlayer player, StorageContainerMenuBase<?> menu,
            int upgradeSlot, WirelessLink link) {
        helper.setBlock(new BlockPos(1, 1, 1), VSBlocks.NETWORK_HUB.get());
        helper.setBlock(new BlockPos(2, 1, 1), VSBlocks.STORAGE_TRIM.get());
        helper.setBlock(new BlockPos(3, 1, 1), VSBlocks.STORAGE_LINK.get());
        helper.setBlock(new BlockPos(3, 1, 2), Blocks.CHEST);
        helper.setBlock(new BlockPos(1, 2, 1), VSBlocks.RESONATOR.get());
        var level = helper.getLevel();
        var data = NetworkGraphData.get(level);
        data.flushPendingUpdates();
        var storageLink = helper.absolutePos(new BlockPos(3, 1, 1));
        var chest = (ChestBlockEntity) level.getBlockEntity(helper.absolutePos(new BlockPos(3, 1, 2)));
        chest.setItem(0, new ItemStack(Items.OAK_LOG, 8));
        data.index().refresh(level, storageLink.asLong(), data.clusters().membersOf(storageLink.asLong()));
        player.setPos(link.pos().getX() + 0.5, link.pos().getY() + 1, link.pos().getZ() + 0.5);
        if (!WirelessReach.resolve(level, link, player).connected()) {
            helper.fail("setup: crafting test cannot reach its linked network");
            return;
        }

        BackpackTerminalContainer crafting = terminal(menu);
        if (crafting.getSlots().size() != 15) {
            helper.fail("terminal upgrade lacks crafting inputs, result or five equipment slots");
            return;
        }
        crafting.setIsOpen(true);
        SophisticatedSupport.handleStrip(player, action(StripActionPayload.Action.WITHDRAW_CARRIED, 1));
        if (!menu.getCarried().is(Items.OAK_LOG) || menu.getCarried().getCount() != 1
                || chest.getItem(0).getCount() != 7) {
            helper.fail("network withdrawal did not move exactly one ingredient onto the native cursor");
            return;
        }
        menu.clicked(crafting.getSlots().getFirst().index, 0, ContainerInput.PICKUP, player);
        if (!menu.getCarried().isEmpty() || !crafting.getSlots().get(9).getItem().is(Items.OAK_PLANKS)) {
            helper.fail("placing a withdrawn ingredient in the real crafting input did not resolve its recipe");
            return;
        }
        menu.clicked(crafting.getSlots().get(9).index, 0, ContainerInput.PICKUP, player);
        if (!menu.getCarried().is(Items.OAK_PLANKS) || menu.getCarried().getCount() != 4
                || crafting.getSlots().getFirst().getItem().getCount() != 1 || chest.getItem(0).getCount() != 6) {
            helper.fail("crafting did not produce four planks and consume one linked-network log");
            return;
        }
        menu.setCarried(ItemStack.EMPTY);

        // Size travels through Core's authenticated settings channel and persists with the upgrade itself.
        CompoundTag size = new CompoundTag();
        size.putInt("columns", 14);
        size.putInt("rows", 11);
        crafting.handlePacket(size);

        // Rebuild the wrapper from the removed stack, as opening another backpack or reloading the menu does.
        menu.clicked(upgradeSlot, 0, ContainerInput.PICKUP, player);
        menu.clicked(upgradeSlot, 0, ContainerInput.PICKUP, player);
        crafting = terminal(menu);
        crafting.setIsOpen(true);
        if (crafting.columns() != 14 || crafting.rows() != 11) {
            helper.fail("removing and reinserting the upgrade lost its terminal dimensions");
            return;
        }
        if (!crafting.getSlots().getFirst().getItem().is(Items.OAK_LOG)
                || crafting.getSlots().getFirst().getItem().getCount() != 1
                || !crafting.getSlots().get(9).getItem().is(Items.OAK_PLANKS)) {
            helper.fail("removing and reinserting the upgrade lost its crafting input or recipe");
            return;
        }
        SophisticatedSupport.handleStrip(player, action(StripActionPayload.Action.REFILL_GRID, 0));
        if (crafting.getSlots().getFirst().getItem().getCount() != 7 || !chest.getItem(0).isEmpty()) {
            helper.fail("refill did not conserve the ingredient between grid and network");
            return;
        }
        for (int i = 0; i < chest.getContainerSize(); i++) {
            chest.setItem(i, new ItemStack(Items.DIRT, 64));
        }
        data.index().refresh(level, storageLink.asLong(), data.clusters().membersOf(storageLink.asLong()));
        SophisticatedSupport.handleStrip(player, action(StripActionPayload.Action.CLEAR_GRID, 0));
        if (crafting.getSlots().getFirst().getItem().getCount() != 7
                || !crafting.getSlots().get(9).getItem().is(Items.OAK_PLANKS)) {
            helper.fail("clearing into a full network lost crafting inputs or their valid result");
            return;
        }
        chest.clearContent();
        data.index().refresh(level, storageLink.asLong(), data.clusters().membersOf(storageLink.asLong()));
        SophisticatedSupport.handleStrip(player, action(StripActionPayload.Action.CLEAR_GRID, 0));
        if (!crafting.getSlots().getFirst().getItem().isEmpty() || chest.getItem(0).getCount() != 7
                || !crafting.getSlots().get(9).getItem().isEmpty()) {
            helper.fail("clear did not return inputs and invalidate the real crafting result");
            return;
        }
        // With no network ingredients left, shift-crafting must consume the grid and stop without duplication.
        chest.setItem(0, ItemStack.EMPTY);
        data.index().refresh(level, storageLink.asLong(), data.clusters().membersOf(storageLink.asLong()));
        menu.setCarried(new ItemStack(Items.OAK_LOG, 3));
        menu.clicked(crafting.getSlots().getFirst().index, 0, ContainerInput.PICKUP, player);
        // The real server broadcasts between input packets; Core's supplied slots cache the last handler stack.
        menu.broadcastChanges();
        menu.clicked(crafting.getSlots().get(9).index, 0, ContainerInput.QUICK_MOVE, player);
        int planks = player.getInventory().countItem(Items.OAK_PLANKS);
        if (planks != 12 || !crafting.getSlots().getFirst().getItem().isEmpty()
                || !crafting.getSlots().get(9).getItem().isEmpty()) {
            helper.fail("shift-crafting must produce twelve planks from three logs and stop; got " + planks
                    + ", input=" + crafting.getSlots().getFirst().getItem()
                    + ", result=" + crafting.getSlots().get(9).getItem());
            return;
        }
        recipeTransfer(helper, player, menu, crafting, chest, storageLink);
        equipmentAndKeepList(helper, player, menu, crafting);
        workstation(helper, player, menu, crafting, chest, storageLink);
        helper.succeed();
    }

    private static void equipmentAndKeepList(GameTestHelper helper, ServerPlayer player,
            StorageContainerMenuBase<?> menu, BackpackTerminalContainer crafting) {
        var helmet = crafting.getSlots().get(10);
        if (helmet.mayPlace(new ItemStack(Items.DIRT))) helper.fail("armor HUD accepts a non-armor item");
        menu.setCarried(new ItemStack(Items.IRON_HELMET));
        menu.clicked(helmet.index, 0, ContainerInput.PICKUP, player);
        if (!menu.getCarried().isEmpty() || !helmet.getItem().is(Items.IRON_HELMET))
            helper.fail("armor HUD did not equip the real player armor slot");
        player.getInventory().setItem(1, new ItemStack(Items.COBBLESTONE, 2));
        player.getInventory().setItem(9, new ItemStack(Items.DIRT, 3));
        player.getInventory().setItem(net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND,
                new ItemStack(Items.TORCH, 4));
        SophisticatedSupport.handleStrip(player, action(StripActionPayload.Action.DEPOSIT_PLAYER, 0));
        if (player.getInventory().getItem(1).getCount() != 2 || !helmet.getItem().is(Items.IRON_HELMET)
                || player.getInventory().getItem(net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND).getCount() != 4
                || !player.getInventory().getItem(9).isEmpty()) helper.fail("H/O/A defaults did not protect equipment and hotbar");
        var depositAll = vstorage.settings.KeepList.DEFAULT.withHotbar(false).withOffhand(false).withArmour(false);
        SophisticatedSupport.handleKeepList(player, new vstorage.network.payload.KeepListPayload(menu.containerId + 1, depositAll));
        if (!player.getData(vstorage.registry.VSAttachments.KEEP_LIST.get()).equals(vstorage.settings.KeepList.DEFAULT))
            helper.fail("stale backpack id changed the player's keep settings");
        SophisticatedSupport.handleKeepList(player, new vstorage.network.payload.KeepListPayload(menu.containerId, depositAll));
        SophisticatedSupport.handleStrip(player, action(StripActionPayload.Action.DEPOSIT_PLAYER, 0));
        if (!player.getInventory().getItem(1).isEmpty() || !helmet.getItem().isEmpty()
                || !player.getInventory().getItem(net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND).isEmpty()
                || player.getInventory().getItem(0).isEmpty()) helper.fail("disabled H/O/A failed deposit or moved the open backpack");
        ItemStack cursed = new ItemStack(Items.IRON_HELMET);
        cursed.enchant(helper.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.BINDING_CURSE), 1);
        helmet.setByPlayer(cursed);
        if (helmet.mayPickup(player)) helper.fail("armor HUD bypasses binding curse");
        SophisticatedSupport.handleStrip(player, action(StripActionPayload.Action.DEPOSIT_PLAYER, 0));
        if (!ItemStack.matches(helmet.getItem(), cursed)) helper.fail("bulk deposit bypasses binding curse");
    }

    private static void workstation(GameTestHelper helper, ServerPlayer player, StorageContainerMenuBase<?> menu,
            BackpackTerminalContainer crafting, ChestBlockEntity chest, BlockPos storageLink) {
        helper.setBlock(new BlockPos(1, 1, 2), VSBlocks.TOOL_LINK.get());
        helper.setBlock(new BlockPos(1, 1, 3), Blocks.STONECUTTER);
        var level = helper.getLevel();
        var data = NetworkGraphData.get(level);
        data.flushPendingUpdates();
        chest.clearContent();
        chest.setItem(0, new ItemStack(Items.STONE, 5));
        data.index().refresh(level, storageLink.asLong(), data.clusters().membersOf(storageLink.asLong()));
        long stationPos = helper.absolutePos(new BlockPos(1, 1, 3)).asLong();
        var page = SophisticatedSupport.workstationMenu(player, menu.containerId).orElseThrow();
        refreshAfterRecovery(helper, player, menu, linkOf(crafting), data.index().version());
        if (SophisticatedSupport.workstationMenu(player, menu.containerId + 1).isPresent())
            helper.fail("stale backpack id resolved a workstation delegate");
        page.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.OPEN, storageLink.asLong()));
        if (page.inlineStation() != null) helper.fail("a forged station position opened a page");
        page.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.OPEN, stationPos));
        if (!(page.inlineStation() instanceof net.minecraft.world.inventory.StonecutterMenu stonecutter)
                || player.containerMenu != menu) helper.fail("opening a workstation replaced the backpack menu");
        var station = page.inlineStation();
        SophisticatedSupport.handleStrip(player, new StripActionPayload(StripActionPayload.Action.WITHDRAW_CARRIED,
                ItemResource.of(Items.STONE), 3, false, Long.MIN_VALUE));
        page.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, stationPos, 0, 0,
                ContainerInput.PICKUP));
        if (!menu.getCarried().isEmpty() || station.getSlot(0).getItem().getCount() != 3 || chest.getItem(0).getCount() != 2)
            helper.fail("network ingredient transfer into a workstation did not conserve items");
        page.handle(new vstorage.network.payload.StationInlineButtonPayload(menu.containerId, stationPos + 1, 0));
        if (!station.getSlot(1).getItem().isEmpty()) helper.fail("stale station button changed the selected recipe");
        page.handle(new vstorage.network.payload.StationInlineButtonPayload(menu.containerId, stationPos, 0));
        ItemStack result = station.getSlot(1).getItem().copy();
        if (result.isEmpty()) helper.fail("native workstation button did not select a stonecutting recipe");
        page.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, stationPos, 1, 0,
                ContainerInput.PICKUP));
        if (!ItemStack.matches(menu.getCarried(), result) || station.getSlot(0).getItem().getCount() != 2)
            helper.fail("native workstation output did not use the backpack cursor or consume one input");
        for (var slot : station.slots) {
            if (slot.container == player.getInventory() && slot.getContainerSlot() == 0) {
                page.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, stationPos,
                        slot.index, 0, ContainerInput.PICKUP));
            }
        }
        if (player.getInventory().getItem(0).isEmpty() || !ItemStack.matches(menu.getCarried(), result))
            helper.fail("workstation payload bypassed the backpack's locked owner slot");
        page.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.CRAFTING, 0L));
        if (page.inlineStation() != null || player.getInventory().countItem(Items.STONE) != 2
                || !ItemStack.matches(menu.getCarried(), result) || player.containerMenu != menu)
            helper.fail("leaving a workstation lost inputs, cursor or the backpack menu");
        page.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.OPEN, stationPos));
        menu.setCarried(new ItemStack(Items.STONE));
        page.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, stationPos, 0, 0,
                ContainerInput.PICKUP));
        helper.setBlock(new BlockPos(1, 1, 3), Blocks.AIR);
        for (int tick = 0; tick < 20; tick++) page.tickInlineStation();
        if (page.inlineStation() != null || player.getInventory().countItem(Items.STONE) != 3)
            helper.fail("broken workstation page did not close and return its input");
        furnaceXp(helper, player, menu, crafting, stationPos);
        crafting.setIsOpen(false);
        if (SophisticatedSupport.workstationMenu(player, menu.containerId).isPresent())
            helper.fail("a closed backpack tab accepted workstation actions");
    }

    private static BackpackTerminalContainer terminal(StorageContainerMenuBase<?> menu) {
        return (BackpackTerminalContainer) menu.getUpgradeContainers().values().stream()
                .filter(BackpackTerminalContainer.class::isInstance).findFirst().orElseThrow();
    }

    private static void recipeTransfer(GameTestHelper helper, ServerPlayer player, StorageContainerMenuBase<?> menu,
            BackpackTerminalContainer crafting, ChestBlockEntity chest, BlockPos storageLink) {
        for (int i = 1; i < 36; i++) player.getInventory().setItem(i, ItemStack.EMPTY);
        chest.clearContent();
        chest.setItem(0, new ItemStack(Items.OAK_PLANKS, 8));
        crafting.getSlots().get(8).set(new ItemStack(Items.DIRT, 2));
        var data = NetworkGraphData.get(helper.getLevel());
        data.index().refresh(helper.getLevel(), storageLink.asLong(), data.clusters().membersOf(storageLink.asLong()));
        var wanted = new java.util.ArrayList<ItemResource>(java.util.Collections.nCopies(9, ItemResource.EMPTY));
        for (int i : new int[]{0, 1, 3, 4}) wanted.set(i, ItemResource.of(Items.OAK_PLANKS));
        var transfer = new vstorage.network.payload.RecipeTransferPayload(menu.containerId, wanted, false,
                "minecraft:crafting_table");
        SophisticatedSupport.handleRecipeTransfer(player, new vstorage.network.payload.RecipeTransferPayload(
                menu.containerId + 1, wanted, false));
        if (chest.getItem(0).getCount() != 8 || !crafting.getSlots().get(8).getItem().is(Items.DIRT))
            helper.fail("stale JEI transfer changed backpack inputs or network items");
        SophisticatedSupport.handleRecipeTransfer(player, transfer);
        if (chest.getItem(0).getCount() != 4 || player.getInventory().countItem(Items.DIRT) != 2
                || !crafting.getSlots().get(8).getItem().isEmpty()
                || !crafting.getSlots().get(9).getItem().is(Items.CRAFTING_TABLE))
            helper.fail("JEI network transfer did not replace old inputs and resolve a shaped recipe");
        // Max transfer counts the existing grid too, then stops at two complete sets without creating items.
        SophisticatedSupport.handleRecipeTransfer(player, new vstorage.network.payload.RecipeTransferPayload(
                menu.containerId, wanted, true, "minecraft:crafting_table"));
        for (int i : new int[]{0, 1, 3, 4}) if (crafting.getSlots().get(i).getItem().getCount() != 2)
            helper.fail("JEI max transfer did not fill two complete shaped recipe sets");
        if (!chest.getItem(0).isEmpty()) helper.fail("JEI max transfer left an available complete recipe behind");
        var before = crafting.getSlots().subList(0, 9).stream().map(slot -> slot.getItem().copy()).toList();
        var impossible = new java.util.ArrayList<>(wanted);
        impossible.set(4, ItemResource.of(Items.DIAMOND));
        SophisticatedSupport.handleRecipeTransfer(player,
                new vstorage.network.payload.RecipeTransferPayload(menu.containerId, impossible, false));
        for (int i = 0; i < 9; i++) if (!ItemStack.matches(before.get(i), crafting.getSlots().get(i).getItem()))
            helper.fail("failed JEI transfer replaced or lost persistent inputs");
        var locked = new java.util.ArrayList<ItemResource>(java.util.Collections.nCopies(9, ItemResource.EMPTY));
        locked.set(0, ItemResource.of(player.getInventory().getItem(0)));
        SophisticatedSupport.handleRecipeTransfer(player,
                new vstorage.network.payload.RecipeTransferPayload(menu.containerId, locked, false));
        if (player.getInventory().getItem(0).isEmpty()) helper.fail("JEI transfer consumed the locked owner backpack");
        SophisticatedSupport.handleStrip(player, new StripActionPayload(StripActionPayload.Action.CLEAR_GRID,
                ItemResource.EMPTY, 0, false, Long.MIN_VALUE));
        chest.clearContent();
        var namedLog = new ItemStack(Items.OAK_LOG);
        namedLog.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("JEI component fixture"));
        chest.setItem(0, namedLog.copy());
        data.index().refresh(helper.getLevel(), storageLink.asLong(), data.clusters().membersOf(storageLink.asLong()));
        var componentRecipe = new java.util.ArrayList<ItemResource>(java.util.Collections.nCopies(9, ItemResource.EMPTY));
        componentRecipe.set(0, ItemResource.of(namedLog));
        SophisticatedSupport.handleRecipeTransfer(player, new vstorage.network.payload.RecipeTransferPayload(
                menu.containerId, componentRecipe, false, "minecraft:oak_planks"));
        if (!ItemStack.matches(crafting.getSlots().getFirst().getItem(), namedLog)
                || !chest.getItem(0).isEmpty() || !crafting.getSlots().get(9).getItem().is(Items.OAK_PLANKS))
            helper.fail("JEI transfer stripped components or requested a nonexistent default-component ingredient");
        SophisticatedSupport.handleStrip(player, new StripActionPayload(StripActionPayload.Action.CLEAR_GRID,
                ItemResource.EMPTY, 0, false, Long.MIN_VALUE));
    }

    private static void furnaceXp(GameTestHelper helper, ServerPlayer player, StorageContainerMenuBase<?> menu,
            BackpackTerminalContainer crafting, long stationPos) {
        var level = helper.getLevel();
        var data = NetworkGraphData.get(level);
        BlockPos furnacePos = BlockPos.of(stationPos);
        long toolLink = helper.absolutePos(new BlockPos(1, 1, 2)).asLong();
        helper.setBlock(new BlockPos(1, 1, 3), Blocks.FURNACE);
        var furnace = (net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity) level.getBlockEntity(furnacePos);
        furnace.setItem(0, new ItemStack(Items.IRON_ORE, 10));
        furnace.setItem(1, new ItemStack(Items.COAL, 2));
        for (int i = 0; i < 2200; i++) net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity.serverTick(
                level, furnacePos, level.getBlockState(furnacePos), furnace);
        if (furnace.getItem(2).getCount() != 10) helper.fail("setup: furnace did not smelt ten iron ingots");
        int originalXp = player.totalExperience;
        var page = SophisticatedSupport.workstationMenu(player, menu.containerId).orElseThrow();
        page.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.OPEN, stationPos));
        if (!(page.inlineStation() instanceof net.minecraft.world.inventory.FurnaceMenu)
                || data.bankedXp(toolLink) != 7 || !furnace.recipesUsed.isEmpty()
                || player.totalExperience != originalXp)
            helper.fail("remote furnace open did not bank seven earned XP exactly once");
        menu.setCarried(ItemStack.EMPTY);
        page.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, stationPos, 2, 0,
                ContainerInput.PICKUP));
        if (!menu.getCarried().is(Items.IRON_INGOT) || menu.getCarried().getCount() != 10
                || data.bankedXp(toolLink) != 7 || player.totalExperience != originalXp)
            helper.fail("furnace result pickup lost output or paid banked XP twice");
        vstorage.station.StationXp.claim(player);
        vstorage.station.StationXp.claim(player);
        if (data.bankedXp(toolLink) != 0 || player.totalExperience != originalXp + 7)
            helper.fail("repeat furnace XP claim duplicated or lost experience");
        // A claim harvests newly cooked XP too, even if automation already removed the output stack.
        furnace.setItem(0, new ItemStack(Items.IRON_ORE, 10));
        furnace.setItem(1, new ItemStack(Items.COAL, 2));
        for (int i = 0; i < 2200; i++) net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity.serverTick(
                level, furnacePos, level.getBlockState(furnacePos), furnace);
        page.inlineStation().broadcastChanges();
        if (data.bankedXp(toolLink) != 7 || !furnace.recipesUsed.isEmpty())
            helper.fail("furnace output sync did not refresh its XP bank without polling");
        furnace.setItem(2, ItemStack.EMPTY);
        vstorage.station.StationXp.claim(player);
        if (data.bankedXp(toolLink) != 0 || !furnace.recipesUsed.isEmpty() || player.totalExperience != originalXp + 14)
            helper.fail("XP claim missed furnace ledger after output was removed by automation");
        furnace.setItem(0, new ItemStack(Items.IRON_ORE, 10));
        furnace.setItem(1, new ItemStack(Items.COAL, 2));
        for (int i = 0; i < 2200; i++) net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity.serverTick(
                level, furnacePos, level.getBlockState(furnacePos), furnace);
        furnace.setItem(2, ItemStack.EMPTY);
        if (furnace.recipesUsed.isEmpty()) helper.fail("setup: automated extraction did not leave earned furnace XP");
        vstorage.station.StationXp.claim(player);
        if (data.bankedXp(toolLink) != 0 || !furnace.recipesUsed.isEmpty() || player.totalExperience != originalXp + 21)
            helper.fail("XP claim did not harvest the real furnace ledger after automated output extraction");
        int cap = vstorage.config.VSConfig.SERVER.xpBankCap.get();
        data.bankXp(toolLink, cap);
        furnace.setItem(0, new ItemStack(Items.IRON_ORE, 10));
        furnace.setItem(1, new ItemStack(Items.COAL, 2));
        for (int i = 0; i < 2200; i++) net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity.serverTick(
                level, furnacePos, level.getBlockState(furnacePos), furnace);
        vstorage.station.StationXp.send(player, data, toolLink);
        int overflow = level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class,
                new net.minecraft.world.phys.AABB(furnacePos).inflate(2)).stream()
                .mapToInt(net.minecraft.world.entity.ExperienceOrb::getValue).sum();
        if (data.bankedXp(toolLink) != cap || overflow != 7 || !furnace.recipesUsed.isEmpty())
            helper.fail("full furnace XP bank did not preserve its seven-point overflow as real orbs");
        page.closeStationPage(player);
        vstorage.station.StationXp.claim(player);
        if (data.bankedXp(toolLink) != cap) helper.fail("closed furnace session accepted an XP claim");
        data.takeBankedXp(toolLink);
    }

    private static WirelessLink linkOf(BackpackTerminalContainer crafting) {
        return java.util.Objects.requireNonNull(crafting.getUpgradeWrapper().link());
    }

    private static void refreshAfterRecovery(GameTestHelper helper, ServerPlayer player,
            StorageContainerMenuBase<?> menu, WirelessLink link, long revision) {
        var packets = new java.util.ArrayList<Packet<?>>();
        var previousConnection = player.connection;
        player.connection = new ServerGamePacketListenerImpl(helper.getLevel().getServer(),
                new Connection(PacketFlow.SERVERBOUND), player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) { packets.add(packet); }
        };
        try {
            SophisticatedSupport.handleStrip(player, StripActionPayload.refresh(revision,
                    vstorage.network.graph.NetworkStatus.ACTIVE));
            if (!packets.isEmpty()) helper.fail("unchanged online polling sent a redundant snapshot");
            SophisticatedSupport.handleStrip(player, StripActionPayload.refresh(revision,
                    vstorage.network.graph.NetworkStatus.INERT));
            if (packets.size() != 1) helper.fail("online recovery with unchanged items did not send a snapshot");
            packets.clear();
            player.setPos(link.pos().getX() + 10000, link.pos().getY(), link.pos().getZ());
            SophisticatedSupport.handleStrip(player, StripActionPayload.refresh(revision,
                    vstorage.network.graph.NetworkStatus.ACTIVE));
            if (packets.size() != 1) helper.fail("loss of wireless reach did not report offline state");
            packets.clear();
            player.setPos(link.pos().getX() + 0.5, link.pos().getY() + 1, link.pos().getZ() + 0.5);
            SophisticatedSupport.handleStrip(player, StripActionPayload.refresh(Long.MIN_VALUE,
                    vstorage.network.graph.NetworkStatus.INERT));
            if (packets.size() != 1) helper.fail("wireless recovery did not send a fresh online snapshot");
            var recovered = SophisticatedSupport.workstationMenu(player, menu.containerId).orElseThrow();
            recovered.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                    vstorage.network.payload.StationActionPayload.Action.LIST, 0L));
            if (packets.size() != 2) helper.fail("online backpack could not reload its workstation list");
            helper.setBlock(new BlockPos(0, 1, 1), VSBlocks.ARTISAN_BENCH.get());
            var data = NetworkGraphData.get(helper.getLevel());
            data.flushPendingUpdates();
            BlockPos storageLink = helper.absolutePos(new BlockPos(3, 1, 1));
            var chest = (ChestBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(new BlockPos(3, 1, 2)));
            chest.setItem(1, new ItemStack(Items.OAK_LOG));
            // This fixture runs on tick zero; topology flush invalidates stock before the staggered scanner runs.
            data.index().refresh(helper.getLevel(), storageLink.asLong(), data.clusters().membersOf(storageLink.asLong()));
            packets.clear();
            SophisticatedSupport.handleStrip(player, StripActionPayload.refresh(data.index().version(),
                    vstorage.network.graph.NetworkStatus.ACTIVE, false));
            if (packets.size() != 1 || !(packets.getFirst()
                    instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket snapshot)
                    || !(snapshot.payload() instanceof vstorage.network.payload.StripSyncPayload strip)
                    || !strip.canCraft()) helper.fail("backpack did not report its linked Artisan Bench Craft control");
            packets.clear();
            recovered.handle(new vstorage.network.payload.CraftQueryPayload(menu.containerId,
                    ItemResource.of(Items.OAK_PLANKS), 4, ItemResource.EMPTY, vstorage.network.sync.PlanEntry.NO_RECIPE, false));
            if (packets.size() != 1 || !(packets.getFirst()
                    instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket response)
                    || !(response.payload() instanceof vstorage.network.payload.CraftPlanPayload plan)
                    || !plan.isComplete()) helper.fail("backpack Craft control did not resolve an Artisan Bench plan: "
                            + packets.stream().map(packet -> packet instanceof
                                    net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                                    ? custom.payload().toString() : packet.getClass().getSimpleName()).toList()
                            + " valid=" + recovered.stillValid(player) + " owner=" + menu.stillValid(player)
                            + " anchor=" + recovered.pos() + " reach=" + WirelessReach.resolve(player.level(), link, player)
                            + " stock=" + data.index().aggregate(data.wiring().linksIn(data.networkAt(recovered.pos()))));
            helper.setBlock(new BlockPos(0, 1, 1), Blocks.AIR);
            chest.setItem(1, ItemStack.EMPTY);
            data.flushPendingUpdates();
        } finally {
            player.connection = previousConnection;
        }
    }

    private static StripActionPayload action(StripActionPayload.Action action, int amount) {
        return new StripActionPayload(action, ItemResource.of(Items.OAK_LOG), amount, false, Long.MIN_VALUE);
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
