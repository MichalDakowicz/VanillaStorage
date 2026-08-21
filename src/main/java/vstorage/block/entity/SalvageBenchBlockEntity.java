package vstorage.block.entity;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.automation.NodeMath;
import vstorage.automation.TickingNode;
import vstorage.config.VSConfig;
import vstorage.menu.SalvageMenu;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.registry.VSBlockEntities;
import vstorage.salvage.SalvageExecutor;
import vstorage.salvage.SalvageResolver;
import vstorage.settings.ItemFilter;
import vstorage.settings.SalvageSettings;

/**
 * A Salvage Bench's automation setup, and its one operation (OVERVIEW §4.14).
 *
 * <p><b>The bench holds no items.</b> Manual salvage is a queue on the open menu, and a queue is a list of things
 * the network still has — nothing moves until the button is pressed. So there is no inventory to drop when the
 * block breaks and no way to hide a stack inside a bench by logging out, which is the same choice the Crafting
 * Terminal makes about its grid (§4.5).
 *
 * <p><b>It is not a ticker</b>, and with automation off it is not even in the tick set: {@link #onLoad} joins the
 * node list only when the block's own switch is on and the server allows automation at all. A world full of
 * benches used by hand costs the tick loop nothing.
 */
public class SalvageBenchBlockEntity extends BlockEntity implements MenuProvider, TickingNode {
    private SalvageSettings settings = SalvageSettings.DEFAULT;

    /** Whether this block is currently in the level's node set, so joining and leaving stay balanced. */
    private boolean registered;

    /** The last signal state seen, so a change can be recognised as a rising edge rather than as a level. */
    private boolean powered;

    /** A rising edge that has arrived and not yet been spent. Only {@code PULSE} reads it. */
    private boolean pulsePending;

    /** Game time of the last attempted operation. Transient, like a node's. */
    private long lastRun = Long.MIN_VALUE;

    // What the filter currently matches in the network, and when that was worked out. Same reasoning as an
    // Export Node's target list (§4.7): answering "what does this filter match" costs a network-wide read, and
    // paying that every eight ticks is not something §10 will allow.
    private @Nullable List<ItemResource> resolved;
    private @Nullable ItemFilter resolvedFor;
    private long resolvedAt = Long.MIN_VALUE;

    public SalvageBenchBlockEntity(BlockPos pos, BlockState state) {
        super(VSBlockEntities.SALVAGE_BENCH.get(), pos, state);
    }

    public SalvageSettings settings() {
        return this.settings;
    }

    /** Applies an edited automation setup, and joins or leaves the tick set to match. */
    public void setSettings(SalvageSettings settings) {
        this.settings = settings;
        this.resolved = null;
        this.resolvedFor = null;
        this.syncRegistration();
        this.setChanged();
    }

    // ------------------------------------------------------------- lifecycle

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            // Sampled once, so a bench loaded into an already-powered position knows it is powered. Without it,
            // HIGH mode would wait for a redstone change that may never come.
            this.powered = serverLevel.hasNeighborSignal(this.worldPosition);
            this.syncRegistration();
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (this.registered && this.level instanceof ServerLevel serverLevel) {
            NetworkGraphData existing = serverLevel.getDataStorage().get(NetworkGraphData.TYPE);
            if (existing != null) {
                existing.removeNode(this.worldPosition);
            }
            this.registered = false;
        }
    }

    /**
     * Joins or leaves the level's node set to match the settings.
     *
     * <p>A bench whose automation is off is not in the set at all, rather than being in it and returning false.
     * The difference is what keeps "the mod costs nothing when nothing is happening" true for a feature that is
     * off by default: a hundred hand-used benches are a hundred entries the tick pass never walks.
     */
    private void syncRegistration() {
        if (!(this.level instanceof ServerLevel serverLevel)) {
            return;
        }
        boolean wanted = this.settings.armed() && VSConfig.SERVER.salvageAutomation.get();
        if (wanted == this.registered) {
            return;
        }
        NetworkGraphData data = NetworkGraphData.get(serverLevel);
        if (wanted) {
            data.addNode(this.worldPosition);
        } else {
            data.removeNode(this.worldPosition);
        }
        this.registered = wanted;
    }

    /** A neighbour's signal changed; a rise is recorded as a pulse (§4.7's rule, reused). */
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
     * One automated salvage, or nothing at all (§4.14).
     *
     * <p>Every gate in §4.14's "optional and paranoid" list is here or in {@link SalvageResolver}, and they are
     * checked in order of cost: the config switch, the block's switch, the interval, redstone, the filter, the
     * network. The refusals that no filter may override — enchanted, renamed, trimmed, undamaged, tagged, above
     * the threshold — belong to the resolver, because the manual path has to agree with them about everything
     * except the ones a player is allowed to decide.
     */
    @Override
    public boolean run(ServerLevel level, NetworkGraphData data, long gameTime) {
        if (!VSConfig.SERVER.salvageAutomation.get()) {
            // The server changed its mind since this bench joined the set. Leaving now rather than returning
            // false every tick keeps the set honest.
            this.syncRegistration();
            return false;
        }
        if (!NodeMath.intervalElapsed(this.lastRun, gameTime, VSConfig.SERVER.nodeInterval.get())) {
            return false;
        }
        this.lastRun = gameTime;

        SalvageSettings current = this.settings;
        if (!current.armed()) {
            return false;
        }
        if (!current.redstone().allows(this.powered, this.pulsePending)) {
            return false;
        }
        if (current.redstone().consumesPulse()) {
            this.pulsePending = false;
            this.setChanged();
        }

        int network = data.networkAt(this.worldPosition);
        if (data.statusOf(network) != NetworkStatus.ACTIVE) {
            return false;
        }

        for (ItemResource resource : this.targets(data, network, current, gameTime)) {
            SalvageExecutor.Result result = SalvageExecutor.run(
                    level,
                    data,
                    network,
                    this.worldPosition,
                    resource,
                    1,
                    SalvageResolver.Mode.SALVAGE,
                    true,
                    null);
            if (result.didSomething()) {
                return true;
            }
        }
        return false;
    }

    /**
     * What the filter currently matches in the network, cached.
     *
     * <p>Unlike an Export Node this always needs the network read, whatever the filter says: a whitelist of
     * concrete items is a list of item <em>types</em>, and a damaged iron pickaxe and a fresh one are different
     * resources — the bench needs the damaged one specifically. So the aggregate is walked and filtered, at most
     * once per {@code automation.nodeResolveInterval}.
     *
     * <p>Sorted by remaining durability, worst first. §4.14's screen sorts that way by default and the automated
     * pass should agree with it: the most worn item is the one a player would have picked.
     */
    private List<ItemResource> targets(
            NetworkGraphData data, int network, SalvageSettings current, long gameTime) {
        ItemFilter filter = current.filter();
        if (this.resolved != null
                && filter.equals(this.resolvedFor)
                && !NodeMath.intervalElapsed(
                        this.resolvedAt, gameTime, VSConfig.SERVER.nodeResolveInterval.get())) {
            return this.resolved;
        }

        List<ItemResource> matches = new ArrayList<>();
        Object2LongMap<ItemResource> aggregate = data.index().aggregate(data.wiring().linksIn(network));
        for (ItemResource resource : aggregate.keySet()) {
            if (filter.accepts(resource)) {
                matches.add(resource);
            }
        }
        matches.sort(java.util.Comparator.comparingInt(
                resource -> SalvageResolver.durabilityPercent(resource.toStack(1))));

        this.resolved = List.copyOf(matches);
        this.resolvedFor = filter;
        this.resolvedAt = gameTime;
        return this.resolved;
    }

    // ------------------------------------------------------------------- menu

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.vstorage.salvage_bench");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new SalvageMenu(containerId, inventory, this.getBlockPos(), this.settings);
    }

    // ------------------------------------------------------------ persistence

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("settings", SalvageSettings.CODEC, this.settings);
        output.putBoolean("powered", this.powered);
        output.putBoolean("pulse_pending", this.pulsePending);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.settings = input.read("settings", SalvageSettings.CODEC).orElse(SalvageSettings.DEFAULT);
        this.powered = input.getBooleanOr("powered", false);
        this.pulsePending = input.getBooleanOr("pulse_pending", false);
    }
}
