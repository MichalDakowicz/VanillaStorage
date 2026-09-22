package vstorage.menu;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;
import vstorage.block.NetworkNodeBlock;
import vstorage.index.NetworkSnapshot;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.WiringGraph;
import vstorage.network.payload.NetworkItemListPayload;
import vstorage.network.payload.NetworkItemQueryPayload;
import vstorage.network.sync.NetworkItemEntry;
import vstorage.network.sync.ResyncThrottle;

/**
 * What the terminal and hub menus share: a position on the network, and the discipline of resolving the network
 * from it every time rather than remembering it.
 *
 * <p><b>Network ids are never cached.</b> They are connected-component ids, so extending a trim run while a
 * screen is open renumbers them (§3.3). A menu that held onto an id would keep showing a network that no longer
 * exists under that number — so the id is looked up from the block's position on every use, which is a single
 * map read.
 *
 * <p><b>Still-valid is a real check, not a distance guess.</b> The block has to still be one of ours and the
 * player has to still be near it, because a screen open on a broken terminal must stop working immediately
 * rather than keep operating a network from nowhere.
 */
public abstract class AbstractNetworkMenu extends AbstractContainerMenu {
    /** How far a player may drift from the block before the screen closes itself. Vanilla's container rule. */
    private static final double MAX_DISTANCE_SQUARED = 64.0;

    /**
     * How often one screen may ask what the network holds (§10).
     *
     * <p>The answer is a sum over every link's snapshot, so it is cheap but not free, and it is asked by a
     * client — which means the rate has to be ours rather than the client's. Twenty ticks is the terminal's
     * resync cooldown, chosen for the same reason and kept the same so there is one number to reason about.
     */
    private static final int ITEM_QUERY_COOLDOWN_TICKS = 20;

    protected final Player player;
    protected final BlockPos pos;
    protected final Level level;

    /** Server side: the rate limit on {@link #handle(NetworkItemQueryPayload)}. Unused on the client. */
    private final ResyncThrottle itemQueryThrottle = new ResyncThrottle(ITEM_QUERY_COOLDOWN_TICKS);

    /** Client side: the last answer, or {@code null} while none has arrived. */
    private @Nullable List<NetworkItemEntry> networkItems;

    /** Client side: the status that came with {@link #networkItems}, so an empty list can explain itself. */
    private NetworkStatus networkItemStatus = NetworkStatus.INERT;

    protected AbstractNetworkMenu(
            MenuType<?> type, int containerId, Inventory inventory, BlockPos pos, int inventoryTop) {
        this(type, containerId, inventory, pos, 8, inventoryTop);
    }

    /**
     * The same, for a screen wide enough that the player's inventory has to be centred rather than left-aligned.
     *
     * <p>Vanilla's own wide screens centre it, and a 162-pixel inventory pinned to the left of a 300-pixel panel
     * reads as a layout bug rather than as a choice.
     */
    protected AbstractNetworkMenu(
            MenuType<?> type,
            int containerId,
            Inventory inventory,
            BlockPos pos,
            int inventoryLeft,
            int inventoryTop) {
        this(type, containerId, inventory, pos, inventoryLeft, inventoryTop, null);
    }

    /**
     * The same, for a menu whose network is in a different dimension from the player (§4.11's Echo Anchor).
     *
     * @param networkDimension where the network lives, or {@code null} for "wherever the player is"
     */
    protected AbstractNetworkMenu(
            MenuType<?> type,
            int containerId,
            Inventory inventory,
            BlockPos pos,
            int inventoryLeft,
            int inventoryTop,
            @Nullable ResourceKey<Level> networkDimension) {
        super(type, containerId);
        this.player = inventory.player;
        this.pos = pos;
        this.level = networkLevel(inventory.player, networkDimension);
        this.addStandardInventorySlots(inventory, inventoryLeft, inventoryTop);
    }

    /**
     * The level the network lives in, which is not always the level the player is standing in.
     *
     * <p><b>This is the whole of round 4's row 64</b> — "opens no items shown though and cant deposit" for an
     * Echo Anchor used from the Nether. The field used to be {@code inventory.player.level()} unconditionally,
     * so a cross-dimensional terminal read the <em>Nether's</em> saved graph and looked up an Overworld hub
     * position in it. That resolves to no network, which is an empty item list and a refused deposit — the
     * screen was working perfectly against the wrong world. §4.11's cross-dimension tier had therefore never
     * worked, and could not have.
     *
     * <p>Resolved once in the constructor rather than per call, because a menu that changed which world it was
     * operating halfway through a click would be worse than one that picked the wrong one. Client side it is
     * always the player's level: every graph read here is server-only, and the client has no other level to
     * offer.
     */
    private static Level networkLevel(Player player, @Nullable ResourceKey<Level> dimension) {
        Level local = player.level();
        if (dimension == null || local.dimension().equals(dimension) || local.isClientSide()) {
            return local;
        }
        ServerLevel resolved = local.getServer() == null ? null : local.getServer().getLevel(dimension);
        // A dimension that is not loaded is not a reason to fail the constructor: the menu resolves to no
        // network, which is a state every screen already draws and explains (§7).
        return resolved == null ? local : resolved;
    }

    public BlockPos pos() {
        return this.pos;
    }

    /** The server-side graph, or {@code null} on the client and before anything has been built. */
    protected @Nullable NetworkGraphData data() {
        return this.level instanceof ServerLevel serverLevel
                ? serverLevel.getDataStorage().get(NetworkGraphData.TYPE)
                : null;
    }

    protected @Nullable ServerLevel serverLevel() {
        return this.level instanceof ServerLevel serverLevel ? serverLevel : null;
    }

    protected @Nullable ServerPlayer serverPlayer() {
        return this.player instanceof ServerPlayer serverPlayer ? serverPlayer : null;
    }

    /** The network this block currently belongs to, resolved fresh. {@link WiringGraph#NO_NETWORK} if none. */
    protected int network() {
        NetworkGraphData data = this.data();
        return data == null ? WiringGraph.NO_NETWORK : data.networkAt(this.pos);
    }

    /** The network's status, which is what an empty screen shows instead of an empty list (§7). */
    public NetworkStatus status() {
        NetworkGraphData data = this.data();
        return data == null ? NetworkStatus.INERT : data.statusOf(data.networkAt(this.pos));
    }

    // ------------------------------------------------------- what the network holds (§6, §10)

    /**
     * Answers "what does this network hold" for a screen that is not a terminal (§6).
     *
     * <p>Lives here rather than on each menu because three screens want it — the Hub's filter and reserve
     * tables, a node's filter, the Salvage Bench's automation list — and all three already are a position on a
     * network, which is the entire question. {@link TerminalMenu} inherits it and never asks, which costs a
     * field it does not read and saves a second implementation of the one thing in this file that talks to the
     * index.
     *
     * <p><b>An answer is always sent when one is sent at all.</b> A network with no hub, an inert one and a
     * genuinely empty one each get an empty list and their real status rather than silence, because silence is
     * the one thing a picker cannot draw: the terminal spent a whole round stuck on "Reading the network"
     * because a dropped snapshot and an unsent one look identical from the client (see {@code
     * VSPayloads#terminalSync}).
     *
     * <p>A query refused by the rate limit is the exception, and it is deliberately silent: the client asked
     * twice inside a second, so it already has an answer or one is on its way. A picker must therefore be able
     * to ask again rather than wait for ever on its first attempt.
     */
    public void handle(NetworkItemQueryPayload payload) {
        ServerPlayer player = this.serverPlayer();
        ServerLevel level = this.serverLevel();
        if (player == null || level == null || !this.stillValid(player)) {
            return;
        }
        if (!this.itemQueryThrottle.allow(level.getGameTime())) {
            return;
        }

        NetworkGraphData data = this.data();
        NetworkStatus status = this.status();
        // Only an active network has an index worth summing: the other statuses mean "there is no network
        // here", and asking anyway would walk zero links to build the same empty list more slowly.
        List<NetworkItemEntry> rows = data == null || status != NetworkStatus.ACTIVE
                ? List.of()
                : NetworkSnapshot.of(level, data, this.network());
        PacketDistributor.sendToPlayer(player, new NetworkItemListPayload(this.containerId, status, rows));
    }

    /** Client side: the network's items as last answered, or {@code null} while nothing has been. */
    public @Nullable List<NetworkItemEntry> networkItems() {
        return this.networkItems;
    }

    /** Client side: the status the item list arrived with, which is what an empty list means. */
    public NetworkStatus networkItemStatus() {
        return this.networkItemStatus;
    }

    /** Client side: an answer arriving. Replaces wholesale — this list is never a delta. */
    public void applyNetworkItems(NetworkItemListPayload payload) {
        this.networkItems = List.copyOf(payload.entries());
        this.networkItemStatus = payload.status();
    }

    @Override
    public boolean stillValid(Player player) {
        Block block = this.level.getBlockState(this.pos).getBlock();
        return block instanceof NetworkNodeBlock
                && player.distanceToSqr(
                                this.pos.getX() + 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5)
                        <= MAX_DISTANCE_SQUARED;
    }
}
