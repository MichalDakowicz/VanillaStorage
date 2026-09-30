package vstorage.menu;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;
import vstorage.block.entity.ArtisanBenchBlockEntity;
import vstorage.config.VSConfig;
import vstorage.crafting.CraftPreferences;
import vstorage.crafting.CraftingJobs;
import vstorage.crafting.CraftingPlan;
import vstorage.crafting.CraftingPlanner;
import vstorage.crafting.PlanRows;
import vstorage.crafting.UpgradeSet;
import vstorage.crafting.VanillaRecipeIndex;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NodeKind;
import vstorage.network.graph.PackedPos;
import vstorage.network.payload.CraftPlanPayload;
import vstorage.network.payload.CraftQueryPayload;
import vstorage.network.payload.CraftStartPayload;
import vstorage.network.sync.PlanEntry;
import vstorage.routing.NetworkRouter;

/**
 * The server half of the crafting planner, as reached from a terminal (OVERVIEW §4.6).
 *
 * <p>Split out of {@link TerminalMenu} rather than added to it: the menu is already the mod's largest class and
 * this is a self-contained conversation — a question, an answer, and a job. Everything here is static and takes
 * the menu it is acting for, so there is no state to keep in step.
 *
 * <p><b>Both entry points re-resolve the plan from scratch.</b> The query does because that is what it is for;
 * the start does because the network moves while a player reads a diagram, and a job built from the tree the
 * client is holding would extract items that are no longer there. The client's message says <em>what</em> to
 * make, never <em>how</em>.
 */
final class TerminalCrafting {
    private TerminalCrafting() {}

    /**
     * Answers "how would I make this?" (§4.6). Nothing moves.
     *
     * <p><b>It answers on every path, including the ones where the answer is "I cannot".</b> The client shows
     * "Working it out…" until a reply arrives, so a query that returns without sending anything is a screen that
     * says it is thinking for ever — which is exactly what the third round reported, and it made a crashing
     * recipe probe look like a UI that did nothing. A silent early return is not an acceptable failure mode for a
     * request-reply screen, however unreachable the branch looks.
     */
    static void query(TerminalMenu menu, CraftQueryPayload payload) {
        ServerPlayer player = menu.serverPlayer();
        ServerLevel level = menu.serverLevel();
        NetworkGraphData data = menu.data();
        if (player == null) {
            // Nobody to answer. Every other bad state below still gets a reply.
            return;
        }
        if (level == null || data == null || !menu.stillValid(player)) {
            sendNothing(menu, player, payload);
            return;
        }

        recordChoice(player, payload);

        // §4.6 — Cancel. Before the plan is resolved, so the count the reply carries is the count after the
        // cancel rather than the one the player was looking at when they pressed it.
        //
        // **One click, deliberately, where the reserve confirmation of §5.3 takes two.** A confirmation exists
        // to stand in the way of losing something, and a job holds no items — cancelling one loses queued work
        // and nothing else. The click that reaches for Cancel is nearly always undoing a mistyped amount, so
        // making it hard would be the confirmation working backwards, which is the same argument the August
        // audit made for turning Void Overflow *off* in one click.
        if (payload.cancelJobs()) {
            int dropped = data.jobs().cancelFor(data, menu.network(), player.getUUID());
            if (dropped > 0) {
                player.sendSystemMessage(
                        Component.translatable("hint.vstorage.craft_cancelled", dropped), true);
            }
        }

        Resolved resolved;
        try {
            resolved = resolve(menu, level, data, player, payload.resource(), payload.amount());
        } catch (RuntimeException failed) {
            // The recipe index is built from whatever the server's datapacks hold, and planning walks it. A
            // plan that cannot be made is a screen that says so; an exception here used to be a screen that
            // never said anything (see VanillaRecipeIndex's class comment for the one that did it).
            VanillaStorage.LOGGER.error("Planning {} failed", payload.resource().getItem(), failed);
            sendNothing(menu, player, payload);
            return;
        }
        if (resolved == null) {
            sendNothing(menu, player, payload);
            return;
        }

        int flags = (resolved.plan().isComplete() ? CraftPlanPayload.FLAG_COMPLETE : 0)
                | (resolved.plan().truncated() ? CraftPlanPayload.FLAG_TRUNCATED : 0);
        List<PlanEntry> rows = PlanRows.flatten(resolved.plan().root(), resolved.index());

        PacketDistributor.sendToPlayer(
                player,
                new CraftPlanPayload(
                        menu.containerId,
                        payload.resource(),
                        resolved.amount(),
                        rows,
                        resolved.plan().crafts(),
                        resolved.upgrades().stepTicks(),
                        reserveDip(level, data, menu.network(), resolved.plan()),
                        flags,
                        runningJobs(data, menu.network(), player)));
    }

    /**
     * "There is no plan." A real answer, so the screen stops waiting for one.
     *
     * <p>It still carries the running-job count, and that matters more than it looks: a player whose network
     * has lost its bench gets no plan, and the Cancel button is the one control on the panel that still has
     * work to do. Reporting zero here would hide the jobs it can still stop.
     */
    private static void sendNothing(TerminalMenu menu, ServerPlayer player, CraftQueryPayload payload) {
        NetworkGraphData data = menu.data();
        int running = data == null ? 0 : runningJobs(data, menu.network(), player);
        PacketDistributor.sendToPlayer(
                player,
                new CraftPlanPayload(
                        menu.containerId, payload.resource(), 0, List.of(), 0, 20, 0, 0, running));
    }

    /** How many jobs this player has running on this network, for the planner's Cancel button (§4.6). */
    private static int runningJobs(NetworkGraphData data, int network, ServerPlayer player) {
        int count = 0;
        for (CraftingJobs.Job job : data.jobs().jobsOn(data, network)) {
            if (job.owner().equals(player.getUUID())) {
                count++;
            }
        }
        return count;
    }

    /** Queues the plan (§4.6, roadmap 3.9). */
    static void start(TerminalMenu menu, CraftStartPayload payload) {
        ServerPlayer player = menu.serverPlayer();
        ServerLevel level = menu.serverLevel();
        NetworkGraphData data = menu.data();
        if (player == null || level == null || data == null || !menu.stillValid(player)) {
            return;
        }

        int network = menu.network();
        if (data.jobs().jobsOn(data, network).size() >= VSConfig.SERVER.maxJobsPerNetwork.get()) {
            player.sendSystemMessage(Component.translatable("hint.vstorage.craft_too_many"), true);
            return;
        }

        Resolved resolved;
        try {
            resolved = resolve(menu, level, data, player, payload.resource(), payload.amount());
        } catch (RuntimeException failed) {
            // Same rule as the query: a failure the player can read, not a button that does nothing.
            VanillaStorage.LOGGER.error("Planning {} failed", payload.resource().getItem(), failed);
            resolved = null;
        }
        if (resolved == null || !resolved.plan().isComplete()) {
            player.sendSystemMessage(Component.translatable("hint.vstorage.craft_incomplete"), true);
            return;
        }

        // §5.3 — a reserve is a floor that only a player may lower, and only having been asked.
        int dip = reserveDip(level, data, network, resolved.plan());
        if (dip > 0 && !payload.confirmedReserve()) {
            player.sendSystemMessage(Component.translatable("hint.vstorage.craft_reserve", dip), true);
            return;
        }

        long bench = benchOn(level, data, network);
        if (bench == Long.MIN_VALUE) {
            player.sendSystemMessage(Component.translatable("hint.vstorage.craft_no_bench"), true);
            return;
        }

        Item item = payload.resource().getItem();
        var job = data.jobs()
                .submit(
                        player.getUUID(),
                        bench,
                        VanillaRecipeIndex.keyOf(item),
                        resolved.amount(),
                        resolved.plan().root(),
                        resolved.index(),
                        dip <= 0,
                        level.getGameTime());
        player.sendSystemMessage(
                Component.translatable(
                        job == null ? "hint.vstorage.craft_nothing_to_do" : "hint.vstorage.craft_queued",
                        resolved.amount(),
                        payload.resource().getHoverName()),
                true);
    }

    // ------------------------------------------------------------- resolution

    /** A plan and the things it was made with, so the caller does not have to work them out twice. */
    private record Resolved(CraftingPlan plan, VanillaRecipeIndex index, UpgradeSet upgrades, int amount) {}

    private static @Nullable Resolved resolve(
            TerminalMenu menu,
            ServerLevel level,
            NetworkGraphData data,
            ServerPlayer player,
            ItemResource resource,
            int requested) {
        if (resource.isEmpty() || !VSConfig.SERVER.artisanBenchEnabled.get()) {
            return null;
        }

        int network = menu.network();
        if (!ArtisanBenchBlockEntity.hasBench(level, data, network)) {
            return null;
        }

        UpgradeSet upgrades = ArtisanBenchBlockEntity.networkUpgrades(level, data, network);
        int cap = upgrades.itemsPerJob(
                VSConfig.SERVER.maxItemsPerJob.get(), VSConfig.SERVER.bulkItemsPerJob.get());
        int amount = Math.clamp(requested, 1, cap);

        VanillaRecipeIndex index = VanillaRecipeIndex.of(level);
        CraftingPlan plan = CraftingPlanner.plan(
                new CraftingPlanner.Request(
                        VanillaRecipeIndex.keyOf(resource.getItem()),
                        amount,
                        upgrades.maxDepth(VSConfig.SERVER.maxCraftDepth.get()),
                        upgrades.substitutes()),
                index.onNetwork(level, data, network, upgrades),
                stockOf(level, data, network),
                preferencesOf(player, index));

        return new Resolved(plan, index, upgrades, amount);
    }

    /**
     * What the network holds, as the planner needs it: a count per item type.
     *
     * <p><b>Only items with default components are counted.</b> A crafting ingredient matches item types, so a
     * damaged pickaxe would look like a usable pickaxe to the planner — and then the job would try to extract a
     * pristine one and stall forever. Counting only what the job can actually ask for keeps the plan and its
     * execution talking about the same items.
     */
    private static Int2IntMap stockOf(ServerLevel level, NetworkGraphData data, int network) {
        Int2IntMap stock = new Int2IntOpenHashMap();
        LongList links = data.wiring().linksIn(network);
        for (Object2LongMap.Entry<ItemResource> entry :
                data.index().aggregate(links).object2LongEntrySet()) {
            ItemResource resource = entry.getKey();
            if (!ItemResource.of(resource.getItem()).equals(resource)) {
                continue;
            }
            int key = VanillaRecipeIndex.keyOf(resource.getItem());
            long total = Math.min(Integer.MAX_VALUE, entry.getLongValue());
            stock.mergeInt(key, (int) total, Integer::sum);
        }
        return stock;
    }

    /** The player's remembered recipe choices, translated into the planner's numbering (§4.6). */
    private static Int2IntMap preferencesOf(ServerPlayer player, VanillaRecipeIndex index) {
        CraftPreferences preferences = player.getData(vstorage.registry.VSAttachments.CRAFT_PREFERENCES.get());
        Int2IntMap resolved = new Int2IntOpenHashMap();
        preferences.byItem().forEach((itemId, recipeId) -> {
            Item item = BuiltInRegistries.ITEM.getValue(itemId);
            int optionId = index.optionIdOf(recipeId);
            if (item != null && optionId >= 0) {
                resolved.put(VanillaRecipeIndex.keyOf(item), optionId);
            }
        });
        return resolved;
    }

    /** Records a chip click, so the same path is offered next time (§4.6). */
    private static void recordChoice(ServerPlayer player, CraftQueryPayload payload) {
        if (payload.chooseFor().isEmpty() || PlanEntry.NO_RECIPE.equals(payload.chooseRecipe())) {
            return;
        }
        Identifier item = BuiltInRegistries.ITEM.getKey(payload.chooseFor().getItem());
        CraftPreferences current = player.getData(vstorage.registry.VSAttachments.CRAFT_PREFERENCES.get());
        player.setData(
                vstorage.registry.VSAttachments.CRAFT_PREFERENCES.get(),
                current.with(item, payload.chooseRecipe()));
    }

    /**
     * How many items running this plan would take out of a reserve (§5.3).
     *
     * <p>Asked about the whole plan rather than per step, because that is the number the confirmation has to
     * state: "needs 40 iron ingots; 16 of them come out of your 128 reserve" is a sentence about the job.
     */
    private static int reserveDip(ServerLevel level, NetworkGraphData data, int network, CraftingPlan plan) {
        Int2IntMap draw = PlanRows.stockDraw(plan.root());
        LongList links = data.wiring().linksIn(network);
        int dip = 0;

        for (Int2IntMap.Entry entry : draw.int2IntEntrySet()) {
            Item item = VanillaRecipeIndex.itemOf(entry.getIntKey());
            if (item == null) {
                continue;
            }
            ItemResource resource = ItemResource.of(item);
            int reserve = NetworkRouter.reserveOf(data, network, resource);
            if (reserve <= 0) {
                continue;
            }
            long available = data.index().totalOf(links, resource);
            long remainder = available - entry.getIntValue();
            if (remainder < reserve) {
                dip += (int) Math.min(Integer.MAX_VALUE, reserve - Math.max(0, remainder));
            }
        }
        return dip;
    }

    /** A bench on this network to anchor the job to, or {@link Long#MIN_VALUE}. */
    private static long benchOn(ServerLevel level, NetworkGraphData data, int network) {
        LongList terminals = data.wiring().terminalsIn(network);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < terminals.size(); i++) {
            long packed = terminals.getLong(i);
            cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            if (data.wiring().kindAt(packed) == NodeKind.TERMINAL
                    && level.isLoaded(cursor)
                    && level.getBlockEntity(cursor) instanceof ArtisanBenchBlockEntity) {
                return packed;
            }
        }
        return Long.MIN_VALUE;
    }
}
