package vstorage.menu;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.index.ClusterAccess;
import vstorage.index.ClusterSnapshot;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.NodeKind;
import vstorage.network.payload.ClusterSettingsPayload;
import vstorage.network.payload.FlowQueryPayload;
import vstorage.network.payload.FlowResultPayload;
import vstorage.network.payload.GroupEditPayload;
import vstorage.network.payload.HubSyncPayload;
import vstorage.network.payload.SetReservePayload;
import vstorage.network.sync.ClusterInfo;
import vstorage.network.sync.FlowEntry;
import vstorage.network.sync.GroupInfo;
import vstorage.network.sync.NetworkDiagnostics;
import vstorage.network.sync.NetworkItemEntry;
import vstorage.registry.VSMenus;
import vstorage.settings.TerminalGeometry;
import vstorage.routing.RoutingExplainer;
import vstorage.settings.ClusterSettings;

/**
 * The Network Hub's menu — the mod's single configuration surface (OVERVIEW §6).
 *
 * <p>Sent whole rather than as deltas, unlike the terminal, and the difference is deliberate. A terminal is a
 * live view of a moving thing and is open for as long as you are building; a hub screen is a form you open,
 * change something in, and close. Resending a few kilobytes when the graph changes is much easier to keep
 * correct than an incremental protocol, and it costs nothing when nobody has the screen open.
 *
 * <p>Every edit arrives as a complete {@link ClusterSettings} record for one cluster (§5.4), so a drag that
 * reorders eight rows is eight independent messages, each idempotent, and there is no half-applied state to
 * recover from if a player closes the screen mid-drag.
 */
public class HubMenu extends AbstractNetworkMenu {
    /**
     * Wide enough for seven tabs on one row.
     *
     * <p>The bar sizes each tab to its own label, so the panel's width is really a statement about how many
     * tabs there are: six fitted 300, and the Filter tab pushed it to 320. A second row of tabs would have cost
     * the content area more than the panel costs the screen.
     */
    public static final int IMAGE_WIDTH = 320;

    /** The player inventory is 162 wide; centring it is what keeps a wide panel from looking mis-built. */
    /**
     * The Hub's own card: everything about the network, ending where its button strip does.
     *
     * <p>The screen used to be one panel 283 pixels tall whose bottom third was the player's inventory floating
     * in 138 pixels of empty grey, because one width governed both halves (§7). They are two cards now.
     */
    public static final int CARD_HEIGHT = 196;

    /** The inner margin of both cards. Wider than the terminal's: a 320-pixel panel needs a real border. */
    public static final int CARD_PAD = 8;

    public static final int INVENTORY_CARD_LEFT = TerminalGeometry.centeredInventoryLeft(0, IMAGE_WIDTH, CARD_PAD);

    public static final int INVENTORY_LEFT = INVENTORY_CARD_LEFT + TerminalGeometry.inventorySlotsLeft(CARD_PAD);

    public static final int INVENTORY_TOP =
            CARD_HEIGHT + TerminalGeometry.GAP + TerminalGeometry.inventorySlotsTop(CARD_PAD);

    public static final int IMAGE_HEIGHT =
            CARD_HEIGHT + TerminalGeometry.GAP + TerminalGeometry.inventoryCardHeight(CARD_PAD);

    /** How often the screen is refreshed while open, in ticks. Fast enough to feel live, rare enough to be free. */
    private static final int RESEND_INTERVAL = 10;

    // ------------------------------------------------------------ server state

    private long lastSignature = Long.MIN_VALUE;
    private int ticksSinceSend = RESEND_INTERVAL;

    // ------------------------------------------------------------ client state

    private List<ClusterInfo> clusters = List.of();
    private List<NetworkItemEntry> reserves = List.of();
    private List<GroupInfo> groups = List.of();
    private LongList wiring = LongList.of();
    private boolean wiringTruncated;
    private NetworkDiagnostics diagnostics = NetworkDiagnostics.EMPTY;
    private long hubPos;
    private long clientRevision;
    private NetworkStatus clientStatus = NetworkStatus.INERT;

    /** The last Flow answer, or null before the player has asked one (§6, tab 3). */
    private @Nullable FlowResultPayload flow;

    public HubMenu(int containerId, Inventory inventory, BlockPos pos) {
        super(VSMenus.HUB.get(), containerId, inventory, pos, INVENTORY_LEFT, INVENTORY_TOP);
    }

    public HubMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(containerId, inventory, buffer.readBlockPos());
    }

    // -------------------------------------------------------------- client API

    public List<ClusterInfo> clusters() {
        return this.clusters;
    }

    public List<NetworkItemEntry> reserves() {
        return this.reserves;
    }

    /** The named Cluster Groups (§6, tab 5). */
    public List<GroupInfo> groups() {
        return this.groups;
    }

    /** Trim and access-block positions, for the Map tab's wiring (§6, tab 1). */
    public LongList wiring() {
        return this.wiring;
    }

    public boolean wiringTruncated() {
        return this.wiringTruncated;
    }

    /** The measured cost and health figures the Diagnostics tab draws (§6, tab 6; §10). */
    public NetworkDiagnostics diagnostics() {
        return this.diagnostics;
    }

    public long hubPos() {
        return this.hubPos;
    }

    public long clientRevision() {
        return this.clientRevision;
    }

    /** What the server says about the network, so a screen opened on a broken one can explain itself. */
    public NetworkStatus clientStatus() {
        return this.clientStatus;
    }

    public boolean hasSynced() {
        return this.clientRevision > 0;
    }

    /** The last routing explanation, for the Flow tab. Null until something is asked about. */
    public @Nullable FlowResultPayload flow() {
        return this.flow;
    }

    public void applyFlow(FlowResultPayload payload) {
        this.flow = payload;
    }

    public void applySync(HubSyncPayload payload) {
        this.clusters = payload.clusters();
        this.reserves = payload.reserves();
        this.groups = payload.groups();
        this.hubPos = payload.hubPos();
        this.wiringTruncated = payload.trimsTruncated();
        this.diagnostics = payload.diagnostics();
        this.clientStatus = payload.status();

        it.unimi.dsi.fastutil.longs.LongArrayList positions =
                new it.unimi.dsi.fastutil.longs.LongArrayList(payload.trims().size());
        for (Long trim : payload.trims()) {
            positions.add(trim.longValue());
        }
        this.wiring = positions;
        this.clientRevision++;
    }

    // ------------------------------------------------------------------ syncing

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();

        ServerPlayer player = this.serverPlayer();
        ServerLevel level = this.serverLevel();
        NetworkGraphData data = this.data();
        if (player == null || level == null || data == null) {
            return;
        }

        // The graph changing and the contents changing are both reasons to redraw, and neither is frequent
        // enough to need its own counter — one signature covers both, and the interval keeps a busy network
        // from resending on every item that moves.
        long signature = data.index().version() * 31 + data.wiring().placements() + data.wiring().removals();
        if (signature == this.lastSignature && ++this.ticksSinceSend < RESEND_INTERVAL) {
            return;
        }
        this.lastSignature = signature;
        this.ticksSinceSend = 0;

        PacketDistributor.sendToPlayer(player, this.buildSync(level, data));
    }

    private HubSyncPayload buildSync(ServerLevel level, NetworkGraphData data) {
        int network = this.network();
        LongList links = data.wiring().linksIn(network);

        List<ClusterInfo> infos = new ArrayList<>(links.size());
        for (int i = 0; i < links.size(); i++) {
            long linkPos = links.getLong(i);
            LongSet members = data.clusters().membersOf(linkPos);
            ClusterSnapshot snapshot = data.index().snapshotOf(linkPos);

            long items = 0;
            for (Object2LongMap.Entry<ItemResource> entry : snapshot.counts().object2LongEntrySet()) {
                items += entry.getLongValue();
            }

            infos.add(new ClusterInfo(
                    linkPos,
                    data.settings().effectiveFor(level, linkPos, members),
                    data.settings().isAuthored(linkPos),
                    items,
                    snapshot.usedSlots(),
                    snapshot.totalSlots(),
                    members.size(),
                    !members.isEmpty() && ClusterAccess.onlineCount(level, members) > 0,
                    dominantContainerName(level, members)));
        }

        return new HubSyncPayload(
                this.containerId,
                this.pos.asLong(),
                infos,
                this.reserveEntries(data, network),
                this.groupInfos(data),
                this.wiringPositions(data, network),
                data.wiring().sizeOf(network) > HubSyncPayload.MAX_TRIMS,
                this.diagnostics(level, data, network),
                data.statusOf(network));
    }

    /**
     * The figures tab 6 reports (§6, §10).
     *
     * <p>Measured, never estimated: the scan cost is the scanner's own moving average of ticks it actually
     * worked on, and the rebuild rate is a real sliding-window count. Anything the client can derive from the
     * cluster list it already has — cluster count, slot totals, how many are offline — is deliberately absent,
     * because two sources for one fact is how a diagnostics screen starts lying.
     */
    private NetworkDiagnostics diagnostics(ServerLevel level, NetworkGraphData data, int network) {
        return new NetworkDiagnostics(
                data.scanner().averageTickMillis(),
                data.scanner().lastTickMillis(),
                data.scanner().scheduledClusterCount(),
                data.scanner().backedOffClusterCount(),
                data.rebuildsPerMinute(level.getGameTime()),
                data.wiring().sizeOf(network),
                data.wiring().hubsIn(network).size(),
                data.wiring().networkCount(),
                data.wiring().stationsIn(network).size(),
                // §4.10 — counted by reading the world, which is affordable here for the same reason the
                // Workstations list is: a hub screen is a form you open, not a thing that ticks.
                linkedStations(level, data, network),
                jobCount(data, network, false),
                jobCount(data, network, true),
                // §4.11 — what the network offers, not what reaches the reader. Costs no look at the world:
                // both answers come out of the graph and the uplink cache.
                vstorage.wireless.WirelessReach.grantedOn(data, network).ordinal(),
                vstorage.wireless.WirelessReach.uplinkObstructedOn(data, network));
    }

    /**
     * Crafting jobs on this network, all of them or only the stalled ones (§4.6, §6 tab 6).
     *
     * <p>Every player's, not the reader's: the tab is about the network, and a job somebody else queued is
     * every bit as much a reason the iron is disappearing. Cancelling is the terminal's job and stays personal
     * (§4.6) — this row only says what is happening.
     */
    private static int jobCount(NetworkGraphData data, int network, boolean stalledOnly) {
        int count = 0;
        for (vstorage.crafting.CraftingJobs.Job job : data.jobs().jobsOn(data, network)) {
            if (!stalledOnly || job.isStalled()) {
                count++;
            }
        }
        return count;
    }

    /**
     * How many of the network's Tool Links have really adopted something (§4.10).
     *
     * <p>Six block reads per Tool Link, once per screen refresh. The count that matters is the difference from
     * the total: "four Tool Links, three stations" is a player's cue to go and find the one that is doing
     * nothing, and nothing on the block itself can tell them.
     */
    private static int linkedStations(ServerLevel level, NetworkGraphData data, int network) {
        it.unimi.dsi.fastutil.longs.LongList links = data.wiring().stationsIn(network);
        int linked = 0;
        for (int i = 0; i < links.size(); i++) {
            if (vstorage.station.StationLinks.stationOf(
                            level, net.minecraft.core.BlockPos.of(links.getLong(i)))
                    != null) {
                linked++;
            }
        }
        return linked;
    }

    /**
     * The named groups, with a live member count each (§6, tab 5).
     *
     * <p>Groups are a level-wide table rather than a per-network one, on the same reasoning as cluster
     * settings: a group is a description of how you like storage to behave, and splitting a network in half
     * should not halve your vocabulary for talking about it.
     */
    private List<GroupInfo> groupInfos(NetworkGraphData data) {
        java.util.Map<String, ClusterSettings> groups = data.settings().groups();
        List<GroupInfo> infos = new ArrayList<>(groups.size());
        for (java.util.Map.Entry<String, ClusterSettings> entry : groups.entrySet()) {
            infos.add(new GroupInfo(
                    entry.getKey(), entry.getValue(), data.settings().membersOf(entry.getKey())));
        }
        return infos;
    }

    private List<NetworkItemEntry> reserveEntries(NetworkGraphData data, int network) {
        LongList hubs = data.wiring().hubsIn(network);
        if (hubs.size() != 1) {
            return List.of();
        }

        LongList links = data.wiring().linksIn(network);
        List<NetworkItemEntry> entries = new ArrayList<>();
        for (Object2IntMap.Entry<ItemResource> entry :
                data.settings().reserves(hubs.getLong(0)).object2IntEntrySet()) {
            // The table shows what is reserved next to what is actually there, because "128 reserved" only
            // means anything beside "1,024 held".
            entries.add(new NetworkItemEntry(
                    entry.getKey(), data.index().totalOf(links, entry.getKey()), entry.getIntValue(), 0L));
        }
        return entries;
    }

    /**
     * The wiring positions the Map tab draws, capped.
     *
     * <p>Drawn from real coordinates so the map has the shape of what you built, and truncated out loud rather
     * than quietly — a network can hold unlimited trims (§3.3) and half a picture presented as a whole one
     * would be worse than an honest "showing the first 4,096".
     */
    private List<Long> wiringPositions(NetworkGraphData data, int network) {
        if (network == vstorage.network.graph.WiringGraph.NO_NETWORK) {
            return List.of();
        }
        List<Long> positions = new ArrayList<>(Math.min(data.wiring().sizeOf(network), HubSyncPayload.MAX_TRIMS));
        for (LongIterator it = data.wiring().nodesIn(network).iterator(); it.hasNext();) {
            if (positions.size() >= HubSyncPayload.MAX_TRIMS) {
                break;
            }
            long pos = it.nextLong();
            if (data.wiring().kindAt(pos) != NodeKind.LINK) {
                positions.add(pos);
            }
        }
        return positions;
    }

    /**
     * A display name for what a cluster is mostly made of.
     *
     * <p>Most-common rather than first-found: a drawer bank with one chest on the end should read as a drawer
     * bank, the same way its priority default does (§5.5).
     */
    public static Component dominantContainerName(ServerLevel level, LongSet members) {
        if (members.isEmpty()) {
            return Component.translatable("gui.vstorage.cluster.empty");
        }

        Object2IntMap<Block> counts = new Object2IntOpenHashMap<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (LongIterator it = members.iterator(); it.hasNext();) {
            long packed = it.nextLong();
            cursor.set(
                    vstorage.network.graph.PackedPos.x(packed),
                    vstorage.network.graph.PackedPos.y(packed),
                    vstorage.network.graph.PackedPos.z(packed));
            if (level.isLoaded(cursor)) {
                counts.mergeInt(level.getBlockState(cursor).getBlock(), 1, Integer::sum);
            }
        }

        Block best = null;
        int bestCount = 0;
        for (Object2IntMap.Entry<Block> entry : counts.object2IntEntrySet()) {
            if (entry.getIntValue() > bestCount) {
                best = entry.getKey();
                bestCount = entry.getIntValue();
            }
        }
        if (best == null) return Component.translatable("gui.vstorage.cluster.offline");
        // Sophisticated's block translation is a template such as "%s%sBarrel". Its block item supplies
        // the wood/name arguments, even on a default stack. Block.getName() skips that formatter entirely
        // and sent literal placeholders to every Hub tab. Use the item's display-name API for all providers;
        // blocks without an item retain their ordinary block name.
        ItemStack icon = new ItemStack(best);
        return icon.isEmpty() ? best.getName() : icon.getHoverName();
    }

    // ------------------------------------------------------------- server acts

    /** Applies a settings edit, after checking the cluster really is on this hub's network. */
    public void handle(ClusterSettingsPayload payload) {
        ServerPlayer player = this.serverPlayer();
        NetworkGraphData data = this.data();
        if (player == null || data == null || !this.stillValid(player)) {
            return;
        }
        if (this.status() != NetworkStatus.ACTIVE) {
            // A conflicted or hubless network configures nothing: there is no single owner to configure it as.
            return;
        }
        if (data.wiring().kindAt(payload.linkPos()) != NodeKind.LINK
                || data.wiring().networkAt(payload.linkPos()) != this.network()) {
            return;
        }

        if (data.settings().setAuthored(payload.linkPos(), payload.settings())) {
            data.markSettingsDirty();
            // Priorities and filters change what the terminal would say about routing, so open screens are
            // told to refresh even though no item moved.
            data.index().bumpVersion();
        }
    }

    /**
     * Answers "where does this go?" for the Flow tab (§6, tab 3).
     *
     * <p>Simulated, so asking costs nothing but arithmetic and nothing moves. Answered once per question rather
     * than kept live: the tab explains a decision, and a decision that redrew itself thirty times a second
     * would be unreadable as well as expensive (§10).
     */
    public void handle(FlowQueryPayload payload) {
        ServerPlayer player = this.serverPlayer();
        ServerLevel level = this.serverLevel();
        NetworkGraphData data = this.data();
        if (player == null || level == null || data == null || !this.stillValid(player)) {
            return;
        }

        int network = this.network();
        if (payload.resource().isEmpty() || this.status() != NetworkStatus.ACTIVE) {
            PacketDistributor.sendToPlayer(
                    player,
                    new FlowResultPayload(
                            this.containerId, payload.resource(), payload.extract(), 0, List.of()));
            return;
        }

        // The client sends what the player clicked; the server decides what is reasonable to simulate.
        int amount = RoutingExplainer.clampAmount(payload.resource(), payload.amount());
        List<FlowEntry> entries = payload.extract()
                ? RoutingExplainer.explainExtract(
                        level, data, network, payload.resource(), amount, this.pos.asLong())
                : RoutingExplainer.explainInsert(level, data, network, payload.resource(), amount);

        PacketDistributor.sendToPlayer(
                player,
                new FlowResultPayload(
                        this.containerId, payload.resource(), payload.extract(), amount, entries));
    }

    /**
     * Creates, edits or deletes a named Cluster Group (§6, tab 5).
     *
     * <p>Editing a group is what moves fifty drawer clusters at once, so it bumps the index version for the
     * same reason a cluster edit does: nothing moved, but what routing would do next changed, and an open
     * terminal is showing the old answer until it hears otherwise.
     */
    public void handle(GroupEditPayload payload) {
        ServerPlayer player = this.serverPlayer();
        NetworkGraphData data = this.data();
        if (player == null || data == null || !this.stillValid(player)) {
            return;
        }
        if (this.status() != NetworkStatus.ACTIVE) {
            return;
        }

        String name = payload.name().trim();
        if (name.isEmpty() || name.length() > GroupEditPayload.MAX_NAME_LENGTH) {
            return;
        }

        boolean changed = payload.delete()
                ? data.settings().deleteGroup(name)
                : data.settings().setGroup(name, payload.settings());
        if (changed) {
            data.markSettingsDirty();
            data.index().bumpVersion();
        }
    }

    /** Sets or clears an item reserve (§5.3). */
    public void handle(SetReservePayload payload) {
        ServerPlayer player = this.serverPlayer();
        NetworkGraphData data = this.data();
        if (player == null || data == null || !this.stillValid(player) || payload.resource().isEmpty()) {
            return;
        }
        if (this.status() != NetworkStatus.ACTIVE) {
            return;
        }

        if (data.settings().setReserve(this.pos.asLong(), payload.resource(), Math.max(0, payload.amount()))) {
            data.markSettingsDirty();
            data.index().bumpVersion();
        }
    }

    /**
     * The hub owns no slots of its own, so shift-clicking inside it does nothing rather than moving items
     * somewhere surprising. Configuration and storage are separate surfaces on purpose (§6).
     */
    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        return ItemStack.EMPTY;
    }
}
