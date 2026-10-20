package vstorage.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;
import vstorage.menu.TerminalMenu;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.TerminalActionPayload;
import vstorage.registry.VSAttachments;
import vstorage.registry.VSBlocks;
import vstorage.registry.VSDataComponents;
import vstorage.registry.VSItems;
import vstorage.routing.NetworkRouter;
import vstorage.settings.KeepList;
import vstorage.settings.KeepMarks;
import vstorage.settings.TerminalLayout;
import vstorage.wireless.WirelessLink;

/**
 * The mod's gametests: the things that need a real world and cannot be asserted without one.
 *
 * <p><b>Why this file exists.</b> The build has wired {@code runGameTestServer} to the {@code vstorage}
 * namespace since Phase 1 and {@code CLAUDE.md} claimed "there is exactly one of these so far" — and there were
 * none at all, so a green run meant the server had started and nothing more. The August audit found that by
 * grepping for a test annotation and finding no matches. This is the floor being put under it.
 *
 * <p><b>What belongs here, and what does not.</b> Three layers exist and each covers what the one above cannot
 * (see {@code CLAUDE.md}): the algorithms are JUnit, because they are game-free and instant; placement,
 * rendering and gestures are the manual test plans, because they need eyes. What is left for this layer is
 * behaviour that is ordinary logic but only reachable through a live level — a real chest with a real item
 * handler, a real graph built by real block placements, real saved data. The first test is exactly that shape:
 * <p><b>The third one earned its place the day it was written.</b> {@link #cuttingACableSplitsTheNetwork} failed
 * on its first run, and not on the feature it was written for: the ordering bug it found — a change to the
 * adjacency rule applied <em>before</em> the position was lifted out of the component index, so the split
 * detection could not see the edge that had just been severed — had been in the colour-segregation path since
 * that option existed. It was invisible because the option ships off. See {@code NetworkGraphData#reseat}.
 *
 * <p>§5.6's "reject, never void" is a promise about what {@link NetworkRouter} returns when the world cannot take
 * an item, and there is no way to build a full chest without a world to put it in.
 *
 * <p>26.2's framework is the data-driven one: a test is a {@code Consumer<GameTestHelper>} in
 * {@code Registries.TEST_FUNCTION}, and a datapack {@code test_instance} file
 * names the function, the structure to run it in and the tick budget — see
 * {@code src/main/resources/data/vstorage/test_instance/}. Both halves have to agree on the id, which is why the
 * keys below are constants rather than string literals at the registration site. The structure is
 * {@code minecraft:empty}, because these tests build what they need out of blocks rather than loading a saved
 * layout, and a template checked into the repo as NBT is one nobody can review.
 */
public final class VSGameTests {
    /**
     * The test functions, as an ordinary deferred registry.
     *
     * <p><b>Not {@code TestFunctionLoader.registerLoader}, and that is worth writing down.</b> The loader hook
     * looks like the intended entry point and is unusable from a mod: {@code Registries.TEST_FUNCTION} is a
     * simple registry bootstrapped from {@code BuiltInRegistries}' own static initialiser, which runs long
     * before any mod constructor, so a loader registered from one arrives after {@code runLoaders} has already
     * been and gone. The symptom is the tests being found and then failing with "Trying to access missing test
     * function", which is exactly what the first run of this file did.
     *
     * <p>{@link DeferredRegister} against the same registry key works because NeoForge fires its register event
     * for built-in registries after that bootstrap, which is also how every other registry in this mod is
     * populated.
     */
    private static final DeferredRegister<java.util.function.Consumer<GameTestHelper>> TESTS =
            DeferredRegister.create(Registries.TEST_FUNCTION, VanillaStorage.MOD_ID);

    static {
        TESTS.register("building_surfaces", () -> BuildingSurfaceGameTests::run);
        TESTS.register("copper_mining_tools", () -> MiningToolGameTests::run);
        TESTS.register("insert_rejects_when_full", () -> VSGameTests::insertRejectsWhenFull);
        TESTS.register("hub_container_names", () -> VSGameTests::hubContainerNames);
        TESTS.register("insert_past_refusing_barrels", () -> VSGameTests::insertPastRefusingBarrels);
        TESTS.register("salvage_linked_grindstone", () -> VSGameTests::salvageLinkedGrindstone);
        TESTS.register("inline_anvil", () -> VSGameTests::inlineAnvil);
        TESTS.register("chainmail_uncraft", () -> SalvageAutomationGameTests::chainmail);
        TESTS.register("automatic_salvage", () -> SalvageAutomationGameTests::automaticSalvage);
        TESTS.register("automatic_salvage_networking", () -> SalvageAutomationGameTests::connectionlessGrinding);
        TESTS.register("wireless_inventory_key", () -> TerminalHotkeyGameTests::inventory);
        TESTS.register("wireless_curios_key", () -> TerminalHotkeyGameTests::curios);
        TESTS.register("backpack_terminal_key", () -> TerminalHotkeyGameTests::backpack);
        TESTS.register("bounded_automatic_salvage", () -> SalvageAutomationGameTests::boundedAutomation);
        TESTS.register("extract_leaves_reserve", () -> VSGameTests::extractLeavesReserve);
        TESTS.register("cutting_a_cable_splits_the_network", () -> VSGameTests::cuttingACableSplitsTheNetwork);
        TESTS.register("tool_link_only_lists_real_station", () -> VSGameTests::toolLinkOnlyListsRealStation);
        TESTS.register("held_wireless_terminal_stays_put", () -> VSGameTests::heldWirelessTerminalStaysPut);
        TESTS.register("kept_mark_keeps_one_stack", () -> VSGameTests::keptMarkKeepsOneStack);
        TESTS.register("moving_a_kept_stack_clears_it", () -> VSGameTests::movingAKeptStackClearsIt);
        TESTS.register("backpack_upgrade_slots", () -> VSGameTests::backpackUpgradeSlots);
        TESTS.register("workstation_planner_gates", () -> VSGameTests::workstationPlannerGates);
        TESTS.register("autocraft_without_grid_items", () -> VSGameTests::autocraftWithoutGridItems);
        TESTS.register("crafting_transfer_replaces_grid", () -> VSGameTests::craftingTransferReplacesGrid);
        TESTS.register("crafting_shift_amounts", () -> VSGameTests::craftingShiftAmounts);
        TESTS.register("recipe_switch_returns", () -> VSGameTests::recipeSwitchReturns);
        TESTS.register("crafting_close_is_server_owned", () -> VSGameTests::craftingCloseIsServerOwned);
        TESTS.register("autocraft_pin_is_session_scoped", () -> VSGameTests::autocraftPinIsSessionScoped);
        TESTS.register("workstation_instant_steps", () -> VSGameTests::workstationInstantSteps);
        TESTS.register("workstation_cooking_chain", () -> VSGameTests::workstationCookingChain);
        TESTS.register("workstation_interrupted_cooking", () -> VSGameTests::workstationInterruptedCooking);
        TESTS.register("workstation_blasting", () -> helper -> workstationShortFuel(helper,
                Blocks.BLAST_FURNACE, Items.RAW_IRON, Items.IRON_INGOT, "iron_ingot_from_blasting_raw_iron"));
        TESTS.register("workstation_smoking", () -> helper -> workstationShortFuel(helper,
                Blocks.SMOKER, Items.BEEF, Items.COOKED_BEEF, "cooked_beef_from_smoking"));
    }

    private VSGameTests() {}

    /** Keep the verifier's path Minecraft-only when the optional integration is absent (OVERVIEW §9.1). */
    private static void backpackUpgradeSlots(GameTestHelper helper) {
        if (!net.neoforged.fml.ModList.get().isLoaded("sophisticatedbackpacks")) {
            if (Boolean.getBoolean("vstorage.sophisticatedTests")) {
                helper.fail("Sophisticated Backpacks is missing; put its jar and Core in mods/");
            } else {
                VanillaStorage.LOGGER.info("Skipping backpack_upgrade_slots: Sophisticated Backpacks is absent");
                helper.succeed();
            }
            return;
        }
        SophisticatedUpgradeGameTests.backpackUpgradeSlots(helper);
    }

    private static final BlockPos CRAFT_CHEST = new BlockPos(3, 1, 2);
    private static final BlockPos CRAFT_BENCH = new BlockPos(1, 1, 2);
    private static final BlockPos CRAFT_LINK = new BlockPos(2, 1, 2);
    private static final BlockPos CRAFT_STATION = new BlockPos(2, 1, 3);

    /** Output notices stay on the correct network, survive resync, and end at the next menu instance. */
    private static void autocraftPinIsSessionScoped(GameTestHelper helper) {
        WirelessSession session = openWireless(helper, CRAFT_CHEST);
        if (session == null) return;
        ServerPlayer player = session.player();
        TerminalMenu menu = session.menu();
        player.containerMenu = menu;
        var notices = new vstorage.network.payload.CraftedItemPayload[1];
        player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(helper.getLevel().getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {
                if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof vstorage.network.payload.CraftedItemPayload crafted) {
                    notices[0] = crafted;
                }
            }
        };
        NetworkGraphData data = NetworkGraphData.get(helper.getLevel());
        int network = data.networkAt(menu.pos());
        ItemResource output = ItemResource.of(Items.CHEST);
        menu.notifyCrafted(player, helper.getLevel(), network + 1, output);
        if (notices[0] != null) {
            helper.fail("a different open network received an autocraft output notice");
            return;
        }
        menu.notifyCrafted(player, helper.getLevel(), network, output);
        if (notices[0] == null || notices[0].containerId() != menu.containerId
                || !notices[0].resource().equals(output)) {
            helper.fail("the open terminal did not receive its actual output notice");
            return;
        }
        menu.markCrafted(notices[0].resource());
        menu.applySync(new vstorage.network.payload.TerminalSyncPayload(menu.containerId, true,
                NetworkStatus.ACTIVE, java.util.List.of(), false, false));
        TerminalMenu reopened = new TerminalMenu(2, player.getInventory(), menu.pos(),
                TerminalLayout.DEFAULT, false, true, helper.getLevel().dimension(), false);
        if (menu.recentCrafts().rank(Items.CHEST) == 0 || reopened.recentCrafts().rank(Items.CHEST) != 0) {
            helper.fail("output pins did not survive resync or leaked into a reopened terminal");
            return;
        }
        helper.succeed();
    }

    /** Displaced inputs belong to network first, including partial refusals and component-bearing stacks. */
    private static void recipeSwitchReturns(GameTestHelper helper) {
        var network = buildNetwork(helper, CRAFT_CHEST);
        helper.setBlock(CRAFT_BENCH, VSBlocks.CRAFTING_TERMINAL.get());
        helper.setBlock(CRAFT_LINK, VSBlocks.TOOL_LINK.get());
        helper.setBlock(CRAFT_STATION, Blocks.STONECUTTER);
        network.data().flushPendingUpdates();
        var player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        discardMockPackets(player);
        var terminal = helper.absolutePos(CRAFT_BENCH);
        var stationPos = helper.absolutePos(CRAFT_STATION);
        player.setPos(net.minecraft.world.phys.Vec3.atCenterOf(terminal));
        var menu = new TerminalMenu(3, player.getInventory(), terminal, TerminalLayout.DEFAULT,
                true, false, null, true);
        player.containerMenu = menu;
        var chest = (net.minecraft.world.Container) helper.getLevel().getBlockEntity(helper.absolutePos(CRAFT_CHEST));
        chest.setItem(0, new ItemStack(Items.OAK_LOG));
        reindex(helper, network);
        menu.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.OPEN, stationPos.asLong()));
        var station = menu.inlineStation();
        station.getSlot(0).set(new ItemStack(Items.STONE, 3));
        station.clickMenuButton(player, 0);
        var wanted = new java.util.ArrayList<ItemResource>(java.util.Collections.nCopies(9, ItemResource.EMPTY));
        wanted.set(0, ItemResource.of(Items.DIAMOND));
        menu.handle(new vstorage.network.payload.RecipeTransferPayload(menu.containerId, wanted, false));
        if (menu.inlineStation() != station || station.getSlot(0).getItem().getCount() != 3)
            { helper.fail("failed recipe switch displaced workstation inputs"); return; }
        wanted.set(0, ItemResource.of(Items.OAK_LOG));
        menu.handle(new vstorage.network.payload.RecipeTransferPayload(menu.containerId, wanted, false));
        if (menu.inlineStation() != null || chest.countItem(Items.STONE) != 3
                || player.getInventory().countItem(Items.STONE) != 0
                || chest.countItem(Items.STONE_SLAB) != 0)
            { helper.fail("successful switch did not return only real inputs to network"); return; }
        menu.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.OPEN, stationPos.asLong()));
        menu.inlineStation().getSlot(0).set(new ItemStack(Items.STONE, 2));
        menu.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.CRAFTING, 0));
        if (chest.countItem(Items.STONE) != 5 || player.getInventory().countItem(Items.STONE) != 0)
            { helper.fail("page switch returned manual inputs to inventory before network"); return; }

        var named = new ItemStack(Items.DIAMOND, 5);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("displaced input"));
        for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.STONE, 64));
        chest.setItem(0, named.copyWithCount(62));
        for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        player.getInventory().setItem(9, named.copyWithCount(63));
        reindex(helper, network);
        vstorage.menu.DisplacedInputs.returnStack(player, helper.getLevel(), network.data(), network.id(), named.copy());
        int dropped = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(terminal).inflate(4)).stream()
                .filter(entity -> ItemStack.isSameItemSameComponents(entity.getItem(), named))
                .mapToInt(entity -> entity.getItem().getCount()).sum();
        if (chest.getItem(0).getCount() != 64 || player.getInventory().getItem(9).getCount() != 64 || dropped != 2)
            { helper.fail("partial network/inventory refusal lost or duplicated component-bearing inputs"); return; }
        vstorage.menu.DisplacedInputs.returnStack(player, helper.getLevel(), network.data(), network.id(), named.copyWithCount(1));
        player.setGameMode(GameType.CREATIVE);
        vstorage.menu.DisplacedInputs.returnStack(player, helper.getLevel(), network.data(), network.id(), named.copyWithCount(1));
        dropped = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(terminal).inflate(4)).stream()
                .filter(entity -> ItemStack.isSameItemSameComponents(entity.getItem(), named))
                .mapToInt(entity -> entity.getItem().getCount()).sum();
        if (dropped != 4)
            { helper.fail("full network/inventory refusal lost inputs in Survival or Creative"); return; }
        helper.succeed();
    }

    /** Four-output recipes exposed the old per-recipe rather than per-output stack limit. */
    private static void craftingShiftAmounts(GameTestHelper helper) {
        Network network = buildNetwork(helper, CRAFT_CHEST);
        BlockPos terminalAt = new BlockPos(1, 1, 2);
        helper.setBlock(terminalAt, VSBlocks.CRAFTING_TERMINAL.get());
        network.data().flushPendingUpdates();
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        discardMockPackets(player);
        BlockPos absolute = helper.absolutePos(terminalAt);
        player.setPos(absolute.getX() + 0.5, absolute.getY() + 1, absolute.getZ() + 0.5);
        TerminalMenu menu = new TerminalMenu(2, player.getInventory(), absolute,
                TerminalLayout.DEFAULT, true, false, null, true);
        player.containerMenu = menu;
        menu.slots.stream().filter(slot -> menu.isCraftInputSlot(slot.index)).findFirst().orElseThrow()
                .set(new ItemStack(Items.OAK_LOG, 32));
        menu.broadcastChanges();
        var output = menu.slots.stream().filter(net.minecraft.world.inventory.ResultSlot.class::isInstance)
                .findFirst().orElseThrow();
        menu.clicked(output.index, 0, ContainerInput.QUICK_MOVE, player);
        if (player.getInventory().countItem(Items.OAK_PLANKS) != 64)
            { helper.fail("single shift-click must craft one output stack"); return; }
        menu.handle(new TerminalActionPayload(menu.containerId, TerminalActionPayload.Action.CRAFT_MAX,
                ItemResource.EMPTY, 0, false));
        if (player.getInventory().countItem(Items.OAK_PLANKS) != 128)
            { helper.fail("shift-double-click must craft remaining materials"); return; }
        helper.succeed();
    }

    /** Closing a client-side mirror must never give its displayed crafting inputs to the local inventory. */
    private static void craftingCloseIsServerOwned(GameTestHelper helper) {
        Network network = buildNetwork(helper, CRAFT_CHEST);
        BlockPos terminalAt = new BlockPos(1, 1, 2);
        helper.setBlock(terminalAt, VSBlocks.CRAFTING_TERMINAL.get());
        network.data().flushPendingUpdates();
        BlockPos absolute = helper.absolutePos(terminalAt);
        var mirror = helper.makeMockPlayer(GameType.SURVIVAL);
        TerminalMenu client = new TerminalMenu(1, mirror.getInventory(), absolute,
                TerminalLayout.DEFAULT, true, true, null, true);
        var inputs = client.slots.stream().filter(slot -> client.isCraftInputSlot(slot.index)).toList();
        inputs.getFirst().set(new ItemStack(Items.DIAMOND, 3));
        client.removed(mirror);
        if (mirror.getInventory().countItem(Items.DIAMOND) != 0
                || countIn(helper, CRAFT_CHEST, Items.DIAMOND) != 0) {
            helper.fail("closing a non-server menu moved its displayed inputs into inventory or network");
            return;
        }

        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        discardMockPackets(player);
        TerminalMenu first = new TerminalMenu(2, player.getInventory(), absolute,
                TerminalLayout.DEFAULT, true, false, null, true);
        first.slots.stream().filter(slot -> first.isCraftInputSlot(slot.index)).findFirst().orElseThrow()
                .set(new ItemStack(Items.DIAMOND, 3));
        first.removed(player);
        TerminalMenu reopened = new TerminalMenu(3, player.getInventory(), absolute,
                TerminalLayout.DEFAULT, true, false, null, true);
        ItemStack saved = reopened.slots.stream().filter(slot -> reopened.isCraftInputSlot(slot.index))
                .findFirst().orElseThrow().getItem();
        if (!saved.is(Items.DIAMOND) || saved.getCount() != 3 || player.getInventory().countItem(Items.DIAMOND) != 0) {
            helper.fail("server close did not preserve exactly the block's three crafting inputs");
            return;
        }
        reopened.removed(player);
        helper.succeed();
    }

    /** Recipe switches reuse the old inputs, clear unrelated cells, and never spend an incomplete set. */
    private static void craftingTransferReplacesGrid(GameTestHelper helper) {
        Network network = buildNetwork(helper, CRAFT_CHEST);
        BlockPos terminalAt = new BlockPos(1, 1, 2);
        helper.setBlock(terminalAt, VSBlocks.CRAFTING_TERMINAL.get());
        network.data().flushPendingUpdates();
        reindex(helper, network);
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        discardMockPackets(player);
        BlockPos absolute = helper.absolutePos(terminalAt);
        player.setPos(absolute.getX() + 0.5, absolute.getY() + 1, absolute.getZ() + 0.5);
        TerminalMenu menu = new TerminalMenu(2, player.getInventory(), absolute,
                TerminalLayout.DEFAULT, true, false, null, true);
        var grid = menu.slots.stream().filter(slot -> menu.isCraftInputSlot(slot.index)).toList();
        grid.get(8).set(new ItemStack(Items.OAK_PLANKS, 4));
        grid.get(7).set(new ItemStack(Items.DIRT, 2));
        player.getInventory().setItem(9, new ItemStack(Items.OAK_PLANKS, 2));
        var wanted = new java.util.ArrayList<ItemResource>(java.util.Collections.nCopies(9, ItemResource.EMPTY));
        wanted.set(0, ItemResource.of(Items.OAK_PLANKS));
        wanted.set(3, ItemResource.of(Items.OAK_PLANKS));
        menu.handle(new vstorage.network.payload.RecipeTransferPayload(menu.containerId, wanted, false));
        for (int index = 0; index < 9; index++) {
            ItemStack stack = grid.get(index).getItem();
            boolean expected = index == 0 || index == 3;
            if (expected ? !stack.is(Items.OAK_PLANKS) || stack.getCount() != 1 : !stack.isEmpty()) {
                helper.fail("recipe transfer did not replace the old grid at input " + index + ": " + stack);
                return;
            }
        }
        if (countIn(helper, CRAFT_CHEST, Items.OAK_PLANKS) != 2
                || countIn(helper, CRAFT_CHEST, Items.DIRT) != 2
                || player.getInventory().getItem(9).getCount() != 2) {
            helper.fail("old inputs were not reused first and their leftovers returned to the network");
            return;
        }
        wanted.set(3, ItemResource.of(Items.DIAMOND));
        menu.handle(new vstorage.network.payload.RecipeTransferPayload(menu.containerId, wanted, false));
        if (grid.get(0).getItem().getCount() != 1 || !grid.get(3).getItem().is(Items.OAK_PLANKS)
                || countIn(helper, CRAFT_CHEST, Items.OAK_PLANKS) != 2
                || player.getInventory().getItem(9).getCount() != 2) {
            helper.fail("an incomplete replacement changed the old grid or spent source items");
            return;
        }
        wanted.set(3, ItemResource.of(Items.OAK_PLANKS));
        menu.handle(new vstorage.network.payload.RecipeTransferPayload(menu.containerId, wanted, true));
        if (grid.get(0).getItem().getCount() != 3 || grid.get(3).getItem().getCount() != 3
                || countIn(helper, CRAFT_CHEST, Items.OAK_PLANKS) != 0
                || !player.getInventory().getItem(9).isEmpty()) {
            helper.fail("max transfer did not conserve and place all three complete sets");
            return;
        }
        fill(helper, CRAFT_CHEST, Items.OAK_PLANKS, 4);
        reindex(helper, network);
        menu.broadcastChanges();
        int output = grid.getLast().index + 1;
        menu.clicked(output, 0, ContainerInput.PICKUP, player);
        if (!menu.getCarried().is(Items.STICK) || menu.getCarried().getCount() != 4
                || grid.get(0).getItem().getCount() != 3 || grid.get(3).getItem().getCount() != 3
                || countIn(helper, CRAFT_CHEST, Items.OAK_PLANKS) != 2) {
            helper.fail("taking the result did not consume and refill both real ingredients exactly once");
            return;
        }
        helper.succeed();
    }

    /** These tests exercise menu transactions; the mock has no client to receive their normal slot packets. */
    private static void discardMockPackets(ServerPlayer player) {
        player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(player.level().getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {}
        };
    }

    /** A recipe-viewer selection previews and crafts a missing output without a physical crafting grid. */
    private static void autocraftWithoutGridItems(GameTestHelper helper) {
        WirelessSession session = openWireless(helper, CRAFT_CHEST);
        if (session == null) return;
        ServerLevel level = helper.getLevel();
        NetworkGraphData data = NetworkGraphData.get(level);
        helper.setBlock(CRAFT_BENCH, VSBlocks.ARTISAN_BENCH.get());
        var bench = (vstorage.block.entity.ArtisanBenchBlockEntity)
                level.getBlockEntity(helper.absolutePos(CRAFT_BENCH));
        bench.upgradeSlots().setItem(vstorage.crafting.CraftingUpgrade.SUB_RECIPE.ordinal(),
                new ItemStack(VSItems.upgrade(vstorage.crafting.CraftingUpgrade.SUB_RECIPE).get()));
        fill(helper, CRAFT_CHEST, Items.OAK_LOG, 2);
        data.flushPendingUpdates();
        long link = helper.absolutePos(new BlockPos(3, 1, 1)).asLong();
        data.index().refresh(level, link, data.clusters().membersOf(link));

        var answers = new vstorage.network.payload.CraftPlanPayload[1];
        ServerPlayer player = session.player();
        player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(level.getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {
                if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof vstorage.network.payload.CraftPlanPayload plan) {
                    answers[0] = plan;
                }
            }
        };
        TerminalMenu menu = session.menu();
        if (menu.hasCraftingGrid()) {
            helper.fail("setup: the recipe-viewer host unexpectedly has a crafting grid");
            return;
        }
        var resource = ItemResource.of(Items.CHEST);
        var recipe = net.minecraft.resources.Identifier.withDefaultNamespace("chest");
        menu.requestCraftPlan(resource, recipe);
        var selection = java.util.Objects.requireNonNull(menu.takeCraftSelection());
        menu.handle(new vstorage.network.payload.CraftQueryPayload(menu.containerId, selection.resource(), 1,
                selection.resource(), selection.recipe(), false));
        var answer = answers[0];
        int network = data.networkAt(helper.absolutePos(CRAFT_BENCH));
        if (answer == null || !answer.isComplete() || answer.rows().isEmpty()
                || !recipe.equals(answer.rows().getFirst().recipe())) {
            helper.fail("the selected chest recipe did not produce a complete preview from logs");
            return;
        }
        if (countIn(helper, CRAFT_CHEST, Items.OAK_LOG) != 2
                || countIn(helper, CRAFT_CHEST, Items.CHEST) != 0 || !data.jobs().jobsOn(data, network).isEmpty()) {
            helper.fail("opening the preview moved ingredients or started a job");
            return;
        }
        menu.handle(new vstorage.network.payload.CraftStartPayload(menu.containerId, resource, 1, false));
        if (data.jobs().jobsOn(data, network).size() != 1) {
            helper.fail("pressing Craft did not queue the selected recipe");
            return;
        }
        long tick = level.getGameTime();
        for (int step = 0; step < 4; step++) data.jobs().tick(level, data, tick + step * 20);
        if (countIn(helper, CRAFT_CHEST, Items.CHEST) != 1 || countIn(helper, CRAFT_CHEST, Items.OAK_LOG) != 0) {
            helper.fail("autocrafting did not produce exactly one chest from two logs");
            return;
        }
        helper.succeed();
    }

    /** The original bug is visible without a job: linked station recipes were never in the planner's index. */
    private static void workstationPlannerGates(GameTestHelper helper) {
        Network setup = buildNetwork(helper, CRAFT_CHEST);
        helper.setBlock(CRAFT_BENCH, VSBlocks.ARTISAN_BENCH.get());
        helper.setBlock(CRAFT_LINK, VSBlocks.TOOL_LINK.get());
        helper.setBlock(CRAFT_STATION, Blocks.STONECUTTER);
        setup.data().flushPendingUpdates();
        var index = vstorage.crafting.VanillaRecipeIndex.of(helper.getLevel());
        int network = setup.data().networkAt(helper.absolutePos(CRAFT_BENCH));
        var enabled = vstorage.crafting.UpgradeSet.NONE.plus(vstorage.crafting.CraftingUpgrade.WORKSTATION, 1);
        var stonecut = helper.getLevel().recipeAccess().getRecipes().stream()
                .filter(holder -> holder.value().getType() == net.minecraft.world.item.crafting.RecipeType.STONECUTTING)
                .filter(holder -> holder.id().identifier().getPath().equals("stone_slab_from_stone_stonecutting"))
                .findFirst().orElseThrow();
        int option = index.optionIdOf(stonecut.id().identifier());
        int output = vstorage.crafting.VanillaRecipeIndex.keyOf(Items.STONE_SLAB);
        if (option < 0 || index.onNetwork(helper.getLevel(), setup.data(), network, enabled).optionsFor(output)
                .stream().noneMatch(recipe -> recipe.optionId() == option)) {
            helper.fail("a loaded linked stonecutter with Workstation Upgrade offered no stonecutting path");
            return;
        }
        if (index.optionsFor(output).stream().anyMatch(recipe -> recipe.optionId() == option)
                || index.onNetwork(helper.getLevel(), setup.data(), network, vstorage.crafting.UpgradeSet.NONE)
                        .optionsFor(output).stream().anyMatch(recipe -> recipe.optionId() == option)) {
            helper.fail("stonecutting leaked into salvage or an unupgraded planner");
            return;
        }
        boolean allowed = vstorage.config.VSConfig.SERVER.allowWorkstationSteps.get();
        try {
            vstorage.config.VSConfig.SERVER.allowWorkstationSteps.set(false);
            if (index.onNetwork(helper.getLevel(), setup.data(), network, enabled).optionsFor(output).stream()
                    .anyMatch(recipe -> recipe.optionId() == option)) {
                helper.fail("allowWorkstationSteps=false did not close the planner gate");
                return;
            }
        } finally {
            vstorage.config.VSConfig.SERVER.allowWorkstationSteps.set(allowed);
        }
        // A real station alone does not count; sever its Tool Link while leaving the stonecutter standing.
        helper.setBlock(CRAFT_LINK, Blocks.AIR);
        setup.data().flushPendingUpdates();
        network = setup.data().networkAt(helper.absolutePos(CRAFT_BENCH));
        if (index.onNetwork(helper.getLevel(), setup.data(), network, enabled).optionsFor(output).stream()
                .anyMatch(recipe -> recipe.optionId() == option)) {
            helper.fail("an unlinked stonecutter still offered a recipe path");
            return;
        }
        helper.succeed();
    }

    /** Recipe inputs and output counts are exercised through actual storage routing, not mocked arithmetic. */
    private static void workstationInstantSteps(GameTestHelper helper) {
        Network setup = craftingNetwork(helper, Blocks.STONECUTTER);
        fill(helper, CRAFT_CHEST, Items.STONE, 1);
        reindex(helper, setup);
        var job = planJob(helper, setup, Items.STONE_SLAB, 2, "stone_slab_from_stone_stonecutting");
        var bench = (vstorage.block.entity.ArtisanBenchBlockEntity)
                helper.getLevel().getBlockEntity(helper.absolutePos(CRAFT_BENCH));
        ItemStack upgrade = bench.upgradeSlots().removeItem(
                vstorage.crafting.CraftingUpgrade.WORKSTATION.ordinal(), 1);
        long tick = helper.getLevel().getGameTime();
        setup.data().jobs().tick(helper.getLevel(), setup.data(), tick);
        if (countIn(helper, CRAFT_CHEST, Items.STONE) != 1 || job.remaining() != 1) {
            helper.fail("removing Workstation Upgrade after queuing still consumed an ingredient");
            return;
        }
        bench.upgradeSlots().setItem(vstorage.crafting.CraftingUpgrade.WORKSTATION.ordinal(), upgrade);
        setup.data().jobs().tick(helper.getLevel(), setup.data(), tick + 20);
        if (job.remaining() != 0 || countIn(helper, CRAFT_CHEST, Items.STONE) != 0
                || countIn(helper, CRAFT_CHEST, Items.STONE_SLAB) != 2) {
            helper.fail("one stone did not become exactly two slabs through the linked stonecutter");
            return;
        }
        helper.setBlock(CRAFT_STATION, Blocks.SMITHING_TABLE);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity)
                helper.getLevel().getBlockEntity(helper.absolutePos(CRAFT_CHEST));
        chest.setItem(1, new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
        chest.setItem(2, new ItemStack(Items.DIAMOND_PICKAXE));
        chest.setItem(3, new ItemStack(Items.NETHERITE_INGOT));
        reindex(helper, setup);
        job = planJob(helper, setup, Items.NETHERITE_PICKAXE, 1, "netherite_pickaxe_smithing");
        setup.data().jobs().tick(helper.getLevel(), setup.data(), helper.getLevel().getGameTime());
        if (job.remaining() != 0 || countIn(helper, CRAFT_CHEST, Items.NETHERITE_PICKAXE) != 1
                || countIn(helper, CRAFT_CHEST, Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE) != 0
                || countIn(helper, CRAFT_CHEST, Items.DIAMOND_PICKAXE) != 0
                || countIn(helper, CRAFT_CHEST, Items.NETHERITE_INGOT) != 0) {
            helper.fail("smithing did not consume template, base and addition for exactly one result");
            return;
        }
        helper.succeed();
    }

    /** Cooking must use actual fuel/time and finish before its dependent crafting-table step. */
    private static void workstationCookingChain(GameTestHelper helper) {
        Network setup = craftingNetwork(helper, Blocks.FURNACE);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity)
                helper.getLevel().getBlockEntity(helper.absolutePos(CRAFT_CHEST));
        chest.setItem(0, new ItemStack(Items.RAW_IRON));
        chest.setItem(1, new ItemStack(Items.COAL));
        reindex(helper, setup);
        var filter = vstorage.settings.ItemFilter.NONE.withItems(java.util.List.of(ItemResource.of(Items.COAL)));
        setup.data().setFeedFilter(helper.absolutePos(CRAFT_LINK).asLong(), filter);
        var job = planJob(helper, setup, Items.IRON_NUGGET, 9, "iron_nugget");
        setup.data().jobs().tick(helper.getLevel(), setup.data(), helper.getLevel().getGameTime());
        var furnace = (net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity)
                helper.getLevel().getBlockEntity(helper.absolutePos(CRAFT_STATION));
        if (!furnace.getItem(0).is(Items.RAW_IRON) || !furnace.getItem(1).is(Items.COAL)
                || countIn(helper, CRAFT_CHEST, Items.IRON_NUGGET) != 0 || job.remaining() != 2) {
            helper.fail("smelting bypassed real furnace input/fuel or completed without cooking time");
            return;
        }
        helper.runAtTickTime(300, () -> {
            if (job.remaining() != 0 || countIn(helper, CRAFT_CHEST, Items.IRON_NUGGET) != 9
                    || countIn(helper, CRAFT_CHEST, Items.RAW_IRON) != 0
                    || countIn(helper, CRAFT_CHEST, Items.COAL) != 0 || !furnace.getItem(1).isEmpty()) {
                helper.fail("smelting did not finish into the dependent recipe with real fuel consumption");
                return;
            }
            helper.succeed();
        });
    }

    /** Unlinking during a cook must leave the input/result in its real block, never mint another result. */
    private static void workstationInterruptedCooking(GameTestHelper helper) {
        Network setup = craftingNetwork(helper, Blocks.FURNACE);
        fill(helper, CRAFT_CHEST, Items.RAW_IRON, 1);
        reindex(helper, setup);
        var furnace = (net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity)
                helper.getLevel().getBlockEntity(helper.absolutePos(CRAFT_STATION));
        furnace.setItem(1, new ItemStack(Items.COAL));
        var job = planJob(helper, setup, Items.IRON_INGOT, 1, "iron_ingot_from_smelting_raw_iron");
        setup.data().jobs().tick(helper.getLevel(), setup.data(), helper.getLevel().getGameTime());
        helper.setBlock(CRAFT_LINK, Blocks.AIR);
        setup.data().flushPendingUpdates();
        helper.runAtTickTime(240, () -> {
            if (job.remaining() != 1 || !furnace.getItem(2).is(Items.IRON_INGOT)
                    || furnace.getItem(2).getCount() != 1 || countIn(helper, CRAFT_CHEST, Items.IRON_INGOT) != 0) {
                helper.fail("unlinking a running furnace lost or duplicated its input/result");
                return;
            }
            setup.data().jobs().cancelAt(helper.absolutePos(CRAFT_BENCH).asLong());
            helper.succeed();
        });
    }

    /** Blast furnace and smoker types must match; feeder must keep supplying short-lived fuel mid-job. */
    private static void workstationShortFuel(GameTestHelper helper, net.minecraft.world.level.block.Block block,
            net.minecraft.world.item.Item input, net.minecraft.world.item.Item output, String recipeId) {
        Network setup = craftingNetwork(helper, block);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity)
                helper.getLevel().getBlockEntity(helper.absolutePos(CRAFT_CHEST));
        chest.setItem(0, new ItemStack(input));
        chest.setItem(1, new ItemStack(Items.STICK, 4));
        reindex(helper, setup);
        setup.data().setFeedFilter(helper.absolutePos(CRAFT_LINK).asLong(),
                vstorage.settings.ItemFilter.NONE.withItems(java.util.List.of(ItemResource.of(Items.STICK))));
        var job = planJob(helper, setup, output, 1, recipeId);
        setup.data().jobs().tick(helper.getLevel(), setup.data(), helper.getLevel().getGameTime());
        helper.runAtTickTime(240, () -> {
            if (job.remaining() != 0 || countIn(helper, CRAFT_CHEST, output) != 1
                    || countIn(helper, CRAFT_CHEST, input) != 0) {
                helper.fail("linked " + block + " did not cook with its own recipe type and short-lived fuel");
                return;
            }
            helper.succeed();
        });
    }

    private static Network craftingNetwork(GameTestHelper helper, net.minecraft.world.level.block.Block station) {
        Network setup = buildNetwork(helper, CRAFT_CHEST);
        helper.setBlock(CRAFT_BENCH, VSBlocks.ARTISAN_BENCH.get());
        helper.setBlock(CRAFT_LINK, VSBlocks.TOOL_LINK.get());
        helper.setBlock(CRAFT_STATION, station);
        var bench = (vstorage.block.entity.ArtisanBenchBlockEntity)
                helper.getLevel().getBlockEntity(helper.absolutePos(CRAFT_BENCH));
        bench.upgradeSlots().setItem(vstorage.crafting.CraftingUpgrade.WORKSTATION.ordinal(),
                new ItemStack(VSItems.upgrade(vstorage.crafting.CraftingUpgrade.WORKSTATION).get()));
        bench.upgradeSlots().setItem(vstorage.crafting.CraftingUpgrade.SUB_RECIPE.ordinal(),
                new ItemStack(VSItems.upgrade(vstorage.crafting.CraftingUpgrade.SUB_RECIPE).get()));
        setup.data().flushPendingUpdates();
        return setup;
    }

    private static vstorage.crafting.CraftingJobs.Job planJob(GameTestHelper helper, Network setup,
            net.minecraft.world.item.Item item, int amount, String recipeId) {
        var index = vstorage.crafting.VanillaRecipeIndex.of(helper.getLevel());
        int network = setup.data().networkAt(helper.absolutePos(CRAFT_BENCH));
        var upgrades = vstorage.block.entity.ArtisanBenchBlockEntity.networkUpgrades(helper.getLevel(), setup.data(), network);
        var stock = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
        for (var entry : setup.data().index().aggregate(setup.data().wiring().linksIn(network)).object2LongEntrySet()) {
            stock.put(vstorage.crafting.VanillaRecipeIndex.keyOf(entry.getKey().getItem()), (int) entry.getLongValue());
        }
        var preferences = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
        preferences.put(vstorage.crafting.VanillaRecipeIndex.keyOf(item),
                index.optionIdOf(net.minecraft.resources.Identifier.withDefaultNamespace(recipeId)));
        var plan = vstorage.crafting.CraftingPlanner.plan(new vstorage.crafting.CraftingPlanner.Request(
                vstorage.crafting.VanillaRecipeIndex.keyOf(item), amount, upgrades.maxDepth(6), true),
                index.onNetwork(helper.getLevel(), setup.data(), network, upgrades), stock, preferences);
        if (!plan.isComplete()) throw new IllegalStateException("linked workstation plan is incomplete: " + recipeId);
        return java.util.Objects.requireNonNull(setup.data().jobs().submit(java.util.UUID.randomUUID(),
                helper.absolutePos(CRAFT_BENCH).asLong(), vstorage.crafting.VanillaRecipeIndex.keyOf(item),
                amount, plan.root(), index, true, helper.getLevel().getGameTime()));
    }

    /** Called from the mod constructor. Costs nothing outside a test run. */
    public static void register(net.neoforged.bus.api.IEventBus modBus) {
        TESTS.register(modBus);
    }

    /** Item display names supply the template arguments used by Sophisticated Storage. */
    private static void hubContainerNames(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, Blocks.BARREL);
        var members = it.unimi.dsi.fastutil.longs.LongSet.of(helper.absolutePos(at).asLong());
        var vanilla = vstorage.menu.HubMenu.dominantContainerName(helper.getLevel(), members);
        if (!vanilla.equals(new ItemStack(Items.BARREL).getHoverName())) {
            helper.fail("vanilla cluster lost its container item display name");
            return;
        }
        if (net.neoforged.fml.ModList.get().isLoaded("sophisticatedstorage")) {
            var barrel = BuiltInRegistries.BLOCK.getValue(
                    Identifier.fromNamespaceAndPath("sophisticatedstorage", "barrel"));
            helper.setBlock(at, barrel);
            var name = vstorage.menu.HubMenu.dominantContainerName(helper.getLevel(), members);
            if (!(name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text)
                    || text.getArgs().length != 2) {
                helper.fail("sophisticated cluster name omitted its two template arguments: " + name);
                return;
            }
        }
        helper.succeed();
    }

    /** Real provider must remain embedded, including Easy Anvils' persistent native inventory and rename rules. */
    private static void inlineAnvil(GameTestHelper helper) {
        var network = buildNetwork(helper, CRAFT_CHEST);
        var level = helper.getLevel();
        helper.setBlock(CRAFT_BENCH, VSBlocks.STORAGE_TERMINAL.get());
        helper.setBlock(CRAFT_LINK, VSBlocks.TOOL_LINK.get());
        boolean easyAnvils = net.neoforged.fml.ModList.get().isLoaded("easyanvils");
        helper.setBlock(CRAFT_STATION, easyAnvils ? BuiltInRegistries.BLOCK.getValue(
                Identifier.fromNamespaceAndPath("easyanvils", "minecraft/anvil")) : Blocks.ANVIL);
        network.data().flushPendingUpdates();
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.CREATIVE);
        discardMockPackets(player);
        var terminal = helper.absolutePos(CRAFT_BENCH);
        var station = helper.absolutePos(CRAFT_STATION);
        player.setPos(net.minecraft.world.phys.Vec3.atCenterOf(terminal));
        var menu = new TerminalMenu(1, player.getInventory(), terminal, TerminalLayout.DEFAULT,
                false, false, null, true);
        player.containerMenu = menu;
        menu.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.OPEN, station.asLong()));
        if (player.containerMenu != menu || !(menu.inlineStation() instanceof net.minecraft.world.inventory.AnvilMenu)) {
            helper.fail("linked anvil replaced terminal instead of opening inline"); return;
        }
        if (easyAnvils
                && !BuiltInRegistries.MENU.getKey(menu.inlineStation().getType()).toString().equals("easyanvils:repair")) {
            helper.fail("Easy Anvils native menu was replaced by vanilla"); return;
        }
        menu.setCarried(new ItemStack(Items.IRON_PICKAXE));
        menu.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, station.asLong(),
                0, 0, ContainerInput.PICKUP));
        menu.handle(new vstorage.network.payload.StationInlineRenamePayload(menu.containerId, station.asLong(), "mine"));
        menu.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, station.asLong(),
                2, 0, ContainerInput.PICKUP));
        if (!menu.getCarried().is(Items.IRON_PICKAXE) || !menu.getCarried().getHoverName().getString().equals("mine")
                || menu.inlineStation().getSlot(0).hasItem()) {
            helper.fail("inline native anvil failed insert, rename or result take"); return;
        }
        menu.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                vstorage.network.payload.StationActionPayload.Action.CRAFTING, 0));
        if (player.containerMenu != menu || menu.inlineStation() != null || !menu.getCarried().is(Items.IRON_PICKAXE)) {
            helper.fail("closing inline anvil lost cursor or terminal"); return;
        }
        anvilDamage(helper, menu, player, station, easyAnvils);
        helper.succeed();
    }

    /** Creative never damages an anvil; force the Survival damage roll while taking a repaired item. */
    static void anvilDamage(GameTestHelper helper, TerminalMenu menu, ServerPlayer player,
            BlockPos station, boolean easyAnvils) {
        player.setGameMode(GameType.SURVIVAL);
        player.giveExperienceLevels(100);
        for (String stage : new String[] {"anvil", "damaged_anvil"}) {
            menu.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                    vstorage.network.payload.StationActionPayload.Action.CRAFTING, 0));
            var block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(easyAnvils
                    ? "easyanvils:minecraft/" + stage : "minecraft:" + stage));
            helper.getLevel().setBlock(station, block.defaultBlockState(), 3);
            menu.handle(new vstorage.network.payload.StationActionPayload(menu.containerId,
                    vstorage.network.payload.StationActionPayload.Action.OPEN, station.asLong()));
            var pickaxe = new ItemStack(Items.IRON_PICKAXE);
            pickaxe.setDamageValue(40);
            menu.setCarried(pickaxe);
            menu.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, station.asLong(),
                    0, 0, ContainerInput.PICKUP));
            menu.setCarried(new ItemStack(Items.IRON_INGOT, 2));
            menu.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, station.asLong(),
                    1, 0, ContainerInput.PICKUP));
            long seed = 0;
            for (; seed < 100000; seed++) {
                player.getRandom().setSeed(seed);
                if (player.getRandom().nextFloat() < 0.001F) break;
            }
            player.getRandom().setSeed(seed);
            menu.handle(new vstorage.network.payload.StationInlineClickPayload(menu.containerId, station.asLong(),
                    2, 0, ContainerInput.PICKUP));
            if (!menu.getCarried().is(Items.IRON_PICKAXE) || menu.getCarried().getDamageValue() != 0)
                { helper.fail("anvil damage lost repaired item for " + stage + ": " + menu.getCarried()); return; }
            boolean broken = stage.equals("damaged_anvil");
            if (broken ? !helper.getLevel().getBlockState(station).isAir()
                    : helper.getLevel().getBlockState(station).getBlock() == block)
                { helper.fail("forced anvil damage roll did not change " + stage); return; }
            for (int tick = 0; tick < 20; tick++) menu.broadcastChanges();
            if (!menu.getCarried().is(Items.IRON_PICKAXE))
                { helper.fail("anvil damage validation lost repaired cursor"); return; }
            if (!broken && menu.inlineStation() == null)
                { helper.fail("chipping prematurely closed still usable anvil"); return; }
            if (broken && menu.inlineStation() != null)
                { helper.fail("broken anvil kept accepting actions"); return; }
            menu.setCarried(ItemStack.EMPTY);
        }
    }

    /** Native grinding preserves preview inputs, pays XP once and still respects manual/automation refusals. */
    private static void salvageLinkedGrindstone(GameTestHelper helper) {
        Network network = buildNetwork(helper, CRAFT_CHEST);
        var level = helper.getLevel();
        var data = network.data();
        helper.setBlock(CRAFT_BENCH, VSBlocks.SALVAGE_BENCH.get());
        helper.setBlock(CRAFT_LINK, VSBlocks.TOOL_LINK.get());
        helper.setBlock(CRAFT_STATION, Blocks.GRINDSTONE);
        data.flushPendingUpdates();
        reindex(helper, network);
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        discardMockPackets(player);
        var enchanted = new ItemStack(Items.IRON_PICKAXE);
        enchanted.setDamageValue(1);
        enchanted.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY), 3);
        player.getInventory().setItem(0, enchanted);
        var resource = ItemResource.of(enchanted);
        var syncs = new java.util.ArrayList<vstorage.network.payload.SalvageSyncPayload>();
        player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(level.getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {
                if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof vstorage.network.payload.SalvageSyncPayload sync) syncs.add(sync);
            }
        };
        var benchPos = helper.absolutePos(CRAFT_BENCH);
        player.setPos(net.minecraft.world.phys.Vec3.atCenterOf(benchPos));
        var menu = new vstorage.menu.SalvageMenu(1, player.getInventory(), benchPos,
                vstorage.settings.SalvageSettings.DEFAULT);
        player.containerMenu = menu;
        menu.handle(new vstorage.network.payload.SalvageActionPayload(menu.containerId,
                vstorage.network.payload.SalvageActionPayload.Action.QUEUE_ADD, resource, 1));
        if (syncs.isEmpty() || syncs.getLast().warnings().stream().noneMatch(warning -> warning.refusal()
                == vstorage.salvage.SalvageRefusal.ENCHANTMENTS_WILL_BE_REMOVED)) {
            helper.fail("queued enchanted item omitted its pre-commit warning"); return;
        }
        var station = vstorage.salvage.SalvageGrindstone.find(level, data, network.id());
        if (station == null) { helper.fail("setup: linked grindstone not adopted"); return; }
        var prepared = vstorage.salvage.SalvageGrindstone.prepare(level, enchanted,
                vstorage.salvage.SalvageResolver.Mode.SALVAGE, player, station);
        if (!prepared.grinds() || !prepared.outcome().allowed() || !resource.matches(enchanted)
                || data.bankedXp(station.link().asLong()) != 0) {
            helper.fail("grindstone preview refused or changed source/XP"); return;
        }
        var absent = vstorage.salvage.SalvageGrindstone.prepare(level, enchanted,
                vstorage.salvage.SalvageResolver.Mode.SALVAGE, player, null);
        if (absent.outcome().refusal() != vstorage.salvage.SalvageRefusal.ENCHANTED
                || vstorage.salvage.SalvageResolver.resolve(level, enchanted,
                        vstorage.salvage.SalvageResolver.Mode.SALVAGE, true).allowed()) {
            helper.fail("missing grindstone or automation bypassed enchantment refusal"); return;
        }
        var named = enchanted.copy();
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                net.minecraft.network.chat.Component.literal("keep my name"));
        if (vstorage.salvage.SalvageGrindstone.prepare(level, named,
                vstorage.salvage.SalvageResolver.Mode.SALVAGE, player, station).outcome().allowed()) {
            helper.fail("linked grindstone allowed a renamed item to be destroyed"); return;
        }
        int originalXp = player.totalExperience;
        var result = vstorage.salvage.SalvageExecutor.run(level, data, network.id(), helper.absolutePos(CRAFT_BENCH),
                resource, 1, vstorage.salvage.SalvageResolver.Mode.SALVAGE, false, player);
        long link = station.link().asLong();
        int banked = data.bankedXp(link);
        int iron = countIn(helper, CRAFT_CHEST, Items.IRON_INGOT);
        if (result.consumed() != 1 || iron < 1 || !player.getInventory().getItem(0).isEmpty()
                || banked <= 0 || player.totalExperience != originalXp
                || vstorage.station.StationSession.of(player) != null) {
            helper.fail("native grind/salvage lost yield, XP or source ownership; bank=" + banked + ", iron=" + iron);
            return;
        }
        var repeated = vstorage.salvage.SalvageExecutor.run(level, data, network.id(), helper.absolutePos(CRAFT_BENCH),
                resource, 1, vstorage.salvage.SalvageResolver.Mode.SALVAGE, false, player);
        if (repeated.consumed() != 0 || data.bankedXp(link) != banked
                || countIn(helper, CRAFT_CHEST, Items.IRON_INGOT) != iron) {
            helper.fail("repeated salvage duplicated XP or materials"); return;
        }
        data.takeBankedXp(link);
        data.bankXp(link, vstorage.config.VSConfig.SERVER.xpBankCap.get());
        player.getInventory().setItem(0, resource.toStack(1));
        var fullBank = vstorage.salvage.SalvageExecutor.run(level, data, network.id(), benchPos,
                resource, 1, vstorage.salvage.SalvageResolver.Mode.SALVAGE, false, player);
        int overflow = level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class,
                new net.minecraft.world.phys.AABB(station.pos()).inflate(2)).stream()
                .mapToInt(net.minecraft.world.entity.ExperienceOrb::getValue).sum();
        if (fullBank.consumed() != 1 || overflow <= 0
                || data.bankedXp(link) != vstorage.config.VSConfig.SERVER.xpBankCap.get()) {
            helper.fail("full grindstone bank lost XP overflow"); return;
        }
        data.takeBankedXp(link);
        level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class,
                new net.minecraft.world.phys.AABB(station.pos()).inflate(2))
                .forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    /** Real barrels filled after indexing reproduce stale/filtered capacity without mocking the router. */
    private static void insertPastRefusingBarrels(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), VSBlocks.NETWORK_HUB.get());
        for (int z = 1; z <= 5; z++) {
            helper.setBlock(new BlockPos(2, 1, z), VSBlocks.STORAGE_TRIM.get());
        }
        BlockPos[] links = {new BlockPos(3, 1, 1), new BlockPos(3, 1, 3), new BlockPos(3, 1, 5),
                new BlockPos(1, 1, 3), new BlockPos(1, 1, 5)};
        BlockPos[] stores = {new BlockPos(4, 1, 1), new BlockPos(4, 1, 3), new BlockPos(4, 1, 5),
                new BlockPos(0, 1, 3), new BlockPos(0, 1, 5)};
        for (int i = 0; i < links.length; i++) {
            helper.setBlock(links[i], VSBlocks.STORAGE_LINK.get());
            helper.setBlock(stores[i], i == 4 ? Blocks.CHEST : Blocks.BARREL);
        }
        var level = helper.getLevel();
        var data = NetworkGraphData.get(level);
        data.flushPendingUpdates();
        int network = data.networkAt(helper.absolutePos(new BlockPos(1, 1, 1)));
        for (int i = 0; i < links.length; i++) {
            long link = helper.absolutePos(links[i]).asLong();
            data.index().refresh(level, link, data.clusters().membersOf(link));
            data.settings().setAuthored(link, vstorage.settings.ClusterSettings.DEFAULT.withInsertPriority(10 - i));
            if (i < 4) {
                var barrel = (net.minecraft.world.Container) level.getBlockEntity(
                        helper.absolutePos(stores[i]));
                for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
                    barrel.setItem(slot, new ItemStack(Items.DIRT, 64));
                }
            }
        }
        var resource = ItemResource.of(Items.COBBLESTONE);
        var simulated = NetworkRouter.insert(level, data, network, resource, 12, true, false);
        if (simulated.moved() != 12 || countIn(helper, stores[4], Items.COBBLESTONE) != 0) {
            helper.fail("simulation failed to reach chest after four refusing barrels, or mutated chest");
            return;
        }
        var inserted = NetworkRouter.insert(level, data, network, resource, 12, false, false);
        if (inserted.moved() != 12 || inserted.voided() != 0
                || countIn(helper, stores[4], Items.COBBLESTONE) != 12) {
            helper.fail("deposit stopped at refusing barrels or failed item conservation");
            return;
        }
        helper.succeed();
    }

    /**
     * §5.6 — a network that cannot hold an item rejects it, and the item still exists.
     *
     * <p>The one promise in the mod that a bug could break silently. {@code InsertPlanner} is unit-tested and
     * cannot answer this: it plans against reported capacities, and the interesting case is a <em>real</em>
     * container refusing what its capacity suggested it would take. So: a hub, a trim, a link and one chest
     * filled to the brim with something else, then an insert of sixty-four cobblestone.
     *
     * <p>What is asserted is the whole of §5.6 for this path — nothing moved, and nothing was voided either.
     * "Moved zero" alone would pass if the router had quietly destroyed the stack, which is precisely the bug
     * worth having a live test for.
     */
    private static void insertRejectsWhenFull(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Network network = buildFullNetwork(helper);

        NetworkRouter.Result result = NetworkRouter.insert(
                level, network.data(), network.id(), ItemResource.of(Items.COBBLESTONE), 64, false);

        if (result.moved() != 0) {
            helper.fail("a full network accepted " + result.moved() + " cobblestone");
        }
        if (result.voided() != 0) {
            // §5.6: the only path that may void is an explicit Void Overflow cluster, and nothing here is one.
            helper.fail("a full network voided " + result.voided() + " cobblestone with no void sink on it");
        }
        network.data().settings().setAuthored(network.linkPos(),
                vstorage.settings.ClusterSettings.DEFAULT.withVoidOverflow(true));
        var rollback = NetworkRouter.insert(level, network.data(), network.id(), ItemResource.of(Items.COBBLESTONE),
                64, false, false);
        if (rollback.moved() != 0 || rollback.voided() != 0)
            helper.fail("an item return/rollback used a configured void sink instead of refusing");
        var deposit = NetworkRouter.insert(level, network.data(), network.id(), ItemResource.of(Items.COBBLESTONE),
                64, false);
        if (deposit.moved() != 0 || deposit.voided() != 64)
            helper.fail("intentional deposit stopped honoring configured void overflow");
        helper.succeed();
    }

    /**
     * §5.3 — automation may not take a network below a reserve, and stops exactly at it.
     *
     * <p>Reserve arithmetic is unit-tested in {@code NetworkSettings}; what is not is that the reserve is read
     * at all on the path a real extract takes, against a real chest's real contents. The chest holds 64 iron,
     * the reserve is 40, and an automation-style extract asking for the lot must come back with 24.
     *
     * <p><b>It commits, and that is the point.</b> This ran with {@code simulate = true} for its whole life,
     * which asserted that the planner returns 24 — a thing {@code ExtractPlanner}'s unit tests already say,
     * without needing a world. What only a world can check is that committing the plan really takes 24 ingots
     * out of a real chest and leaves exactly the reserve behind, so the count in the chest is asserted after
     * the move as well as the number the router reported. Reporting 24 and moving 40 would have passed before.
     */
    private static void extractLeavesReserve(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Network network = buildIronNetwork(helper);

        NetworkRouter.Result result = NetworkRouter.extract(
                level,
                network.data(),
                network.id(),
                ItemResource.of(Items.IRON_INGOT),
                64,
                network.linkPos(),
                true,
                false);

        if (result.moved() != 24) {
            helper.fail("reserve of 40 out of 64 should leave 24 takeable, took " + result.moved());
            return;
        }

        // Read back through the chest's own container rather than through our index, for the same reason
        // `fill` writes through it: an index that agreed with a router that had not moved anything would be
        // two halves of the code under test agreeing with each other.
        int left = countIn(helper, IRON_CHEST, Items.IRON_INGOT);
        if (left != 40) {
            helper.fail("the chest should be left holding the 40-ingot reserve, holds " + left);
            return;
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ setup

    /**
     * §4.16 — cutting a cable's one path really splits the network, and restoring it really joins it back.
     *
     * <p>This is here rather than in JUnit because there is nothing game-free about it. {@code ComponentIndex}
     * is unit-tested and knows how to split a component; what is not tested anywhere else is the whole chain
     * underneath a Tuner click — that the saved cut mask is consulted by the adjacency rule, that both positions
     * get re-seated so the far half stops reporting the near half's network, and that the far half then answers
     * {@link NetworkStatus#INERT} because the hub is on the other side of the cut. Every one of those is a
     * one-line mistake away from a cut that looks severed and is not.
     *
     * <p>It is also the cheapest possible cover for the shape of bug §4.16 is most exposed to: a cut is stored on
     * one side of a join and has to be read from both.
     */
    private static void cuttingACableSplitsTheNetwork(GameTestHelper helper) {
        // Hub, two cables, link, chest. The cut goes between the two cables, so it is the only path.
        helper.setBlock(new BlockPos(1, 1, 1), VSBlocks.NETWORK_HUB.get());
        helper.setBlock(new BlockPos(2, 1, 1), VSBlocks.CABLE.get());
        helper.setBlock(new BlockPos(3, 1, 1), VSBlocks.CABLE.get());
        helper.setBlock(new BlockPos(4, 1, 1), VSBlocks.STORAGE_LINK.get());
        helper.setBlock(new BlockPos(4, 1, 2), Blocks.CHEST);

        ServerLevel level = helper.getLevel();
        NetworkGraphData data = NetworkGraphData.get(level);
        data.flushPendingUpdates();

        BlockPos nearCable = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos hub = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos link = helper.absolutePos(new BlockPos(4, 1, 1));

        if (data.networkAt(hub) != data.networkAt(link)) {
            helper.fail("a run of cables did not join the hub to the link");
            return;
        }
        if (data.statusOf(data.networkAt(link)) != NetworkStatus.ACTIVE) {
            helper.fail("the cable network did not come up active");
            return;
        }

        // The face between the two cables. +X from the near one, which is EAST.
        data.setCut(level, nearCable, net.minecraft.core.Direction.EAST, true);
        data.flushPendingUpdates();

        if (data.networkAt(hub) == data.networkAt(link)) {
            helper.fail("cutting the only path left the hub and the link on one network");
            return;
        }
        if (data.statusOf(data.networkAt(link)) != NetworkStatus.INERT) {
            helper.fail("the half without the hub should be inert, was "
                    + data.statusOf(data.networkAt(link)));
            return;
        }

        data.setCut(level, nearCable, net.minecraft.core.Direction.EAST, false);
        data.flushPendingUpdates();

        if (data.networkAt(hub) != data.networkAt(link)) {
            helper.fail("restoring the cut did not rejoin the two halves");
            return;
        }
        if (data.statusOf(data.networkAt(link)) != NetworkStatus.ACTIVE) {
            helper.fail("the rejoined network is not active again");
            return;
        }
        helper.succeed();
    }

    /** Empty Tool Links must not create side tabs or reserve an empty work area. */
    private static void toolLinkOnlyListsRealStation(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        BlockPos link = new BlockPos(4, 1, 1);
        BlockPos station = new BlockPos(4, 1, 2);
        helper.setBlock(new BlockPos(1, 1, 1), VSBlocks.NETWORK_HUB.get());
        helper.setBlock(new BlockPos(2, 1, 1), VSBlocks.CABLE.get());
        helper.setBlock(terminal, VSBlocks.STORAGE_TERMINAL.get());
        helper.setBlock(link, VSBlocks.TOOL_LINK.get());

        ServerLevel level = helper.getLevel();
        NetworkGraphData data = NetworkGraphData.get(level);
        data.flushPendingUpdates();
        BlockPos absoluteTerminal = helper.absolutePos(terminal);
        int network = data.networkAt(absoluteTerminal);
        if (vstorage.menu.TerminalMenu.stationAreaFor(level, absoluteTerminal)
                || vstorage.station.StationLinks.listOn(level, data, network).stream().anyMatch(row -> row.linked())) {
            helper.fail("an empty Tool Link appeared as a workstation");
            return;
        }

        helper.setBlock(station, Blocks.FURNACE);
        data.flushPendingUpdates();
        if (!vstorage.menu.TerminalMenu.stationAreaFor(level, absoluteTerminal)
                || vstorage.station.StationLinks.listOn(level, data, network).stream()
                        .noneMatch(row -> row.linked() && row.stationPos() == helper.absolutePos(station).asLong())) {
            helper.fail("a linked furnace did not appear as a workstation");
            return;
        }
        helper.succeed();
    }

    /**
     * §4.11 — the Wireless Terminal a screen is open on cannot be moved out of its slot from that screen.
     *
     * <p>Here rather than in JUnit because the lock is nothing but slots: which paths ask {@code mayPickup} and
     * which read the inventory directly is vanilla's code, and only a real menu clicked through vanilla's
     * {@code clicked} shows whether every route is closed. Five gestures a player has — pick it up, shift-click it
     * into the network, throw it, hover something else and press its hotbar number, hover it and press the
     * offhand key — and then Deposit All with every keep toggle off.
     *
     * <p><b>Deposit All is also the control.</b> It has to move the dirt, and that proves two things the
     * refusals alone could not: that the screen's reach check passed (every action is refused on a menu that is
     * not valid, which would make five refusals pass for the wrong reason), and that the lock takes one slot
     * rather than the whole inventory.
     */
    private static void heldWirelessTerminalStaysPut(GameTestHelper helper) {
        BlockPos chest = new BlockPos(3, 1, 2);
        Network network = buildNetwork(helper, chest);
        // A Resonator on the hub, so a player standing there is in reach and the menu is valid.
        helper.setBlock(new BlockPos(1, 2, 1), VSBlocks.RESONATOR.get());
        network.data().flushPendingUpdates();
        reindex(helper, network);

        ServerLevel level = helper.getLevel();
        BlockPos hub = BlockPos.of(network.hubPos());
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(hub.getX() + 0.5, hub.getY() + 1.0, hub.getZ() + 0.5);

        Inventory inventory = player.getInventory();
        ItemStack terminal = new ItemStack(VSItems.WIRELESS_TERMINAL.get());
        terminal.set(VSDataComponents.WIRELESS_LINK.get(), WirelessLink.of(level.dimension(), hub));
        inventory.setSelectedSlot(0);
        inventory.setItem(0, terminal);
        inventory.setItem(9, new ItemStack(Items.DIRT, 16));
        // Every keep toggle off, so Deposit All would take the hotbar — and with it the terminal.
        player.setData(VSAttachments.KEEP_LIST.get(), new KeepList(false, false, false, java.util.Set.of()));

        TerminalMenu menu = new TerminalMenu(
                1, inventory, hub, TerminalLayout.DEFAULT, false, true, level.dimension(), false);
        if (!menu.stillValid(player)) {
            helper.fail("setup: a player on the hub with a Resonator is not in wireless reach");
            return;
        }

        int terminalSlot = menuSlotOf(menu, 0);
        int dirtSlot = menuSlotOf(menu, 9);
        String[] gestures = {"picking it up", "shift-clicking it", "throwing it", "its hotbar key", "the offhand key"};
        Runnable[] attempts = {
            () -> menu.clicked(terminalSlot, 0, ContainerInput.PICKUP, player),
            () -> menu.clicked(terminalSlot, 0, ContainerInput.QUICK_MOVE, player),
            () -> menu.clicked(terminalSlot, 1, ContainerInput.THROW, player),
            // Hovering the dirt and pressing 1 names the terminal as the swap's source, not its target.
            () -> menu.clicked(dirtSlot, 0, ContainerInput.SWAP, player),
            () -> menu.clicked(terminalSlot, Inventory.SLOT_OFFHAND, ContainerInput.SWAP, player),
        };
        for (int i = 0; i < attempts.length; i++) {
            attempts[i].run();
            if (!inventory.getItem(0).is(VSItems.WIRELESS_TERMINAL.get()) || !menu.getCarried().isEmpty()) {
                helper.fail("the held wireless terminal moved by " + gestures[i]);
                return;
            }
        }
        if (!inventory.getItem(9).is(Items.DIRT)) {
            helper.fail("the hotbar-key swap moved the dirt it was pressed over");
            return;
        }

        menu.handle(new TerminalActionPayload(
                menu.containerId, TerminalActionPayload.Action.DEPOSIT_ALL, ItemResource.EMPTY, 0, false));
        if (!inventory.getItem(0).is(VSItems.WIRELESS_TERMINAL.get())) {
            helper.fail("Deposit All took the held wireless terminal");
            return;
        }
        if (!inventory.getItem(9).isEmpty() || countIn(helper, chest, Items.DIRT) != 16) {
            helper.fail("Deposit All did not deposit the dirt, so the refusals above prove nothing: "
                    + inventory.getItem(9).getCount() + " left in the pack, "
                    + countIn(helper, chest, Items.DIRT) + " in the chest");
            return;
        }
        helper.succeed();
    }

    /**
     * Slot locks keep one position without changing resources: identical twins still dump, while refill
     * rockets merge into the protected slot. Covers old type pins, empty reservations, persistence and sync.
     * The historical test ID remains registered so existing targeted test commands continue to work.
     */
    private static void keptMarkKeepsOneStack(GameTestHelper helper) {
        BlockPos chest = new BlockPos(3, 1, 2);
        WirelessSession session = openWireless(helper, chest);
        if (session == null) {
            return;
        }
        ServerPlayer player = session.player();
        Inventory inventory = player.getInventory();
        TerminalMenu menu = session.menu();
        inventory.setItem(9, new ItemStack(Items.DIAMOND_SWORD));
        inventory.setItem(10, new ItemStack(Items.DIAMOND_SWORD));
        inventory.setItem(11, new ItemStack(Items.TORCH, 16));
        inventory.setItem(12, new ItemStack(Items.TORCH, 16));
        // Toggles on, so only the main inventory is in play; torches pinned the old way, by type.
        player.setData(VSAttachments.KEEP_LIST.get(),
                new KeepList(true, true, true, java.util.Set.of(Items.TORCH)));

        menu.handle(new vstorage.network.payload.KeepMarkPayload(menu.containerId, menuSlotOf(menu, 9)));
        menu.handle(new vstorage.network.payload.KeepMarkPayload(menu.containerId, menuSlotOf(menu, 11)));
        if (player.getData(VSAttachments.KEEP_LIST.get()).pins().contains(Items.TORCH)) {
            helper.fail("marking a stack of a type-pinned item left the type pin in place");
            return;
        }
        menu.handle(new TerminalActionPayload(
                menu.containerId, TerminalActionPayload.Action.DEPOSIT_ALL, ItemResource.EMPTY, 0, false));

        if (!player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(9)
                || KeepList.marked(inventory.getItem(9))) {
            helper.fail("the marked sword was deposited, or lost its mark");
            return;
        }
        if (!inventory.getItem(10).isEmpty() || countIn(helper, chest, Items.DIAMOND_SWORD) != 1) {
            helper.fail("the unmarked twin of a kept sword was not deposited — the lock is still by type");
            return;
        }
        if (!player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(11)
                || KeepList.marked(inventory.getItem(11)) || inventory.getItem(11).getCount() != 16) {
            helper.fail("the torch stack converted from a type pin was not kept");
            return;
        }
        if (!inventory.getItem(12).isEmpty() || countIn(helper, chest, Items.TORCH) != 16) {
            helper.fail("the other torch stack stayed: the old type pin is still keeping it");
            return;
        }

        menu.handle(new vstorage.network.payload.KeepMarkPayload(menu.containerId, menuSlotOf(menu, 9)));
        if (player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(9)) {
            helper.fail("the gesture did not take the mark back off");
            return;
        }
        menu.handle(new TerminalActionPayload(
                menu.containerId, TerminalActionPayload.Action.DEPOSIT_ALL, ItemResource.EMPTY, 0, false));
        if (!inventory.getItem(9).isEmpty() || countIn(helper, chest, Items.DIAMOND_SWORD) != 2) {
            helper.fail("an unmarked sword was still kept after the mark came off");
            return;
        }
        ItemStack rockets = new ItemStack(Items.FIREWORK_ROCKET, 16);
        ItemResource original = ItemResource.of(rockets);
        inventory.setItem(17, rockets);
        menu.handle(new vstorage.network.payload.KeepMarkPayload(menu.containerId, menuSlotOf(menu, 17)));
        if (!original.equals(ItemResource.of(inventory.getItem(17))))
            { helper.fail("locking fireworks changed components"); return; }
        try (var transaction = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
            int filled = net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper.of(player).insert(original, 48, transaction);
            if (filled != 48) { helper.fail("matching rocket refill could not insert"); return; }
            transaction.commit();
        }
        if (inventory.getItem(17).getCount() != 64 || inventory.countItem(Items.FIREWORK_ROCKET) != 64)
            { helper.fail("rocket refill split protected stack"); return; }
        var keep = player.getData(VSAttachments.KEEP_LIST.get());
        menu.handle(new vstorage.network.payload.KeepListPayload(menu.containerId, KeepList.DEFAULT.withHotbar(false)));
        if (!player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(17))
            { helper.fail("stale toggle snapshot erased slot lock"); return; }
        menu.handle(new vstorage.network.payload.KeepListPayload(menu.containerId, KeepList.DEFAULT));
        var saved = KeepList.CODEC.codec().encodeStart(com.mojang.serialization.JsonOps.INSTANCE, keep).getOrThrow();
        if (!KeepList.CODEC.codec().parse(com.mojang.serialization.JsonOps.INSTANCE, saved).getOrThrow().equals(keep)
                || !keep.withHotbar(false).withOffhand(false).withArmour(false).lockedSlots().contains(17)
                || !KeepList.CODEC.codec().parse(com.mojang.serialization.JsonOps.INSTANCE,
                        new com.google.gson.JsonObject()).getOrThrow().lockedSlots().isEmpty())
            { helper.fail("slot lock persistence or legacy defaults changed"); return; }
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
        KeepList.STREAM_CODEC.encode(buffer, keep);
        var decoded = KeepList.STREAM_CODEC.decode(buffer);
        buffer.release();
        if (!decoded.equals(keep)) { helper.fail("slot locks did not survive wire sync"); return; }
        menu.handle(new TerminalActionPayload(menu.containerId, TerminalActionPayload.Action.DEPOSIT_ALL, ItemResource.EMPTY, 0, false));
        if (inventory.getItem(17).getCount() != 64) { helper.fail("refilled locked rockets were dumped"); return; }
        inventory.setItem(17, ItemStack.EMPTY);
        inventory.setItem(18, rockets.copyWithCount(3));
        menu.handle(new TerminalActionPayload(menu.containerId, TerminalActionPayload.Action.DEPOSIT_ALL, ItemResource.EMPTY, 0, false));
        if (!inventory.getItem(18).isEmpty() || !keep.lockedSlots().contains(17))
            { helper.fail("slot lock followed item to another position"); return; }
        inventory.setItem(17, rockets.copyWithCount(2));
        menu.handle(new TerminalActionPayload(menu.containerId, TerminalActionPayload.Action.DEPOSIT_ALL, ItemResource.EMPTY, 0, false));
        if (inventory.getItem(17).getCount() != 2) { helper.fail("empty/refilled slot lost protection"); return; }
        inventory.setItem(17, ItemStack.EMPTY);
        menu.handle(new vstorage.network.payload.KeepMarkPayload(menu.containerId, menuSlotOf(menu, 17)));
        if (player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(17))
            { helper.fail("empty reserved slot could not be unlocked"); return; }
        helper.succeed();
    }

    /** Old item marks migrate to player slots and are stripped from the items before further use. */
    private static void movingAKeptStackClearsIt(GameTestHelper helper) {
        BlockPos chest = new BlockPos(3, 1, 2);
        WirelessSession session = openWireless(helper, chest);
        if (session == null) return;
        ServerPlayer player = session.player();
        Inventory inventory = player.getInventory();
        ItemStack rockets = new ItemStack(Items.FIREWORK_ROCKET, 16);
        ItemResource original = ItemResource.of(rockets);
        KeepMarks.mark(rockets, 17);
        inventory.setItem(17, rockets);
        var stray = new ItemStack(Items.TORCH);
        KeepMarks.mark(stray, 9);
        inventory.setItem(12, stray);
        KeepMarks.watch(player.inventoryMenu);
        if (!player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(17)
                || player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(12)
                || !original.equals(ItemResource.of(inventory.getItem(17))) || KeepList.marked(inventory.getItem(12))) {
            helper.fail("legacy keep marks did not migrate only their original slot and restore item identity"); return;
        }
        player.inventoryMenu.clicked(menuSlotOf(player.inventoryMenu, 17), 0, ContainerInput.PICKUP, player);
        player.inventoryMenu.clicked(menuSlotOf(player.inventoryMenu, 18), 0, ContainerInput.PICKUP, player);
        player.inventoryMenu.broadcastChanges();
        if (!player.getData(VSAttachments.KEEP_LIST.get()).lockedSlots().contains(17)
                || !original.equals(ItemResource.of(inventory.getItem(18)))) {
            helper.fail("migrated lock followed item instead of retaining refill slot"); return;
        }
        ItemStack thrown = new ItemStack(Items.FIREWORK_ROCKET);
        KeepMarks.mark(thrown, 17);
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        var entity = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), at.getX(), at.getY(), at.getZ(), thrown);
        helper.getLevel().addFreshEntity(entity);
        boolean marked = KeepList.marked(entity.getItem());
        entity.discard();
        if (marked) { helper.fail("legacy mark survived on ground item"); return; }
        helper.succeed();
    }
    /** A wireless terminal menu, valid, for a mock player standing on the hub. */
    private record WirelessSession(ServerPlayer player, TerminalMenu menu) {}

    /**
     * The set-up both keep-mark tests share: a network with its chest at {@code chest}, a Resonator on the hub so
     * a player standing there is in wireless reach, and a linked Wireless Terminal held in hotbar slot 0.
     *
     * <p>{@code null}, with the test already failed, if the menu is not valid — every action is refused on an
     * invalid menu, which would make a refusal pass for the wrong reason.
     */
    private static @org.jspecify.annotations.Nullable WirelessSession openWireless(
            GameTestHelper helper, BlockPos chest) {
        Network network = buildNetwork(helper, chest);
        helper.setBlock(new BlockPos(1, 2, 1), VSBlocks.RESONATOR.get());
        network.data().flushPendingUpdates();
        reindex(helper, network);

        ServerLevel level = helper.getLevel();
        BlockPos hub = BlockPos.of(network.hubPos());
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        discardMockPackets(player);
        player.setPos(hub.getX() + 0.5, hub.getY() + 1.0, hub.getZ() + 0.5);

        Inventory inventory = player.getInventory();
        ItemStack terminal = new ItemStack(VSItems.WIRELESS_TERMINAL.get());
        terminal.set(VSDataComponents.WIRELESS_LINK.get(), WirelessLink.of(level.dimension(), hub));
        inventory.setSelectedSlot(0);
        inventory.setItem(0, terminal);

        TerminalMenu menu = new TerminalMenu(
                1, inventory, hub, TerminalLayout.DEFAULT, false, true, level.dimension(), false);
        if (!menu.stillValid(player)) {
            helper.fail("setup: a player on the hub with a Resonator is not in wireless reach");
            return null;
        }
        return new WirelessSession(player, menu);
    }

    /** Whether any stack in the chest still carries a keep mark. */
    private static boolean markedIn(GameTestHelper helper, BlockPos relative) {
        if (!(helper.getLevel().getBlockEntity(helper.absolutePos(relative))
                instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest)) {
            return false;
        }
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            if (KeepList.marked(chest.getItem(slot))) {
                return true;
            }
        }
        return false;
    }

    /** The menu index of the slot showing one player-inventory index. */
    private static int menuSlotOf(net.minecraft.world.inventory.AbstractContainerMenu menu, int inventorySlot) {
        for (net.minecraft.world.inventory.Slot slot : menu.slots) {
            if (slot.container instanceof Inventory && slot.getContainerSlot() == inventorySlot) {
                return slot.index;
            }
        }
        throw new IllegalStateException("no slot for inventory index " + inventorySlot);
    }

    /**
     * Where {@link #buildIronNetwork} puts its chest.
     *
     * <p>A constant because the test now reads the chest back after the move, and a position written out at
     * both ends is a position that can be written out differently at one of them.
     */
    private static final BlockPos IRON_CHEST = new BlockPos(3, 1, 2);

    /** A built network: its saved data, its id, and the two positions a test needs to name. */
    private record Network(NetworkGraphData data, int id, long linkPos, long hubPos) {}

    /**
     * Hub, trim, link and one chest, wired and active.
     *
     * <p>Relative positions throughout, because a gametest structure is placed wherever the runner decides and
     * an absolute coordinate would pass in one template and fail in the next. The graph is drained before it is
     * asked anything: mutations queue and are applied once per tick (§10), so a network read in the same tick it
     * was built in does not exist yet — which is the trap this helper exists to keep out of every test.
     */
    private static Network buildNetwork(GameTestHelper helper, BlockPos chestAt) {
        helper.setBlock(new BlockPos(1, 1, 1), VSBlocks.NETWORK_HUB.get());
        helper.setBlock(new BlockPos(2, 1, 1), VSBlocks.STORAGE_TRIM.get());
        helper.setBlock(new BlockPos(3, 1, 1), VSBlocks.STORAGE_LINK.get());
        helper.setBlock(chestAt, Blocks.CHEST);

        ServerLevel level = helper.getLevel();
        NetworkGraphData data = NetworkGraphData.get(level);
        data.flushPendingUpdates();

        BlockPos hub = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos link = helper.absolutePos(new BlockPos(3, 1, 1));
        int network = data.networkAt(link);
        if (data.statusOf(network) != NetworkStatus.ACTIVE) {
            helper.fail("the test network did not come up active; status was " + data.statusOf(network));
        }
        return new Network(data, network, link.asLong(), hub.asLong());
    }

    /** The same network, with its chest filled with something the test will not ask for. */
    private static Network buildFullNetwork(GameTestHelper helper) {
        BlockPos chest = new BlockPos(3, 1, 2);
        Network network = buildNetwork(helper, chest);
        fill(helper, chest, Items.DIRT, Integer.MAX_VALUE);
        reindex(helper, network);
        return network;
    }

    /** The same network, holding exactly 64 iron ingots. */
    private static Network buildIronNetwork(GameTestHelper helper) {
        BlockPos chest = IRON_CHEST;
        Network network = buildNetwork(helper, chest);
        fill(helper, chest, Items.IRON_INGOT, 64);
        reindex(helper, network);
        // Keyed by the hub, which is a network's identity for a reserve (§5.3) — not by the link.
        network.data().settings().setReserve(network.hubPos(), ItemResource.of(Items.IRON_INGOT), 40);
        return network;
    }

    /**
     * Tells the index that a cluster's contents were changed behind its back.
     *
     * <p>Needed because {@link #fill} writes straight into the chest, which is exactly what a player emptying one
     * by hand does — and §10's answer to that is the staggered diff scan, which will not have run in the tick a
     * test builds its world in. The router refreshes the clusters it touches synchronously for the same reason;
     * this is that call, made on the test's behalf.
     *
     * <p>Without it the first version of the reserve test read an empty index and took nothing, which is a
     * genuinely useful failure to have seen: it is the shape of every "the terminal shows the wrong count" bug.
     */
    private static void reindex(GameTestHelper helper, Network network) {
        network.data()
                .index()
                .refresh(
                        helper.getLevel(),
                        network.linkPos(),
                        network.data().clusters().membersOf(network.linkPos()));
    }

    /**
     * Puts items into a chest through its own container interface.
     *
     * <p>Through the block entity rather than through our router, deliberately: a test that filled the chest
     * using the code under test would be asserting that code against itself.
     */
    private static void fill(GameTestHelper helper, BlockPos relative, net.minecraft.world.item.Item item, int amount) {
        BlockPos pos = helper.absolutePos(relative);
        if (!(helper.getLevel().getBlockEntity(pos)
                instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest)) {
            helper.fail("no chest at " + relative);
            return;
        }
        int remaining = amount;
        for (int slot = 0; slot < chest.getContainerSize() && remaining > 0; slot++) {
            int stack = Math.min(remaining, item.getDefaultMaxStackSize());
            chest.setItem(slot, new net.minecraft.world.item.ItemStack(item, stack));
            remaining -= stack;
        }
        chest.setChanged();
    }

    /** How much of one item a chest holds, read the same way {@link #fill} writes it. */
    private static int countIn(
            GameTestHelper helper, BlockPos relative, net.minecraft.world.item.Item item) {
        BlockPos pos = helper.absolutePos(relative);
        if (!(helper.getLevel().getBlockEntity(pos)
                instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest)) {
            helper.fail("no chest at " + relative);
            return -1;
        }
        int total = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            net.minecraft.world.item.ItemStack stack = chest.getItem(slot);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }
}
