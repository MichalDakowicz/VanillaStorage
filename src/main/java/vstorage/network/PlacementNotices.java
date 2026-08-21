package vstorage.network;

import it.unimi.dsi.fastutil.longs.LongList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import vstorage.config.VSConfig;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.PackedPos;

/**
 * The in-world hints of OVERVIEW §11, delivered a tick after the placement that earned them.
 *
 * <p><b>Why they cannot be sent from {@code setPlacedBy}.</b> Graph mutations are queued and resolved once per
 * level tick — that coalescing is what stops an explosion through a trim wall from costing eighty rebuilds
 * (§10). A hint written inside the placement hook therefore reads the graph <em>from before its own block
 * existed</em>: a link placed onto a perfectly good network reported "no hub", the second hub on a network
 * never noticed the first, and the cluster cap counted one cluster short forever. All three were the same bug
 * wearing three faces.
 *
 * <p>So placements queue a question here instead of answering one, and the questions are answered after the
 * flush, when the graph is what the player just made it. The queue is transient: a hint that was owed when the
 * server stopped is not owed when it starts again.
 */
public final class PlacementNotices {
    /** What was placed. The hint each one can earn is different, but the timing problem is identical. */
    public enum Kind {
        LINK,
        TERMINAL,
        HUB,
        STATION
    }

    private record Entry(UUID player, long pos, Kind kind) {}

    private final List<Entry> pending = new ArrayList<>();

    public void queue(ServerPlayer player, BlockPos pos, Kind kind) {
        this.pending.add(new Entry(player.getUUID(), pos.asLong(), kind));
    }

    public boolean isEmpty() {
        return this.pending.isEmpty();
    }

    /** Answers every queued question against the settled graph, then forgets them. */
    public void deliver(ServerLevel level, NetworkGraphData data) {
        if (this.pending.isEmpty()) {
            return;
        }

        for (Entry entry : this.pending) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(entry.player());
            if (player == null) {
                // Placed and then disconnected. Nothing to say and nobody to say it to.
                continue;
            }
            BlockPos pos = BlockPos.of(entry.pos());
            switch (entry.kind()) {
                case LINK -> link(player, data, pos);
                case TERMINAL -> terminal(player, data, pos);
                case HUB -> hub(player, data, pos);
                case STATION -> station(level, player, data, pos);
            }
        }
        this.pending.clear();
    }

    private static void link(ServerPlayer player, NetworkGraphData data, BlockPos pos) {
        if (data.clusterMembers(pos).isEmpty()) {
            hint(player, "hint.vstorage.link_touches_no_container");
            return;
        }

        int network = data.networkAt(pos);
        NetworkStatus status = data.statusOf(network);
        if (status == NetworkStatus.INERT) {
            hint(player, "hint.vstorage.no_hub");
            return;
        }
        if (status == NetworkStatus.HUB_CONFLICT) {
            hint(player, "hint.vstorage.hub_conflict_blocked");
            return;
        }

        // §3.3 — the cluster cap is a soft cap for server admins, so it warns rather than refusing. Saying so
        // at the moment it is crossed is the difference between an admin's limit and a mystery.
        int clusters = data.wiring().linksIn(network).size();
        int cap = VSConfig.SERVER.maxClustersPerNetwork.get();
        if (clusters > cap) {
            player.sendSystemMessage(
                    Component.translatable("warning.vstorage.cluster_cap", clusters, cap)
                            .withStyle(ChatFormatting.GOLD),
                    false);
        }
    }

    private static void terminal(ServerPlayer player, NetworkGraphData data, BlockPos pos) {
        NetworkStatus status = data.statusOf(data.networkAt(pos));
        if (status == NetworkStatus.INERT) {
            hint(player, "hint.vstorage.no_hub");
        } else if (status == NetworkStatus.HUB_CONFLICT) {
            hint(player, "hint.vstorage.hub_conflict_blocked");
        }
    }

    /**
     * §4.10 — a Tool Link answers two questions on placement, and the order matters: the station first.
     *
     * <p>A Tool Link beside nothing linkable is doing nothing whatever the network says, and "there is no
     * workstation here" is the more useful of the two sentences to be shown one at a time. The network notice
     * follows the terminal's wording, because a Tool Link on a hubless network is in exactly the same position
     * as a terminal on one: correct, and useless until the hub is placed.
     */
    private static void station(
            ServerLevel level, ServerPlayer player, NetworkGraphData data, BlockPos pos) {
        if (vstorage.station.StationLinks.stationOf(level, pos) == null) {
            hint(player, "hint.vstorage.tool_link_no_station");
            return;
        }

        int network = data.networkAt(pos);
        NetworkStatus status = data.statusOf(network);
        if (status == NetworkStatus.INERT) {
            hint(player, "hint.vstorage.no_hub");
            return;
        }
        if (status == NetworkStatus.HUB_CONFLICT) {
            hint(player, "hint.vstorage.hub_conflict_blocked");
            return;
        }

        // §4.10 prices remote workstations in build cost and gives servers a cap on top. A soft cap that never
        // says anything is indistinguishable from no cap, so crossing it warns — the same treatment the cluster
        // cap gets, and for the same reason.
        int links = data.wiring().stationsIn(network).size();
        int cap = VSConfig.SERVER.maxToolLinksPerNetwork.get();
        if (links > cap) {
            player.sendSystemMessage(
                    Component.translatable("warning.vstorage.tool_link_cap", links, cap)
                            .withStyle(ChatFormatting.GOLD),
                    false);
        }
    }

    /** Names every hub in the conflict, because there is no basis for picking one of them as the real owner. */
    private static void hub(ServerPlayer player, NetworkGraphData data, BlockPos pos) {
        int network = data.networkAt(pos);
        if (data.statusOf(network) != NetworkStatus.HUB_CONFLICT) {
            return;
        }

        LongList hubs = data.wiring().conflictingHubs(network);
        StringBuilder positions = new StringBuilder();
        for (int i = 0; i < hubs.size(); i++) {
            if (i > 0) {
                positions.append(", ");
            }
            positions.append(PackedPos.toShortString(hubs.getLong(i)));
        }
        player.sendSystemMessage(
                Component.translatable("warning.vstorage.hub_conflict", hubs.size(), positions.toString())
                        .withStyle(ChatFormatting.RED),
                false);
    }

    /** An actionbar line: the fix, at the moment the mistake is made, without filling chat with it. */
    public static void hint(ServerPlayer player, String translationKey) {
        player.sendSystemMessage(Component.translatable(translationKey), true);
    }
}
