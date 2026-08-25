package vstorage.block.entity;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;
import vstorage.automation.NodeMath;
import vstorage.automation.NodeRole;
import vstorage.block.AutomationNodeBlock;
import vstorage.config.VSConfig;
import vstorage.menu.NodeMenu;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.registry.VSBlockEntities;
import vstorage.routing.NetworkRouter;
import vstorage.settings.ItemFilter;
import vstorage.settings.NodeSettings;

/**
 * One automation node's setup and its one operation (OVERVIEW §4.7).
 *
 * <p><b>It is not a ticker.</b> {@link #run} is called from the level's single per-tick pass, which walks a set
 * of node positions the same way it walks the monitor set (§4.8, §10) — so a level with no nodes does no work,
 * and a node whose rate limit has not elapsed costs one subtraction rather than a capability lookup.
 *
 * <p><b>Both halves of a move are checked before either happens.</b> Every operation probes the source and the
 * destination with rolled-back transactions, moves the smaller of the two answers, and puts back anything the
 * destination refused after all — §5.6's "reject, never void" applied to the one part of the mod that moves
 * items with nobody watching. The last resort is the floor, never deletion.
 */
public class AutomationNodeBlockEntity extends BlockEntity implements MenuProvider, vstorage.automation.TickingNode {
    private final NodeRole role;

    private NodeSettings settings = NodeSettings.DEFAULT;

    /** Which candidate the next operation starts from, for round-robin (§4.7). */
    private int cursor;

    /** The last signal state seen, so a change can be recognised as a rising edge rather than as a level. */
    private boolean powered;

    /** A rising edge that has arrived and not yet been spent. Only {@code PULSE} reads it. */
    private boolean pulsePending;

    /** Game time of the last attempted operation. Transient: a reload may act immediately, which is harmless. */
    private long lastRun = Long.MIN_VALUE;

    // The resolved item list for a filter that names a #tag or an @mod, and what it was resolved from. See
    // exportTargets: this is what keeps a pattern filter from costing a network-wide read per operation.
    private @Nullable List<ItemResource> resolved;
    private @Nullable ItemFilter resolvedFor;
    private long resolvedAt = Long.MIN_VALUE;

    public AutomationNodeBlockEntity(BlockPos pos, BlockState state, NodeRole role) {
        super(VSBlockEntities.AUTOMATION_NODE.get(), pos, state);
        this.role = role;
    }

    public NodeRole role() {
        return this.role;
    }

    public NodeSettings settings() {
        return this.settings;
    }

    /** Applies an edited setup, from the screen or from a Config Card. */
    public void setSettings(NodeSettings settings) {
        this.settings = settings;
        // The cursor indexes a list the new filter may have made shorter, and a stale one would skip entries
        // until it happened to wrap. Cheaper to forget it than to remap it.
        this.cursor = 0;
        this.resolved = null;
        this.resolvedFor = null;
        this.setChanged();
    }

    // ------------------------------------------------------------- lifecycle

    /**
     * Joins the level's node list.
     *
     * <p>From the block entity rather than from placement, for the same reason the monitor does it (§4.8): a
     * node that came back with its chunk re-registers itself, and one whose chunk is gone is not in the list to
     * be walked.
     */
    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            NetworkGraphData.get(serverLevel).addNode(this.worldPosition);
            // The signal is sampled once here so that a node loaded into an already-powered position knows it
            // is powered. Without it, HIGH mode would wait for the next redstone change that may never come.
            this.powered = serverLevel.hasNeighborSignal(this.worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (this.level instanceof ServerLevel serverLevel) {
            NetworkGraphData existing = serverLevel.getDataStorage().get(NetworkGraphData.TYPE);
            if (existing != null) {
                existing.removeNode(this.worldPosition);
            }
        }
    }

    /** A neighbour's signal changed; a rise is recorded as a pulse (§4.7). */
    public void onSignalChanged(boolean nowPowered) {
        if (nowPowered == this.powered) {
            return;
        }
        this.powered = nowPowered;
        if (nowPowered) {
            this.pulsePending = true;
        }
        this.setChanged();
    }

    // -------------------------------------------------------------- operation

    /**
     * One operation, or nothing at all.
     *
     * @return true when items moved, which is what the caller reports as work done
     */
    public boolean run(ServerLevel level, NetworkGraphData data, long gameTime) {
        if (!NodeMath.intervalElapsed(this.lastRun, gameTime, VSConfig.SERVER.nodeInterval.get())) {
            return false;
        }
        this.lastRun = gameTime;

        NodeSettings current = this.settings;
        if (!current.redstone().allows(this.powered, this.pulsePending)) {
            return false;
        }
        // One attempt per rising edge, spent whether or not there turned out to be anything to move: a pulse
        // that survived a failed attempt would fire later, against a world the player was no longer looking at.
        if (current.redstone().consumesPulse()) {
            this.pulsePending = false;
            this.setChanged();
        }

        if (!this.role.canActOn(current.filter())) {
            return false;
        }

        int network = data.networkAt(this.worldPosition);
        if (data.statusOf(network) != NetworkStatus.ACTIVE) {
            return false;
        }

        Direction facing = this.getBlockState().getValue(AutomationNodeBlock.FACING);
        BlockPos target = this.worldPosition.relative(facing);
        // §3.3 — never force-load. A node whose container is out in an unloaded chunk simply does nothing.
        if (!level.isLoaded(target)) {
            return false;
        }

        // §4.7 — which face of the container to reach through. AUTO is the geometric opposite, which is what
        // every node did before the setting existed; the other three exist because vanilla maps a furnace's
        // three slots onto three faces, so a Stock Node beside a furnace could only ever reach its fuel slot.
        // See TargetFace.
        ResourceHandler<ItemResource> container =
                level.getCapability(Capabilities.Item.BLOCK, target, faceOf(current.targetFace(), facing));
        if (container == null) {
            return false;
        }

        int batch = VSConfig.SERVER.nodeBatch.get();
        return switch (this.role) {
            case IMPORT -> this.runImport(level, data, network, container, current, batch);
            case EXPORT -> this.runExport(level, data, network, container, current, batch, gameTime);
            case STOCK -> this.runStock(level, data, network, container, current, batch);
        };
    }

    /**
     * The side of the container to ask, given the setting and the way the node points.
     *
     * <p>{@link TargetFace#SIDE} keeps using the node's own facing rather than picking an arbitrary compass
     * direction, because on a furnace every horizontal face is the fuel slot and using the real one means a
     * container that <em>does</em> distinguish its sides still gets the truthful answer.
     */
    private static Direction faceOf(vstorage.settings.TargetFace face, Direction facing) {
        return switch (face) {
            case AUTO -> facing.getOpposite();
            case TOP -> Direction.UP;
            case SIDE -> facing.getAxis().isHorizontal() ? facing.getOpposite() : Direction.NORTH;
            case BOTTOM -> Direction.DOWN;
        };
    }

    /**
     * Container to network (§4.7).
     *
     * <p>Walks the container's slots from the cursor and takes the first accepted resource that the network will
     * actually have. Every slot is tried before giving up, because a node that stalled on the one empty slot it
     * happened to land on would look broken for no reason.
     */
    private boolean runImport(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            ResourceHandler<ItemResource> container,
            NodeSettings current,
            int batch) {
        ItemFilter filter = current.filter();
        int size = container.size();
        for (int offset = 0; offset < size; offset++) {
            int index = NodeMath.candidate(this.cursor, size, offset);
            ItemResource resource = container.getResource(index);
            if (resource.isEmpty() || !filter.accepts(resource)) {
                continue;
            }

            int available = probeExtract(container, index, resource, batch);
            if (available <= 0) {
                continue;
            }
            int fits = NetworkRouter.insert(level, data, network, resource, available, true).moved();
            if (fits <= 0) {
                continue;
            }

            int taken = commitExtract(container, index, resource, fits);
            if (taken <= 0) {
                continue;
            }

            NetworkRouter.Result result = NetworkRouter.insert(level, data, network, resource, taken, false);
            int consumed = result.moved() + result.voided();
            if (consumed < taken) {
                this.giveBack(level, container, resource, taken - consumed);
            }

            this.cursor = NodeMath.advance(index, size, current.roundRobin());
            this.setChanged();
            return consumed > 0;
        }
        return false;
    }

    /** Network to container (§4.7), for every resource the filter accepts. */
    private boolean runExport(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            ResourceHandler<ItemResource> container,
            NodeSettings current,
            int batch,
            long gameTime) {
        List<ItemResource> targets = this.exportTargets(data, network, current, gameTime);
        return this.push(level, data, network, container, current, targets, batch, false);
    }

    /**
     * "Keep this many of these here" (§4.7).
     *
     * <p>A floor, not a level: a container holding more than the target is never drained back, because a Stock
     * Node exists so a machine does not run dry and taking items back out again would fight whatever put them
     * there.
     *
     * <p>Only the filter's explicit item entries are read, and its whitelist/blacklist mode is not consulted at
     * all — a stock list is a list of things to keep, and {@code #logs} does not name an item to keep 64 of.
     */
    private boolean runStock(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            ResourceHandler<ItemResource> container,
            NodeSettings current,
            int batch) {
        // §4.7 — each row holds to its own amount, falling back to the node's single one. See
        // NodeSettings#stockFor for why the promise changed.
        return this.push(level, data, network, container, current, current.filter().items(), batch, true);
    }

    /**
     * The shared half of Export and Stock: pick a target, ask both ends how much they can manage, move that.
     *
     * @param stock whether this is a Stock Node, which holds each row to its own amount (§4.7), rather than an
     *              Export Node, which pushes as much as the container will take. That is the only difference
     *              between the two roles.
     */
    private boolean push(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            ResourceHandler<ItemResource> container,
            NodeSettings current,
            List<ItemResource> targets,
            int batch,
            boolean stock) {
        int size = targets.size();
        for (int offset = 0; offset < size; offset++) {
            int index = NodeMath.candidate(this.cursor, size, offset);
            ItemResource resource = targets.get(index);
            if (resource.isEmpty()) {
                continue;
            }

            int wanted = batch;
            // Per row, because a Stock Node's rows may each want a different amount. Read inside the loop for
            // that reason: hoisting it out is what made "keep 64 of everything" the only sentence it could say.
            int stockTarget = stock ? current.stockFor(index) : Integer.MAX_VALUE;
            if (stock) {
                wanted = NodeMath.shortfall(countIn(container, resource), stockTarget, batch);
                if (wanted <= 0) {
                    continue;
                }
            }

            int room = probeInsert(container, resource, wanted);
            if (room <= 0) {
                continue;
            }

            // Automation always respects the item reserve (§5.3): the confirmation that can override it is a
            // player's, and there is nobody here to give it.
            int available = NetworkRouter.extract(
                            level, data, network, resource, room, this.worldPosition.asLong(), true, true)
                    .moved();
            if (available <= 0) {
                continue;
            }

            int taken = NetworkRouter.extract(
                            level, data, network, resource, available, this.worldPosition.asLong(), true, false)
                    .moved();
            if (taken <= 0) {
                continue;
            }

            int placed = commitInsert(container, resource, taken);
            if (placed < taken) {
                int leftover = taken - placed;
                NetworkRouter.Result back = NetworkRouter.insert(level, data, network, resource, leftover, false);
                int returned = back.moved() + back.voided();
                if (returned < leftover) {
                    drop(level, this.worldPosition, resource, leftover - returned);
                }
            }

            this.cursor = NodeMath.advance(index, size, current.roundRobin());
            this.setChanged();
            return placed > 0;
        }
        return false;
    }

    /**
     * What an Export Node should try to push.
     *
     * <p>A whitelist of concrete items is the whole answer and costs nothing to produce. Anything else — a
     * {@code #tag}, an {@code @mod}, or a blacklist, where the interesting items are by definition the ones
     * <em>not</em> listed — has to be answered against what the network actually holds, which is the one read
     * §10 does not want happening per operation. So it is resolved at most once per
     * {@code automation.nodeResolveInterval} and reused in between: an export line that picks up a newly
     * discovered wood type a few seconds late is fine, and a network-wide read every eight ticks is not.
     */
    private List<ItemResource> exportTargets(
            NetworkGraphData data, int network, NodeSettings current, long gameTime) {
        ItemFilter filter = current.filter();
        boolean needsNetworkScan = filter.mode() == ItemFilter.Mode.BLACKLIST
                || !filter.tags().isEmpty()
                || !filter.mods().isEmpty();
        if (!needsNetworkScan) {
            return filter.items();
        }

        if (this.resolved != null
                && filter.equals(this.resolvedFor)
                && !NodeMath.intervalElapsed(
                        this.resolvedAt, gameTime, VSConfig.SERVER.nodeResolveInterval.get())) {
            return this.resolved;
        }

        List<ItemResource> list = new ArrayList<>();
        if (filter.mode() == ItemFilter.Mode.WHITELIST) {
            list.addAll(filter.items());
        }
        Object2LongMap<ItemResource> aggregate = data.index().aggregate(data.wiring().linksIn(network));
        for (ItemResource resource : aggregate.keySet()) {
            if (filter.accepts(resource) && !list.contains(resource)) {
                list.add(resource);
            }
        }

        this.resolved = List.copyOf(list);
        this.resolvedFor = filter;
        this.resolvedAt = gameTime;
        return this.resolved;
    }

    // --------------------------------------------------------------- transfers
    // Four one-line wrappers rather than transactions written out at each call site: the probe/commit pairing is
    // the thing that must not be got wrong, and it is much easier to see that it is right when each half is
    // named.

    private static int probeExtract(
            ResourceHandler<ItemResource> handler, int index, ItemResource resource, int amount) {
        try (Transaction probe = Transaction.openRoot()) {
            return handler.extract(index, resource, amount, probe);
        }
    }

    private static int commitExtract(
            ResourceHandler<ItemResource> handler, int index, ItemResource resource, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            int moved = handler.extract(index, resource, amount, transaction);
            if (moved > 0) {
                transaction.commit();
            }
            return moved;
        }
    }

    private static int probeInsert(ResourceHandler<ItemResource> handler, ItemResource resource, int amount) {
        try (Transaction probe = Transaction.openRoot()) {
            return handler.insert(resource, amount, probe);
        }
    }

    private static int commitInsert(ResourceHandler<ItemResource> handler, ItemResource resource, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            int moved = handler.insert(resource, amount, transaction);
            if (moved > 0) {
                transaction.commit();
            }
            return moved;
        }
    }

    /** Puts back what the network refused, and drops on the floor only if even that fails. */
    private void giveBack(
            ServerLevel level, ResourceHandler<ItemResource> container, ItemResource resource, int amount) {
        int returned = commitInsert(container, resource, amount);
        if (returned < amount) {
            drop(level, this.worldPosition, resource, amount - returned);
        }
    }

    /**
     * The last resort, and the reason there is no code path here that deletes an item.
     *
     * <p>Reachable only if a container refuses what it gave up a moment ago — a mod's handler changing its mind
     * inside one tick. Dropping is ugly; losing the items would be a bug report nobody could ever explain.
     */
    private static void drop(ServerLevel level, BlockPos pos, ItemResource resource, int amount) {
        int remaining = amount;
        while (remaining > 0) {
            int stack = Math.min(remaining, resource.getMaxStackSize());
            Containers.dropItemStack(
                    level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, resource.toStack(stack));
            remaining -= stack;
        }
    }

    /** How much of one resource a container currently holds, for the Stock Node's target. */
    private static long countIn(ResourceHandler<ItemResource> handler, ItemResource resource) {
        long total = 0;
        for (int index = 0; index < handler.size(); index++) {
            if (resource.equals(handler.getResource(index))) {
                total += handler.getAmountAsLong(index);
            }
        }
        return total;
    }

    // ------------------------------------------------------------------- menu

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.vstorage." + this.role.blockName());
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new NodeMenu(containerId, inventory, this.getBlockPos(), this.role, this.settings);
    }

    // ------------------------------------------------------------ persistence

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("settings", NodeSettings.CODEC, this.settings);
        output.putInt("cursor", this.cursor);
        output.putBoolean("powered", this.powered);
        output.putBoolean("pulse_pending", this.pulsePending);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.settings = input.read("settings", NodeSettings.CODEC).orElse(NodeSettings.DEFAULT);
        this.cursor = input.getIntOr("cursor", 0);
        this.powered = input.getBooleanOr("powered", false);
        this.pulsePending = input.getBooleanOr("pulse_pending", false);
    }
}
