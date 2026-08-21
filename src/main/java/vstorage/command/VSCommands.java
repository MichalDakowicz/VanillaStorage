package vstorage.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import vstorage.VanillaStorage;
import vstorage.index.ClusterSnapshot;
import vstorage.index.NetworkItemIndex;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.NodeKind;
import vstorage.network.graph.PackedPos;
import vstorage.network.graph.WiringGraph;
import vstorage.routing.NetworkRouter;
import vstorage.routing.RoutingStep;

/**
 * {@code /vstorage} — an operator-only view of what the graph currently believes.
 *
 * <p>This is the text version of what the Hub screen's Diagnostics tab will show (OVERVIEW §6, tab 6), and it
 * exists for the same reason: a laggy or wrongly-wired setup has to be diagnosable rather than a mystery. It is
 * also how the block-to-graph wiring is verified end to end in a real world, since the graph's own tests run
 * without the game.
 *
 * <p>Every line is logged as well as replied, so a datapack function or a headless server run can be read out
 * of the log.
 */
public final class VSCommands {
    private VSCommands() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener(VSCommands::onRegisterCommands);
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher(), event.getBuildContext());
    }

    private static void register(
            CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("vstorage")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));

        // Routing is the one part of the mod whose only user-facing surface is a screen, and a screen cannot be
        // driven from a datapack function. These two are how insert and extract get exercised in a real world
        // at all — they run exactly the code a terminal click runs, against the network the given block is on.
        root.then(Commands.literal("insert")
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("item", ItemArgument.item(buildContext))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 4096))
                                        .executes(context -> route(
                                                context.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(context, "pos"),
                                                ItemArgument.getItem(context, "item"),
                                                IntegerArgumentType.getInteger(context, "count"),
                                                true))))));
        root.then(Commands.literal("extract")
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("item", ItemArgument.item(buildContext))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 4096))
                                        .executes(context -> route(
                                                context.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(context, "pos"),
                                                ItemArgument.getItem(context, "item"),
                                                IntegerArgumentType.getInteger(context, "count"),
                                                false))))));

        root.then(Commands.literal("graph").executes(context -> graph(context.getSource())));
        root.then(Commands.literal("cluster")
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(context -> cluster(
                                context.getSource(), BlockPosArgument.getLoadedBlockPos(context, "pos")))));
        root.then(Commands.literal("index").executes(context -> index(context.getSource())));

        dispatcher.register(root);
    }

    private static int graph(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        NetworkGraphData data = level.getDataStorage().get(NetworkGraphData.TYPE);
        if (data == null) {
            reply(source, Component.translatable("commands.vstorage.graph.none"));
            return 0;
        }

        WiringGraph wiring = data.wiring();
        reply(source, Component.translatable(
                "commands.vstorage.graph.header", wiring.networkCount(), wiring.nodeCount()));

        for (int network : wiring.networkIds()) {
            LongList hubs = wiring.hubsIn(network);
            reply(source, Component.translatable(
                    "commands.vstorage.graph.network",
                    network,
                    wiring.statusOf(network).name(),
                    wiring.sizeOf(network),
                    hubs.size(),
                    wiring.linksIn(network).size(),
                    wiring.terminalsIn(network).size()));
        }

        // §3.3 — what force-loading is actually costing, in the one place a player can already see what the
        // graph believes. A number in a log is how "the mod is holding my server open" stops being a suspicion.
        reply(source, Component.translatable(
                "commands.vstorage.graph.chunks",
                data.chunks().heldCount(),
                vstorage.config.VSConfig.SERVER.maxForcedChunks.get(),
                vstorage.config.VSConfig.SERVER.forceLoadChunks.get()
                        ? Component.translatable("commands.vstorage.graph.chunks.on")
                        : Component.translatable("commands.vstorage.graph.chunks.off")));
        return wiring.networkCount();
    }

    private static int cluster(CommandSourceStack source, BlockPos pos) throws CommandSyntaxException {
        ServerLevel level = source.getLevel();
        NetworkGraphData data = level.getDataStorage().get(NetworkGraphData.TYPE);
        if (data == null || data.wiring().kindAt(pos.asLong()) != NodeKind.LINK) {
            reply(source, Component.translatable("commands.vstorage.cluster.not_a_link", pos.toShortString()));
            return 0;
        }

        int members = data.clusterMembers(pos).size();
        int network = data.networkAt(pos);
        NetworkStatus status = data.statusOf(network);
        reply(source, Component.translatable(
                "commands.vstorage.cluster.result",
                PackedPos.toShortString(pos.asLong()),
                members,
                data.onlineMemberCount(pos),
                network,
                status.name()));
        return members;
    }

    /**
     * Runs one real routing operation against the network the given block is on (OVERVIEW §5).
     *
     * <p>Extraction here is a <em>void</em> extraction: the items come out of the network and go nowhere,
     * because the caller is a command with no inventory. That is fine for what this is for — checking that the
     * network gives up what it should, in the order it should — and it is why the command is operator-only.
     */
    private static int route(
            CommandSourceStack source, BlockPos pos, ItemInput item, int count, boolean inserting)
            throws CommandSyntaxException {
        ServerLevel level = source.getLevel();
        NetworkGraphData data = level.getDataStorage().get(NetworkGraphData.TYPE);
        if (data == null || data.wiring().kindAt(pos.asLong()) == null) {
            reply(source, Component.translatable("commands.vstorage.route.not_a_node", pos.toShortString()));
            return 0;
        }

        ItemResource resource = ItemResource.of(item.createItemStack(1));
        int network = data.networkAt(pos);
        NetworkRouter.Result result = inserting
                ? NetworkRouter.insert(level, data, network, resource, count, false)
                : NetworkRouter.extract(level, data, network, resource, count, pos.asLong(), true, false);

        reply(source, Component.translatable(
                inserting ? "commands.vstorage.route.inserted" : "commands.vstorage.route.extracted",
                result.moved(),
                count,
                resource.getHoverName(),
                result.plan().size()));
        for (RoutingStep step : result.plan()) {
            reply(source, Component.translatable(
                    "commands.vstorage.route.step",
                    PackedPos.toShortString(step.clusterKey()),
                    step.amount(),
                    step.reason().name()));
        }
        return result.moved();
    }

    /**
     * The measured cost of the item index (OVERVIEW §10) — the text form of the Diagnostics tab's headline
     * numbers, and the only honest way to check the "under 0.5 ms per tick" target, which depends on how many
     * containers of whose mods are actually being read.
     */
    private static int index(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        NetworkGraphData data = level.getDataStorage().get(NetworkGraphData.TYPE);
        if (data == null) {
            reply(source, Component.translatable("commands.vstorage.graph.none"));
            return 0;
        }

        NetworkItemIndex index = data.index();
        reply(source, Component.translatable(
                "commands.vstorage.index.header",
                index.trackedClusterCount(),
                index.refreshes(),
                index.changes(),
                String.format(
                        java.util.Locale.ROOT,
                        "%.3f (last %.3f)",
                        data.scanner().averageTickMillis(),
                        data.scanner().lastTickMillis())));

        for (LongIterator it = data.wiring().positionsOfKind(NodeKind.LINK).iterator(); it.hasNext();) {
            long linkPos = it.nextLong();
            ClusterSnapshot snapshot = index.snapshotOf(linkPos);
            reply(source, Component.translatable(
                    "commands.vstorage.index.cluster",
                    PackedPos.toShortString(linkPos),
                    snapshot.counts().size(),
                    snapshot.usedSlots(),
                    snapshot.totalSlots()));
        }
        return index.trackedClusterCount();
    }

    /**
     * Replies to the caller and logs the same line. A datapack {@code load} function has no chat to reply to, so
     * without the log half of this the automated checks would be invisible.
     */
    private static void reply(CommandSourceStack source, Component message) {
        source.sendSuccess(() -> message, false);
        VanillaStorage.LOGGER.info("[/vstorage] {}", message.getString());
    }
}
