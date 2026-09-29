package vstorage.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.registry.VSBlocks;
import vstorage.routing.NetworkRouter;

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
        TESTS.register("insert_rejects_when_full", () -> VSGameTests::insertRejectsWhenFull);
        TESTS.register("extract_leaves_reserve", () -> VSGameTests::extractLeavesReserve);
        TESTS.register("cutting_a_cable_splits_the_network", () -> VSGameTests::cuttingACableSplitsTheNetwork);
        TESTS.register("tool_link_only_lists_real_station", () -> VSGameTests::toolLinkOnlyListsRealStation);
    }

    private VSGameTests() {}

    /** Called from the mod constructor. Costs nothing outside a test run. */
    public static void register(net.neoforged.bus.api.IEventBus modBus) {
        TESTS.register(modBus);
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
