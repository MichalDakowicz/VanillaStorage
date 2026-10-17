package vstorage.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import vstorage.automation.NodeRole;
import vstorage.block.entity.AutomationNodeBlockEntity;
import vstorage.network.payload.NodeSettingsPayload;
import vstorage.registry.VSMenus;
import vstorage.settings.NodeSettings;
import vstorage.settings.TerminalGeometry;

/**
 * One automation node's configuration screen, server side (OVERVIEW §4.7).
 *
 * <p>Smaller than the hub's menu in every way, and for a reason worth naming: a node is a form with four
 * answers on it, not a live view of anything. There is no delta stream, no periodic resend and no signature to
 * compare — the settings arrive with the open packet, an edit is one whole-record message in, and the server's
 * answer is the same record back out after it has been clamped. Nothing here costs a tick while the screen is
 * shut, and almost nothing while it is open.
 *
 * <p>The node's own inventory is not exposed: a node has none. The player's inventory is here because clicking
 * your own items is how a filter is written (§6, tab 7's vocabulary, reused).
 */
public class NodeMenu extends AbstractNetworkMenu {
    /**
     * Wider than a chest, and that is the point (§4.7).
     *
     * <p>It was 176 — one vanilla chest — and round 4 asked for this screen by name: "the importer exporter
     * stock and backpack dock should have a better ux and ui especially". At a chest's width the four controls
     * had to be stacked in one column, the filter list had no room for an item icon beside a name, and the two
     * toggles were text you had to already know were clickable. Two columns of controls and a full-width list
     * need 204 pixels of content, and the extra height buys the list five rows of eighteen instead of five of
     * twelve.
     */
    public static final int IMAGE_WIDTH = 220;

    public static final int INVENTORY_TOP = 200;

    public static final int IMAGE_HEIGHT = INVENTORY_TOP + 76 + 7;

    /** Centred, because a 162-pixel inventory pinned left of a 220-pixel panel reads as a layout bug. */
    private static final int INVENTORY_LEFT = (IMAGE_WIDTH - 162) / 2 + TerminalGeometry.SLOT_INSET;

    private final NodeRole role;

    /** The client's copy, and on the server the last value sent. Authored on the block entity, not here. */
    private NodeSettings settings;

    /**
     * How fast this node runs: items per operation, and ticks between operations (§4.7, §13).
     *
     * <p>Both are server config, which the client is never told (§13.6 keeps it server-side) — so a player
     * asking "why is this node slow" had to open the server's config file to find out that it moves eight items
     * a second by design. Two ints through vanilla's own container data is the whole fix; they change only on a
     * config reload, and a payload would have been a second protocol for two numbers.
     */
    private final net.minecraft.world.inventory.ContainerData rate =
            new net.minecraft.world.inventory.SimpleContainerData(2);

    public NodeMenu(int containerId, Inventory inventory, BlockPos pos, NodeRole role, NodeSettings settings) {
        super(VSMenus.NODE.get(), containerId, inventory, pos, INVENTORY_LEFT, INVENTORY_TOP);
        this.role = role;
        this.settings = settings;
        this.addDataSlots(this.rate);
    }

    /** How many items one operation moves. */
    public int rateBatch() {
        return Math.max(1, this.rate.get(0));
    }

    /** How many ticks pass between operations. */
    public int rateInterval() {
        return Math.max(1, this.rate.get(1));
    }

    @Override
    public void broadcastChanges() {
        if (this.serverPlayer() != null) {
            this.rate.set(0, vstorage.config.VSConfig.SERVER.nodeBatch.get());
            this.rate.set(1, vstorage.config.VSConfig.SERVER.nodeInterval.get());
        }
        super.broadcastChanges();
    }

    public NodeMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(
                containerId,
                inventory,
                buffer.readBlockPos(),
                buffer.readEnum(NodeRole.class),
                NodeSettings.STREAM_CODEC.decode(buffer));
    }

    // -------------------------------------------------------------- client API

    public NodeRole role() {
        return this.role;
    }

    public NodeSettings settings() {
        return this.settings;
    }

    /** The server's answer to an edit: the record it actually stored, clamps and all. */
    public void applySettings(NodeSettings settings) {
        this.settings = settings;
    }

    // -------------------------------------------------------------- server API

    /**
     * Applies an edit and echoes back what was stored.
     *
     * <p>The echo is not ceremony. {@link NodeSettings} clamps its stock amount on construction, so the record
     * the server keeps can legitimately differ from the one the client sent, and a screen left showing the
     * unclamped number would keep re-sending it. Echoing also means the screen is correct if two players have
     * the same node open.
     */
    public void handle(NodeSettingsPayload payload) {
        ServerPlayer player = this.serverPlayer();
        if (player == null || !this.stillValid(player)) {
            return;
        }
        if (!(this.level.getBlockEntity(this.pos) instanceof AutomationNodeBlockEntity node)) {
            return;
        }

        node.setSettings(payload.settings());
        this.settings = node.settings();
        PacketDistributor.sendToPlayer(player, new NodeSettingsPayload(this.containerId, this.settings));
    }

    /** No slots of our own, so nothing to shift-click into. */
    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        return ItemStack.EMPTY;
    }
}
