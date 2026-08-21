package vstorage.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;
import vstorage.block.NetworkNodeBlock;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.WiringGraph;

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

    protected final Player player;
    protected final BlockPos pos;
    protected final Level level;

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
        super(type, containerId);
        this.player = inventory.player;
        this.pos = pos;
        this.level = inventory.player.level();
        this.addStandardInventorySlots(inventory, inventoryLeft, inventoryTop);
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

    @Override
    public boolean stillValid(Player player) {
        Block block = this.level.getBlockState(this.pos).getBlock();
        return block instanceof NetworkNodeBlock
                && player.distanceToSqr(
                                this.pos.getX() + 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5)
                        <= MAX_DISTANCE_SQUARED;
    }
}
