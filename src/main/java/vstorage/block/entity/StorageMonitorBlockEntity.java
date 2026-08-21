package vstorage.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.network.NetworkGraphData;
import vstorage.registry.VSBlockEntities;
import vstorage.routing.NetworkRouter;

/**
 * What one monitor watches, and what it currently reads (OVERVIEW §4.8).
 *
 * <p><b>It does not tick.</b> The count is refreshed from the level's once-per-tick pass, and only when the
 * item index says something changed — the same early-out an open terminal uses (§10). A wall of monitors on an
 * idle network costs one comparison of a long per tick between all of them, not one per monitor.
 *
 * <p>The assignment is the block's own state rather than the player's, because a monitor is a label on a wall:
 * everyone who walks past should read the same thing.
 */
public class StorageMonitorBlockEntity extends BlockEntity {
    private ItemResource assigned = ItemResource.EMPTY;

    /** Last known network total, kept on the block so the renderer needs no lookup of its own. */
    private long count;

    public StorageMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(VSBlockEntities.STORAGE_MONITOR.get(), pos, state);
    }

    public ItemResource assigned() {
        return this.assigned;
    }

    public long count() {
        return this.count;
    }

    /**
     * Joins the level's monitor list.
     *
     * <p>Registering from the block entity rather than from placement is what makes it correct across chunk
     * unloads: a monitor that came back with its chunk re-registers, and one whose chunk is gone is not in the
     * list to be walked.
     */
    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            NetworkGraphData data = NetworkGraphData.get(serverLevel);
            data.addMonitor(this.worldPosition);
            this.refresh(data);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (this.level instanceof ServerLevel serverLevel) {
            NetworkGraphData existing = serverLevel.getDataStorage().get(NetworkGraphData.TYPE);
            if (existing != null) {
                existing.removeMonitor(this.worldPosition);
            }
        }
    }

    // -------------------------------------------------------------- behaviour

    /** Sneak-right-click: point this monitor at an item (§4.8). */
    public void assign(ItemResource resource) {
        this.assigned = resource.isEmpty() ? ItemResource.EMPTY : resource;
        this.count = 0;
        this.sync();
        if (this.level instanceof ServerLevel serverLevel) {
            this.refresh(NetworkGraphData.get(serverLevel));
        }
    }

    /**
     * Left-click: take one of what it is showing, or a whole stack while sneaking.
     *
     * <p>One rather than a stack, which is what §4.8 originally said and what the third test round asked for.
     * A monitor is a tap on the wall: punching it for a single torch is the gesture people reach for a hundred
     * times a session, and "I only wanted one" is not undoable once sixty-four are in your pack. The stack is
     * still one gesture away, behind the same sneak modifier that assigns the item.
     *
     * @param amount how many to take, from {@link #withdrawAmount}
     */
    public void withdraw(ServerLevel level, ServerPlayer player, int amount) {
        if (this.assigned.isEmpty() || amount <= 0) {
            return;
        }

        NetworkGraphData data = NetworkGraphData.get(level);
        int network = data.networkAt(this.worldPosition);
        NetworkRouter.Result result = NetworkRouter.extract(
                level,
                data,
                network,
                this.assigned,
                Math.min(amount, this.assigned.getMaxStackSize()),
                this.worldPosition.asLong(),
                true,
                false);
        if (result.moved() <= 0) {
            return;
        }

        ItemStack stack = this.assigned.toStack(result.moved());
        if (!player.getInventory().add(stack)) {
            // §5.6 — a withdrawal that will not fit goes back into the network rather than onto the floor.
            NetworkRouter.insert(level, data, network, this.assigned, stack.getCount(), false);
        }
        this.refresh(data);
    }

    /** How many one left-click takes: a stack while sneaking, otherwise one. */
    public int withdrawAmount(ServerPlayer player) {
        return player.isShiftKeyDown() ? this.assigned.getMaxStackSize() : 1;
    }

    /** Right-click with items: deposit them, whatever they are. */
    public void deposit(ServerLevel level, ServerPlayer player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty()) {
            return;
        }

        NetworkGraphData data = NetworkGraphData.get(level);
        NetworkRouter.Result result = NetworkRouter.insert(
                level,
                data,
                data.networkAt(this.worldPosition),
                ItemResource.of(held),
                held.getCount(),
                false);
        int consumed = result.moved() + result.voided();
        if (consumed > 0) {
            held.shrink(consumed);
            this.refresh(data);
        }
    }

    /** Empty-handed: say what is on the wall, for the case where the number is too small to read. */
    public void describe(ServerLevel level, ServerPlayer player) {
        if (this.assigned.isEmpty()) {
            player.sendSystemMessage(Component.translatable("hint.vstorage.monitor_unassigned"), true);
            return;
        }
        this.refresh(NetworkGraphData.get(level));
        player.sendSystemMessage(
                Component.translatable(
                        "hint.vstorage.monitor_count", this.assigned.getHoverName(), this.count),
                true);
    }

    /**
     * Re-reads the network total for the assigned item.
     *
     * <p>Called from the level's tick pass when the index version moved, and directly after any operation this
     * monitor performed itself — the same synchronous-for-our-own-work rule the terminal follows (§10), so the
     * number is right before the next frame rather than a tick later.
     */
    public void refresh(NetworkGraphData data) {
        if (this.assigned.isEmpty()) {
            return;
        }

        int network = data.networkAt(this.worldPosition);
        long total = data.index().totalOf(data.wiring().linksIn(network), this.assigned);
        if (total != this.count) {
            this.count = total;
            this.sync();
        }
    }

    private void sync() {
        this.setChanged();
        if (this.level != null) {
            this.level.sendBlockUpdated(
                    this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_ALL);
        }
    }

    // ------------------------------------------------------------ persistence

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!this.assigned.isEmpty()) {
            output.store("assigned", ItemResource.CODEC, this.assigned);
            output.putLong("count", this.count);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.assigned = input.read("assigned", ItemResource.CODEC).orElse(ItemResource.EMPTY);
        this.count = input.getLongOr("count", 0L);
    }

    /** The renderer draws from the block entity, so the client needs the assignment and the count. */
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveCustomOnly(registries);
    }
}
