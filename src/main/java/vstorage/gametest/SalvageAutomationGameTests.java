package vstorage.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.block.entity.SalvageBenchBlockEntity;
import vstorage.config.VSConfig;
import vstorage.network.NetworkGraphData;
import vstorage.registry.VSBlocks;
import vstorage.salvage.SalvageGrindstone;
import vstorage.salvage.SalvageResolver;
import vstorage.settings.ItemFilter;
import vstorage.settings.RedstoneMode;
import vstorage.settings.SalvageAutoState;
import vstorage.settings.SalvageSettings;

/** Real items, recipes, block lifecycle, native grinding and serialized settings, without client assumptions. */
final class SalvageAutomationGameTests {
    private SalvageAutomationGameTests() {}

    private record Fixture(ServerLevel level, NetworkGraphData data, int network, long link,
            Container chest, SalvageBenchBlockEntity bench, BlockPos benchPos) {
        void refresh() { this.data.index().refresh(this.level, this.link, this.data.clusters().membersOf(this.link)); }
        long count(Item item) { return this.data.index().totalOf(this.data.wiring().linksIn(this.network), ItemResource.of(item)); }
        long count(ItemStack stack) { return this.data.index().totalOf(this.data.wiring().linksIn(this.network), ItemResource.of(stack)); }
        long count(ItemResource resource) { return this.data.index().totalOf(this.data.wiring().linksIn(this.network), resource); }
    }

    private static Fixture setup(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), VSBlocks.NETWORK_HUB.get());
        helper.setBlock(new BlockPos(2, 1, 1), VSBlocks.STORAGE_TRIM.get());
        helper.setBlock(new BlockPos(3, 1, 1), VSBlocks.STORAGE_LINK.get());
        helper.setBlock(new BlockPos(3, 1, 2), Blocks.CHEST);
        helper.setBlock(new BlockPos(1, 1, 2), VSBlocks.SALVAGE_BENCH.get());
        helper.setBlock(new BlockPos(2, 1, 2), VSBlocks.TOOL_LINK.get());
        helper.setBlock(new BlockPos(2, 1, 3), Blocks.GRINDSTONE);
        var level = helper.getLevel();
        var data = NetworkGraphData.get(level);
        data.flushPendingUpdates();
        long link = helper.absolutePos(new BlockPos(3, 1, 1)).asLong();
        var benchPos = helper.absolutePos(new BlockPos(1, 1, 2));
        var fixture = new Fixture(level, data, data.networkAt(benchPos), link,
                (Container) level.getBlockEntity(helper.absolutePos(new BlockPos(3, 1, 2))),
                (SalvageBenchBlockEntity) level.getBlockEntity(benchPos), benchPos);
        fixture.refresh();
        return fixture;
    }

    private static ItemStack worn(Item item) {
        var stack = new ItemStack(item);
        stack.setDamageValue(stack.getMaxDamage() / 2);
        return stack;
    }

    private static net.minecraft.nbt.CompoundTag saveBench(GameTestHelper helper, Fixture fixture) {
        var problems = new net.minecraft.util.ProblemReporter.Collector();
        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(problems, fixture.level.registryAccess());
        fixture.bench.saveWithFullMetadata(output);
        if (!problems.isEmpty()) helper.fail("salvage bench persistence reported errors: " + problems.getReport());
        return output.buildResult();
    }

    static void chainmail(GameTestHelper helper) {
        var level = helper.getLevel();
        Item[] pieces = {Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS};
        int[] costs = {45, 72, 63, 36};
        for (int i = 0; i < pieces.length; i++) {
            var stack = new ItemStack(pieces[i]);
            var full = SalvageResolver.resolve(level, stack, SalvageResolver.Mode.UNCRAFT, false);
            int returned = full.everything().stream().mapToInt(yield -> yield.amount()).sum();
            if (!full.allowed() || returned <= 0 || returned >= costs[i]
                    || full.everything().stream().anyMatch(yield -> !yield.resource().is(Items.IRON_NUGGET))) {
                helper.fail("chainmail teardown missing, profitable or not nuggets for " + pieces[i]); return;
            }
            stack.setDamageValue(stack.getMaxDamage() - 1);
            var broken = SalvageResolver.resolve(level, stack, SalvageResolver.Mode.UNCRAFT, false);
            if (!broken.allowed() || broken.everything().stream().mapToInt(yield -> yield.amount()).sum() != 1) {
                helper.fail("nearly broken chainmail must return one nugget"); return;
            }
            var auto = SalvageResolver.resolve(level, stack, SalvageResolver.Mode.SALVAGE, true, 80);
            if (!auto.allowed()) { helper.fail("explicit chainmail cost unavailable to automated salvage"); return; }
            stack.setDamageValue(1);
            if (!SalvageResolver.resolve(level, stack, SalvageResolver.Mode.SALVAGE, true, 100).allowed())
                { helper.fail("100 percent threshold must include any damaged gear, even if display rounds to 100"); return; }
        }
        helper.succeed();
    }

    static void automaticSalvage(GameTestHelper helper) {
        boolean previous = VSConfig.SERVER.salvageAutomation.get();
        VSConfig.SERVER.salvageAutomation.set(true);
        try {
            var f = setup(helper);
            var emptySaved = saveBench(helper, f);
            var emptyLoaded = (SalvageBenchBlockEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(
                    f.benchPos, f.level.getBlockState(f.benchPos), emptySaved, f.level.registryAccess());
            if (emptyLoaded == null || !emptyLoaded.preview(1, f.level, f.data, f.network, null).progress().last().isEmpty()) {
                helper.fail("new salvage bench did not restore empty progress"); return;
            }
            var plain = worn(Items.IRON_PICKAXE);
            var enchanted = plain.copy();
            enchanted.enchant(f.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY), 3);
            var named = plain.copy();
            named.set(DataComponents.CUSTOM_NAME, Component.literal("keep me"));
            var plainResource = ItemResource.of(plain);
            var enchantedResource = ItemResource.of(enchanted);
            f.chest.setItem(0, plain); f.chest.setItem(1, enchanted); f.chest.setItem(2, named);
            f.chest.setItem(3, new ItemStack(Items.IRON_PICKAXE)); f.refresh();
            var filter = ItemFilter.NONE.toggleItem(ItemResource.of(Items.IRON_PICKAXE));
            var settings = new SalvageSettings(filter, RedstoneMode.ALWAYS, true, 40);
            f.bench.setSettings(settings);
            var station = SalvageGrindstone.find(f.level, f.data, f.network);
            if (f.bench.preview(1, f.level, f.data, f.network, station).state() != SalvageAutoState.NO_ELIGIBLE)
                { helper.fail("40 percent threshold did not reject 50 percent gear"); return; }
            f.bench.setSettings(settings.withThreshold(80));
            var preview = f.bench.preview(1, f.level, f.data, f.network, station);
            if (preview.state() != SalvageAutoState.READY || preview.ready() != 1 || f.chest.getItem(0).isEmpty())
                { helper.fail("80 percent preview ignored per-bench threshold or consumed stock"); return; }
            long tick = f.level.getGameTime() + 1000;
            if (!f.bench.run(f.level, f.data, tick) || f.count(plainResource) != 0 || f.count(enchantedResource) != 1)
                { helper.fail("Auto failed plain gear or consumed enchanted gear while Grind was off"); return; }
            f.bench.setSettings(settings.withThreshold(80).withGrind(true));
            int interval = VSConfig.SERVER.nodeInterval.get();
            if (!f.bench.run(f.level, f.data, tick += interval) || f.count(enchantedResource) != 0
                    || f.chest.getItem(2).isEmpty() || f.chest.getItem(3).isEmpty() || f.count(Items.IRON_NUGGET) == 0)
                { helper.fail("Auto native grinding, yield or protected gear failed"); return; }
            int xp = f.data.bankedXp(station.link().asLong());
            if (xp <= 0) { helper.fail("automated native grindstone failed to bank XP"); return; }
            var kept = enchantedResource.toStack(1);
            kept.set(vstorage.registry.VSDataComponents.KEPT.get(), 1);
            var protectedOutcome = SalvageGrindstone.prepare(f.level, kept, SalvageResolver.Mode.SALVAGE,
                    vstorage.salvage.SalvageAutomationActor.of(f.level), station, true, 80);
            if (protectedOutcome.outcome().allowed() || f.data.bankedXp(station.link().asLong()) != xp)
                { helper.fail("auto-grinding bypassed keep protection or awarded preview XP"); return; }
            f.chest.setItem(0, enchantedResource.toStack(1)); f.refresh();
            f.data.settings().setReserve(helper.absolutePos(new BlockPos(1, 1, 1)).asLong(), enchantedResource, 1);
            if (f.bench.run(f.level, f.data, tick += interval) || f.chest.getItem(0).isEmpty()
                    || f.data.bankedXp(station.link().asLong()) != xp)
                { helper.fail("reserved enchanted source was ground or consumed"); return; }
            f.data.settings().setReserve(helper.absolutePos(new BlockPos(1, 1, 1)).asLong(), enchantedResource, 0);
            f.chest.setItem(0, worn(Items.CHAINMAIL_BOOTS));
            f.chest.setItem(4, worn(Items.WOODEN_PICKAXE)); f.refresh();
            f.bench.setSettings(new SalvageSettings(ItemFilter.NONE.withMode(ItemFilter.Mode.BLACKLIST)
                    .toggleItem(ItemResource.of(Items.WOODEN_PICKAXE)), RedstoneMode.ALWAYS, true, 100, true));
            if (!f.bench.run(f.level, f.data, tick += interval) || f.count(worn(Items.CHAINMAIL_BOOTS)) != 0
                    || f.chest.getItem(4).isEmpty())
                { helper.fail("blocklist failed to process chainmail while excluding wooden tools"); return; }
            f.chest.setItem(0, worn(Items.IRON_AXE)); f.refresh();
            f.bench.setSettings(f.bench.settings().withRedstone(RedstoneMode.HIGH));
            if (f.bench.run(f.level, f.data, tick += interval)) { helper.fail("redstone gate ignored"); return; }
            f.bench.onSignalChanged(true);
            if (!f.bench.run(f.level, f.data, tick += interval)) { helper.fail("powered automation failed"); return; }
            var saved = saveBench(helper, f);
            var loaded = (SalvageBenchBlockEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(
                    f.benchPos, f.level.getBlockState(f.benchPos), saved, f.level.registryAccess());
            if (loaded == null || !loaded.settings().equals(f.bench.settings()))
                { helper.fail("automation settings did not survive save/load"); return; }
            var progress = f.bench.preview(1, f.level, f.data, f.network, station);
            if (progress.progress().processed() != 4) { helper.fail("actual progress count not four"); return; }
            if (!loaded.preview(1, f.level, f.data, f.network, station).progress().equals(progress.progress()))
                { helper.fail("actual progress count did not survive block save/load"); return; }
            var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), f.level.registryAccess());
            vstorage.network.payload.SalvageAutomationPayload.STREAM_CODEC.encode(buffer, progress);
            var decoded = vstorage.network.payload.SalvageAutomationPayload.STREAM_CODEC.decode(buffer);
            SalvageSettings.STREAM_CODEC.encode(buffer, f.bench.settings());
            var decodedSettings = SalvageSettings.STREAM_CODEC.decode(buffer);
            buffer.release();
            if (!decoded.equals(progress) || !decodedSettings.equals(f.bench.settings()))
                { helper.fail("Auto status/settings wire roundtrip changed preview or Grind option"); return; }
            var player = (net.minecraft.server.level.ServerPlayer) helper.makeMockServerPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(f.level.getServer(),
                    new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), player,
                    net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
                @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {}
            };
            player.setPos(net.minecraft.world.phys.Vec3.atCenterOf(f.benchPos));
            var menu = new vstorage.menu.SalvageMenu(1, player.getInventory(), f.benchPos, f.bench.settings());
            player.containerMenu = menu;
            menu.handle(new vstorage.network.payload.SalvageActionPayload(menu.containerId,
                    vstorage.network.payload.SalvageActionPayload.Action.CLAIM_GRINDSTONE_XP, ItemResource.EMPTY, 0));
            menu.handle(new vstorage.network.payload.SalvageActionPayload(menu.containerId,
                    vstorage.network.payload.SalvageActionPayload.Action.CLAIM_GRINDSTONE_XP, ItemResource.EMPTY, 0));
            if (player.totalExperience != xp || f.data.bankedXp(station.link().asLong()) != 0
                    || vstorage.station.StationSession.of(player) != null)
                { helper.fail("Auto screen XP claim duplicated payout or leaked station session"); return; }
            menu.handle(new vstorage.network.payload.SalvageActionPayload(menu.containerId,
                    vstorage.network.payload.SalvageActionPayload.Action.CLEAR_FILTER, ItemResource.EMPTY, 0));
            if (f.bench.settings().enabled() || !f.bench.settings().filter().isEmpty())
                { helper.fail("clearing filter must also pause automation before broadening blocklist"); return; }
            VSConfig.SERVER.salvageAutomation.set(false);
            if (f.bench.preview(1, f.level, f.data, f.network, station).state() != SalvageAutoState.SERVER_DISABLED)
                { helper.fail("disabled server reported armed instead of real gate"); return; }
            f.data.takeBankedXp(station.link().asLong());
            helper.succeed();
        } finally { VSConfig.SERVER.salvageAutomation.set(previous); }
    }

    /** Also runnable alone with Foxified Networking: no mock packet listener is constructed by this test. */
    static void connectionlessGrinding(GameTestHelper helper) {
        boolean previous = VSConfig.SERVER.salvageAutomation.get();
        VSConfig.SERVER.salvageAutomation.set(true);
        java.util.function.Consumer<net.neoforged.neoforge.event.GrindstoneEvent.OnTakeItem> listener = null;
        try {
            var f = setup(helper);
            var station = SalvageGrindstone.find(f.level, f.data, f.network);
            var enchanted = worn(Items.IRON_PICKAXE);
            enchanted.enchant(f.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.EFFICIENCY), 3);
            var resource = ItemResource.of(enchanted);
            f.chest.setItem(0, enchanted); f.refresh();
            var settings = new SalvageSettings(ItemFilter.NONE.toggleItem(ItemResource.of(Items.IRON_PICKAXE)),
                    RedstoneMode.ALWAYS, false, 80, true);
            f.bench.setSettings(settings);
            var off = f.bench.preview(1, f.level, f.data, f.network, station);
            f.bench.setSettings(settings.withEnabled(true));
            var on = f.bench.preview(1, f.level, f.data, f.network, station);
            if (off.state() != SalvageAutoState.OFF || on.state() != SalvageAutoState.READY || on.ready() != 1
                    || f.count(resource) != 1 || f.data.bankedXp(station.link().asLong()) != 0) {
                helper.fail("Auto off/on native preview consumed stock, awarded XP or failed eligibility"); return;
            }
            boolean[] cancel = {true};
            int[] takes = {0};
            boolean[] wrongActor = {false};
            listener = event -> {
                if (event.getContainerAccess().evaluate((level, pos) -> level == f.level && pos.equals(station.pos()), false)) {
                    takes[0]++;
                    wrongActor[0] |= event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer
                            || !event.getPlayer().isFakePlayer();
                    event.setXp(7);
                    event.setCanceled(cancel[0]);
                }
            };
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(listener);
            long tick = f.level.getGameTime() + 1000;
            if (f.bench.run(f.level, f.data, tick) || f.count(resource) != 1
                    || f.count(Items.IRON_NUGGET) != 0 || f.data.bankedXp(station.link().asLong()) != 0) {
                helper.fail("cancelled automatic native take lost source or created material/XP"); return;
            }
            cancel[0] = false;
            int interval = VSConfig.SERVER.nodeInterval.get();
            if (!f.bench.run(f.level, f.data, tick += interval) || f.count(resource) != 0
                    || f.count(Items.IRON_NUGGET) == 0 || f.data.bankedXp(station.link().asLong()) != 7) {
                helper.fail("connectionless native take failed to consume once and bank exact hook XP"); return;
            }
            f.data.bankXp(station.link().asLong(), VSConfig.SERVER.xpBankCap.get() - 7);
            f.chest.setItem(4, resource.toStack(1)); f.refresh();
            if (!f.bench.run(f.level, f.data, tick += interval) || f.count(resource) != 0
                    || f.data.bankedXp(station.link().asLong()) != VSConfig.SERVER.xpBankCap.get()) {
                helper.fail("automatic grind failed with full XP bank"); return;
            }
            var orbs = f.level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class,
                    new net.minecraft.world.phys.AABB(station.pos()).inflate(3));
            int overflow = orbs.stream().mapToInt(net.minecraft.world.entity.ExperienceOrb::getValue).sum();
            var leakedOwner = vstorage.station.StationSession.owningOrbAt(f.level.dimension(),
                    net.minecraft.world.phys.Vec3.atCenterOf(station.pos()));
            if (overflow != 7
                    || takes[0] != 3 || wrongActor[0]
                    || leakedOwner != null) {
                helper.fail("native take regression: overflow=" + overflow + ", orbs=" + orbs.size()
                        + ", takes=" + takes[0] + ", wrongActor=" + wrongActor[0] + ", leakedOwner=" + leakedOwner); return;
            }
            orbs.forEach(net.minecraft.world.entity.Entity::discard);
            f.data.takeBankedXp(station.link().asLong());
            helper.succeed();
        } finally {
            if (listener != null) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
            VSConfig.SERVER.salvageAutomation.set(previous);
        }
    }

    static void boundedAutomation(GameTestHelper helper) {
        boolean previous = VSConfig.SERVER.salvageAutomation.get();
        VSConfig.SERVER.salvageAutomation.set(true);
        try {
            var f = setup(helper);
            java.util.List<Container> stores = new java.util.ArrayList<>();
            stores.add(f.chest);
            for (int x = 3; x <= 5; x++) for (int y = 1; y <= 2; y++) {
                if (x == 3 && y == 1) continue;
                var at = new BlockPos(x, y, 2);
                helper.setBlock(at, Blocks.BARREL);
                stores.add((Container) f.level.getBlockEntity(helper.absolutePos(at)));
            }
            for (int x = 3; x <= 5; x++) {
                var at = new BlockPos(x, 1, 3);
                helper.setBlock(at, Blocks.BARREL);
                stores.add((Container) f.level.getBlockEntity(helper.absolutePos(at)));
            }
            f.data.flushPendingUpdates();
            for (int i = 0; i < 210; i++) {
                var named = worn(Items.IRON_PICKAXE);
                named.setDamageValue(named.getMaxDamage() - 1);
                named.set(DataComponents.CUSTOM_NAME, Component.literal("protected " + i));
                stores.get(i / 27).setItem(i % 27, named);
            }
            stores.get(7).setItem(21, worn(Items.IRON_PICKAXE)); f.refresh();
            f.bench.setSettings(new SalvageSettings(ItemFilter.NONE.withMode(ItemFilter.Mode.BLACKLIST),
                    RedstoneMode.ALWAYS, true, 80));
            int successes = 0;
            for (int attempt = 0; attempt < 10; attempt++) {
                if (f.bench.run(f.level, f.data, f.level.getGameTime() + 1000L
                        + attempt * VSConfig.SERVER.nodeInterval.get())) successes++;
            }
            if (successes != 1 || f.count(worn(Items.IRON_PICKAXE)) != 0)
                { helper.fail("bounded rejected-item attempts starved later eligible gear across cache refresh; successes=" + successes); return; }
            helper.succeed();
        } finally { VSConfig.SERVER.salvageAutomation.set(previous); }
    }
}
