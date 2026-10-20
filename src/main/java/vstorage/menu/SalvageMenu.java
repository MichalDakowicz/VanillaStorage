package vstorage.menu;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.SalvageBenchBlockEntity;
import vstorage.config.VSConfig;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.SalvageActionPayload;
import vstorage.network.payload.SalvageSyncPayload;
import vstorage.registry.VSMenus;
import vstorage.routing.NetworkRouter;
import vstorage.salvage.SalvageExecutor;
import vstorage.salvage.SalvageGrindstone;
import vstorage.salvage.SalvageOutcome;
import vstorage.salvage.SalvageRefusal;
import vstorage.salvage.SalvageResolver;
import vstorage.salvage.SalvageYield;
import vstorage.settings.ItemFilter;
import vstorage.settings.SalvageSettings;
import vstorage.settings.TerminalGeometry;

/**
 * The Salvage Bench's three panes, server side (OVERVIEW §4.14, §4.15).
 *
 * <p><b>The queue lives here, on the server.</b> That is the whole security design of this screen: the client can
 * ask for a row to be added or removed, and it can ask for the queue to be run, but it cannot describe the queue
 * and it cannot describe a yield. Every row is re-resolved against the world on every resend, so a queue that was
 * valid when it was built and is not any more says so before the button is pressed rather than after.
 *
 * <p><b>It also dies with the screen.</b> Nothing is consumed until {@link SalvageActionPayload.Action#COMMIT},
 * so a queue that is forgotten on close has cost nothing — which is exactly what §4.14 means by "nothing in this
 * flow has a default that destroys an item you did not click".
 *
 * <p>Its own inventory is empty. The player's is here because clicking your own items is how a candidate is
 * queued and how an automation filter is written — the same vocabulary the Hub and Node screens use (§6, §4.7).
 */
public class SalvageMenu extends AbstractNetworkMenu {
    /**
     * The bench's geometry, in one block, because round 4 found two independent collisions in it.
     *
     * <p>The old numbers put the tab strip at y 18..32 and computed each pane's header as
     * {@code PANES_TOP - 10} — which is 26, inside the tabs. The report read "the candidates count overlays the
     * salvage uncraft auto row". The lesson is not "be careful with the constants": it is that a header's
     * position must be <em>derived</em> from the strip above it rather than guessed backwards from the thing
     * below it, so the two cannot be edited apart. Everything here is now defined top-down, each value from the
     * one before it, and the screen never adds a magic offset of its own.
     *
     * <p>It is also wider and taller than it was. §4.14's rows carry an item, a name, a count, where it came
     * from and a durability bar; ninety-six pixels could not hold that, which is why the old screen simply did
     * not draw the name at all ("item names are nonexistent"). Six rows of twenty pixels in a 124-wide pane can.
     */
    public static final int IMAGE_WIDTH = 362;

    public static final int PANES_LEFT = 8;

    /** The tab strip. Its bottom edge <em>is</em> the top of the panes, so the selected tab merges into them. */
    public static final int TAB_TOP = 17;

    public static final int TAB_HEIGHT = 15;

    public static final int TAB_WIDTH = 68;

    public static final int PANES_TOP = TAB_TOP + TAB_HEIGHT;

    /** The band between the tab strip and the lists, which is where a pane header goes. */
    public static final int HEADER_HEIGHT = 13;

    public static final int LIST_TOP = PANES_TOP + HEADER_HEIGHT;

    /** One row: an item cell, its name, and a second line for the count and the durability bar. */
    public static final int ROW_HEIGHT = 20;

    public static final int VISIBLE_ROWS = 6;

    public static final int LIST_HEIGHT = ROW_HEIGHT * VISIBLE_ROWS;

    public static final int BUTTON_TOP = LIST_TOP + LIST_HEIGHT + 5;

    public static final int BUTTON_HEIGHT = 18;

    /** Retained under its old name because the Automation tab is one tall inset over the same band. */
    public static final int PANES_HEIGHT = HEADER_HEIGHT + LIST_HEIGHT;

    public static final int PANE_GAP = 6;

    /** The candidates and queue panes. Wide enough for an item name, which is the point of the resize. */
    public static final int PANE_WIDTH = 124;

    /** Whatever is left: the outcome pane is counts, so it needs the least. */
    public static final int OUTCOME_WIDTH =
            IMAGE_WIDTH - 2 * PANES_LEFT - 2 * (PANE_WIDTH + PANE_GAP);

    public static final int INVENTORY_TOP = BUTTON_TOP + BUTTON_HEIGHT + 12;

    public static final int IMAGE_HEIGHT = INVENTORY_TOP + 76 + 7;

    /** Centred, because a 162-pixel inventory pinned left of a 362-pixel panel reads as a layout bug. */
    private static final int INVENTORY_LEFT = (IMAGE_WIDTH - 162) / 2 + TerminalGeometry.SLOT_INSET;

    /** How often the panes are refreshed while open. Fast enough to feel live, rare enough to be free. */
    private static final int RESEND_INTERVAL = 20;

    /**
     * The most candidates the left pane is sent.
     *
     * <p>A network can hold thousands of distinct damaged resources — a mob farm feeding a chest wall will get
     * there — and a packet listing all of them every second would be the most expensive thing in the mod. The
     * list is sorted worst-first before it is cut, which is the order §4.14 asks for anyway, so the cut takes the
     * rows a player was least likely to want.
     */
    private static final int MAX_CANDIDATES = 120;

    /** The most items one commit may consume, so one click cannot be an unbounded loop inside a packet handler. */
    private static final int MAX_COMMIT = 256;

    /** One picked row: what, and how many. The yield is derived, never stored. */
    private record QueueRow(ItemResource resource, int count) {}

    private SalvageResolver.Mode mode = SalvageResolver.Mode.SALVAGE;

    /** True while the Automation tab is open. Not a {@link SalvageResolver.Mode}: it queues nothing. */
    private boolean automationTab;

    /** Refreshed by user actions; periodic preview only validates this station, without a network walk. */
    private SalvageGrindstone.@Nullable Station grindstone;

    private final List<QueueRow> queue = new ArrayList<>();

    /** The client's copy, and on the server the last value sent. Authored on the block entity. */
    private SalvageSettings settings;

    /** The last sync the client received, so the screen has something to draw before the first resend. */
    private SalvageSyncPayload view;
    private vstorage.network.payload.SalvageAutomationPayload automationView =
            vstorage.network.payload.SalvageAutomationPayload.empty(0);

    private long lastSignature = Long.MIN_VALUE;
    private int ticksSinceSend = RESEND_INTERVAL;

    public SalvageMenu(int containerId, Inventory inventory, BlockPos pos, SalvageSettings settings) {
        super(VSMenus.SALVAGE.get(), containerId, inventory, pos, INVENTORY_LEFT, INVENTORY_TOP);
        this.settings = settings;
        this.view = new SalvageSyncPayload(
                containerId,
                SalvageResolver.Mode.SALVAGE,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                settings,
                false);
    }

    public SalvageMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(
                containerId,
                inventory,
                buffer.readBlockPos(),
                SalvageSettings.STREAM_CODEC.decode(buffer));
    }

    // -------------------------------------------------------------- client API

    /** Everything the screen draws, as the server last described it. */
    public SalvageSyncPayload view() {
        return this.view;
    }

    public SalvageResolver.Mode mode() {
        return this.automationTab ? this.mode : this.view.mode();
    }

    /** Whether the Automation tab is the one showing. Client-side view state; the server tracks its own. */
    public boolean automationTab() {
        return this.automationTab;
    }

    public void setAutomationTab(boolean automation) {
        this.automationTab = automation;
    }

    public SalvageSettings settings() {
        return this.view.settings();
    }

    public void applySync(SalvageSyncPayload payload) {
        this.view = payload;
        this.settings = payload.settings();
    }

    public vstorage.network.payload.SalvageAutomationPayload automationView() { return this.automationView; }
    public void applyAutomation(vstorage.network.payload.SalvageAutomationPayload payload) { this.automationView = payload; }

    // -------------------------------------------------------------- server API

    /**
     * One request from the screen.
     *
     * <p>Everything a client could lie about is re-derived: a queue edit is clamped to what the network and the
     * player actually hold, a threshold is clamped by {@link SalvageSettings}, and a commit acts on the server's
     * queue rather than on anything in the packet. The failure mode throughout is "nothing happens", not a kick:
     * a stale packet from a screen that closed half a tick ago is not an attack.
     */
    public void handle(SalvageActionPayload payload) {
        ServerPlayer player = this.serverPlayer();
        ServerLevel level = this.serverLevel();
        NetworkGraphData data = this.data();
        if (player == null || level == null || data == null || !this.stillValid(player)) {
            return;
        }
        if (!VSConfig.SERVER.salvageEnabled.get()) {
            return;
        }

        this.grindstone = vstorage.salvage.SalvageGrindstone.find(level, data, data.networkAt(this.pos));

        switch (payload.action()) {
            case MODE_SALVAGE -> this.switchMode(SalvageResolver.Mode.SALVAGE, false);
            case MODE_UNCRAFT -> this.switchMode(SalvageResolver.Mode.UNCRAFT, false);
            case MODE_AUTOMATION -> this.switchMode(this.mode, true);
            case QUEUE_ADD -> this.queueAdd(level, data, payload.resource(), payload.amount());
            case QUEUE_REMOVE -> this.queueRemove(payload.resource(), payload.amount());
            case QUEUE_CLEAR -> this.queue.clear();
            case COMMIT -> this.commit(level, data, player);
            case MOVE_CONTENTS -> this.moveContents(level, data, player, payload.resource());
            case TOGGLE_AUTOMATION -> this.editSettings(level, this.settings.withEnabled(!this.settings.enabled()));
            case CYCLE_REDSTONE -> this.editSettings(level, this.settings.withRedstone(this.settings.redstone().next()));
            case TOGGLE_FILTER -> this.toggleFilter(level, payload.resource());
            case CYCLE_FILTER_MODE -> this.editSettings(
                    level,
                    this.settings.withFilter(this.settings
                            .filter()
                            .withMode(this.settings.filter().mode() == ItemFilter.Mode.WHITELIST
                                    ? ItemFilter.Mode.BLACKLIST
                                    : ItemFilter.Mode.WHITELIST)));
            case SET_THRESHOLD -> this.editSettings(level, this.settings.withThreshold(payload.amount()));
            case TOGGLE_GRIND -> this.editSettings(level, this.settings.withGrind(!this.settings.grind()));
            case CLEAR_FILTER -> this.editSettings(level, this.settings.withFilter(
                    ItemFilter.NONE.withMode(this.settings.filter().mode())).withEnabled(false));
            case REFRESH_AUTOMATION -> {}
            case CLAIM_GRINDSTONE_XP -> {
                if (SalvageGrindstone.linked(level, data, data.networkAt(this.pos), this.grindstone)) {
                    var selected = new vstorage.station.StationSession.Open(this.grindstone.link().asLong(),
                            this.grindstone.pos().asLong(), this.pos.asLong(), level.dimension(), false, false, null);
                    vstorage.station.StationSession.withInlineSelection(player, selected, () -> {
                        vstorage.station.StationXp.claim(player);
                        return null;
                    });
                }
            }
        }

        // Answer immediately rather than waiting for the periodic resend: this screen's whole promise is that the
        // numbers in front of you are the numbers the button will act on.
        this.resend(player, level, data);
    }

    /**
     * Switching tabs empties the queue.
     *
     * <p>Not tidiness: a row's yield was computed for one mode, and the same iron pickaxe means "three ingots
     * back" on the Salvage tab and "no chain defined" on the Uncraft tab. Carrying rows across would leave the
     * middle pane showing arithmetic from a question nobody asked any more.
     */
    private void switchMode(SalvageResolver.Mode mode, boolean automation) {
        if (this.mode != mode || this.automationTab != automation) {
            this.queue.clear();
        }
        this.mode = mode;
        this.automationTab = automation;
    }

    /** Adds to a row, or starts one, bounded by what actually exists. */
    private void queueAdd(ServerLevel level, NetworkGraphData data, ItemResource resource, int amount) {
        if (resource.isEmpty() || amount <= 0) {
            return;
        }
        int available = this.available(level, data, resource);
        if (available <= 0) {
            return;
        }

        for (int index = 0; index < this.queue.size(); index++) {
            QueueRow row = this.queue.get(index);
            if (row.resource().equals(resource)) {
                this.queue.set(index, new QueueRow(resource, Math.min(available, row.count() + amount)));
                return;
            }
        }
        this.queue.add(new QueueRow(resource, Math.min(available, amount)));
    }

    private void queueRemove(ItemResource resource, int amount) {
        for (int index = 0; index < this.queue.size(); index++) {
            QueueRow row = this.queue.get(index);
            if (!row.resource().equals(resource)) {
                continue;
            }
            int left = row.count() - Math.max(1, amount);
            if (left <= 0) {
                this.queue.remove(index);
            } else {
                this.queue.set(index, new QueueRow(resource, left));
            }
            return;
        }
    }

    /**
     * §4.14's one confirmed, consuming action.
     *
     * <p>Rows are run in order and each is re-resolved by {@link SalvageExecutor}, so a row that has become
     * invalid since it was queued is skipped rather than forced. The queue is emptied afterwards whether or not
     * everything worked: leaving half-run rows behind would invite a second click that meant something different
     * from the first.
     */
    private void commit(ServerLevel level, NetworkGraphData data, ServerPlayer player) {
        if (this.automationTab || this.queue.isEmpty()) {
            return;
        }
        int network = data.networkAt(this.pos);
        int budget = MAX_COMMIT;
        for (QueueRow row : this.queue) {
            if (budget <= 0) {
                break;
            }
            int count = Math.min(row.count(), budget);
            budget -= SalvageExecutor.run(
                            level,
                            data,
                            network,
                            this.pos,
                            row.resource(),
                            count,
                            this.mode,
                            false,
                            player)
                    .consumed();
        }
        this.queue.clear();
    }

    /**
     * "Move contents to network" (§4.15).
     *
     * <p>The button in the warning, not a menu item somewhere else. It takes the container out of the network,
     * empties it into the network, and puts the emptied container back — so the player's next click on the same
     * row finds an item the bench will accept. A container the network will not take back is handed to the
     * player rather than dropped, because this is a button someone is standing at.
     */
    private void moveContents(
            ServerLevel level, NetworkGraphData data, ServerPlayer player, ItemResource resource) {
        if (resource.isEmpty()) {
            return;
        }
        ItemContainerContents contents = resource.getComponents().get(DataComponents.CONTAINER);
        if (contents == null) {
            return;
        }

        int network = data.networkAt(this.pos);
        if (data.statusOf(network) != NetworkStatus.ACTIVE) {
            return;
        }
        if (NetworkRouter.extract(level, data, network, resource, 1, this.pos.asLong(), true, false).moved() <= 0) {
            return;
        }

        // The emptied container first, so that a network with exactly one slot free does not end up holding the
        // contents and dropping the backpack.
        ItemStack emptied = resource.toStack(1);
        emptied.remove(DataComponents.CONTAINER);
        this.deliver(level, data, network, player, ItemResource.of(emptied), 1);
        for (net.minecraft.world.item.ItemStackTemplate held : contents.nonEmptyItems()) {
            this.deliver(level, data, network, player, ItemResource.of(held.create()), held.count());
        }
    }

    private void deliver(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            ServerPlayer player,
            ItemResource resource,
            int amount) {
        NetworkRouter.Result result = NetworkRouter.insert(level, data, network, resource, amount, false);
        int left = amount - result.moved() - result.voided();
        while (left > 0) {
            int size = Math.min(left, resource.getMaxStackSize());
            ItemStack stack = resource.toStack(size);
            player.getInventory().add(stack);
            if (stack.getCount() == size) {
                player.drop(stack, false);
                return;
            }
            left -= size - stack.getCount();
        }
    }

    private void toggleFilter(ServerLevel level, ItemResource resource) {
        if (resource.isEmpty()) {
            return;
        }
        // Toggled by item type, not by resource: an automation filter that only matched the exact damage value
        // of the sword you clicked would match nothing five minutes later.
        ItemStack plain = new ItemStack(resource.getItem());
        this.editSettings(level, this.settings.withFilter(this.settings.filter().toggleItem(ItemResource.of(plain))));
    }

    private void editSettings(ServerLevel level, SalvageSettings settings) {
        if (!(level.getBlockEntity(this.pos) instanceof SalvageBenchBlockEntity bench)) {
            return;
        }
        bench.setSettings(settings);
        this.settings = bench.settings();
    }

    // ------------------------------------------------------------------ resend

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();

        ServerPlayer player = this.serverPlayer();
        ServerLevel level = this.serverLevel();
        NetworkGraphData data = this.data();
        if (player == null || level == null || data == null) {
            return;
        }

        // The index version covers "something moved"; the queue size covers the player's own edits between
        // resends. Neither changing means the panes are already correct, and a resend would be a packet a second
        // saying nothing.
        long signature = data.index().version() * 31 + this.queue.size();
        if (signature == this.lastSignature && ++this.ticksSinceSend < RESEND_INTERVAL) {
            return;
        }
        this.lastSignature = signature;
        this.ticksSinceSend = 0;
        this.resend(player, level, data);
    }

    private void resend(ServerPlayer player, ServerLevel level, NetworkGraphData data) {
        PacketDistributor.sendToPlayer(player, this.buildSync(level, data));
        if (this.automationTab && level.getBlockEntity(this.pos) instanceof SalvageBenchBlockEntity bench)
            PacketDistributor.sendToPlayer(player, bench.preview(this.containerId, level, data,
                    data.networkAt(this.pos), this.grindstone));
    }

    private SalvageSyncPayload buildSync(ServerLevel level, NetworkGraphData data) {
        int network = data.networkAt(this.pos);
        boolean offline = data.statusOf(network) != NetworkStatus.ACTIVE;

        List<SalvageSyncPayload.Candidate> candidates = this.candidates(level, data, network);
        List<SalvageSyncPayload.Row> rows = new ArrayList<>(this.queue.size());
        List<SalvageYield> totals = new ArrayList<>();
        Map<SalvageRefusal, Integer> warnings = new EnumMap<>(SalvageRefusal.class);

        for (QueueRow row : this.queue) {
            var prepared = vstorage.salvage.SalvageGrindstone.prepare(level, row.resource().toStack(1),
                    this.mode, (ServerPlayer) this.player, this.grindstone);
            SalvageOutcome outcome = prepared.outcome();
            rows.add(new SalvageSyncPayload.Row(row.resource(), row.count(), outcome));
            if (outcome.allowed()) {
                if (prepared.grinds())
                    warnings.merge(SalvageRefusal.ENCHANTMENTS_WILL_BE_REMOVED, row.count(), Integer::sum);
                if (this.mode == SalvageResolver.Mode.UNCRAFT
                        && vstorage.compat.sophisticated.SophisticatedSupport.backpackHasContents(row.resource().toStack(1)))
                    warnings.merge(SalvageRefusal.CONTENTS_WILL_BE_EMPTIED, row.count(), Integer::sum);
                for (int done = 0; done < row.count(); done++) {
                    SalvageResolver.accumulate(totals, outcome);
                }
            } else {
                warnings.merge(outcome.refusal(), row.count(), Integer::sum);
            }
        }

        List<SalvageSyncPayload.Warning> warningList = new ArrayList<>(warnings.size());
        Integer grinding = warnings.remove(SalvageRefusal.ENCHANTMENTS_WILL_BE_REMOVED);
        if (grinding != null) warningList.add(new SalvageSyncPayload.Warning(
                SalvageRefusal.ENCHANTMENTS_WILL_BE_REMOVED, grinding));
        warnings.forEach((refusal, count) -> warningList.add(new SalvageSyncPayload.Warning(refusal, count)));

        return new SalvageSyncPayload(
                this.containerId,
                this.mode,
                candidates,
                rows,
                totals,
                warningList,
                this.settings,
                offline);
    }

    /**
     * The left pane: everything salvageable, from the network and from the player (§4.14).
     *
     * <p>Sorted by remaining durability, worst first, which is §4.14's default and also the only sort that makes
     * a long list useful — the thing you came to scrap is the thing that is nearly broken. Cut to
     * {@link #MAX_CANDIDATES} <em>after</em> sorting, so the cut loses the rows nobody wanted.
     */
    private List<SalvageSyncPayload.Candidate> candidates(
            ServerLevel level, NetworkGraphData data, int network) {
        List<SalvageSyncPayload.Candidate> candidates = new ArrayList<>();

        if (data.statusOf(network) == NetworkStatus.ACTIVE) {
            Object2LongMap<ItemResource> aggregate = data.index().aggregate(data.wiring().linksIn(network));
            for (Object2LongMap.Entry<ItemResource> entry : aggregate.object2LongEntrySet()) {
                ItemResource resource = entry.getKey();
                ItemStack probe = resource.toStack(1);
                if (!SalvageResolver.candidate(level, probe, this.mode)) {
                    continue;
                }
                candidates.add(new SalvageSyncPayload.Candidate(
                        resource,
                        (int) Math.min(Integer.MAX_VALUE, entry.getLongValue()),
                        SalvageResolver.durabilityPercent(probe),
                        true));
            }
        }

        // The player's own inventory, listed separately rather than merged: "in network / in inventory" is one of
        // §4.14's filters, so the two have to stay tellable apart.
        for (int slot = 0; slot < this.player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = this.player.getInventory().getItem(slot);
            if (stack.isEmpty() || !SalvageResolver.candidate(level, stack, this.mode)) {
                continue;
            }
            ItemResource resource = ItemResource.of(stack);
            int existing = indexOf(candidates, resource, false);
            if (existing >= 0) {
                SalvageSyncPayload.Candidate row = candidates.get(existing);
                candidates.set(
                        existing,
                        new SalvageSyncPayload.Candidate(
                                resource, row.count() + stack.getCount(), row.durabilityPercent(), false));
            } else {
                candidates.add(new SalvageSyncPayload.Candidate(
                        resource, stack.getCount(), SalvageResolver.durabilityPercent(stack), false));
            }
        }

        candidates.sort(Comparator.comparingInt(SalvageSyncPayload.Candidate::durabilityPercent));
        return candidates.size() <= MAX_CANDIDATES ? candidates : candidates.subList(0, MAX_CANDIDATES);
    }

    private static int indexOf(
            List<SalvageSyncPayload.Candidate> candidates, ItemResource resource, boolean fromNetwork) {
        for (int index = 0; index < candidates.size(); index++) {
            SalvageSyncPayload.Candidate candidate = candidates.get(index);
            if (candidate.fromNetwork() == fromNetwork && candidate.resource().equals(resource)) {
                return index;
            }
        }
        return -1;
    }

    /** How many of a resource the queue could possibly draw on: the network's holding plus the player's. */
    private int available(ServerLevel level, NetworkGraphData data, ItemResource resource) {
        long total = 0;
        int network = data.networkAt(this.pos);
        if (data.statusOf(network) == NetworkStatus.ACTIVE) {
            total += data.index().totalOf(data.wiring().linksIn(network), resource);
        }
        for (int slot = 0; slot < this.player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = this.player.getInventory().getItem(slot);
            if (!stack.isEmpty() && resource.matches(stack)) {
                total += stack.getCount();
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    /** No slots of our own, so there is nothing to shift-click into. Queueing is a click, not a move. */
    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        return ItemStack.EMPTY;
    }
}
