package vstorage.menu;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerSynchronizer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.RemoteSlot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.CraftingTerminalBlockEntity;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.CraftPlanPayload;
import vstorage.network.payload.CraftQueryPayload;
import vstorage.network.payload.CraftStartPayload;
import vstorage.network.payload.ReserveWarningPayload;
import vstorage.network.payload.TerminalActionPayload;
import vstorage.network.payload.TerminalSyncPayload;
import vstorage.network.sync.NetworkItemEntry;
import vstorage.network.sync.StationEntry;
import vstorage.block.StorageTerminalBlock;
import vstorage.block.entity.StorageTerminalBlockEntity;
import vstorage.network.payload.TerminalLayoutPayload;
import vstorage.network.payload.KeepListPayload;
import vstorage.network.payload.KeepMarkPayload;
import vstorage.registry.VSAttachments;
import vstorage.registry.VSDataComponents;
import vstorage.registry.VSMenus;
import vstorage.settings.KeepList;
import vstorage.settings.TerminalGeometry;
import vstorage.settings.TerminalLayout;
import vstorage.routing.NetworkRouter;
import vstorage.routing.RoutingParticles;
import vstorage.wireless.WirelessLink;

/**
 * The Storage Terminal's menu (OVERVIEW §7).
 *
 * <p><b>The network is not made of slots.</b> A terminal shows tens of thousands of items and vanilla's slot
 * protocol syncs every slot it owns on every change, so a grid of real {@code Slot}s would be a per-tick cost
 * proportional to the size of the network — the exact failure mode §10 is written against. The grid is drawn
 * from a synced item list instead, and clicking a cell sends an intent
 * ({@link TerminalActionPayload}) rather than moving a slot. The only real slots this menu owns are the
 * player's own inventory, which vanilla is already syncing anyway.
 *
 * <p><b>Deltas, and only while open.</b> {@link #broadcastChanges()} runs once per tick per open screen; it
 * compares the index's change counter first, and does nothing at all when nothing moved. When something did,
 * it sends the difference against what this player was last told, not the whole list.
 */
public class TerminalMenu extends AbstractNetworkMenu {
    // The terminal's geometry lives in TerminalGeometry, which has no Minecraft in it so that rowsThatFit — the
    // inverse of the height arithmetic, and the thing keeping a tall default off the bottom of a small screen —
    // can be unit-tested. These three names stay because thirty-odd call sites draw with them.
    public static final int GRID_LEFT = TerminalGeometry.GRID_LEFT;
    public static final int GRID_TOP = TerminalGeometry.GRID_TOP;
    public static final int CELL = TerminalGeometry.CELL;

    /** The worn slots, top to bottom, in the order a player reads a body (§7). */
    private static final EquipmentSlot[] ARMOUR_SLOTS = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    /**
     * The outline drawn in an empty armour slot.
     *
     * <p>Vanilla's own sprites, taken from {@code InventoryMenu} rather than copied as strings: they are what
     * says which of the five slots is which, so the equipment card needs no header of its own — and a resource
     * pack that restyles the inventory's armour slots restyles these for free.
     */
    private static final java.util.Map<EquipmentSlot, Identifier> EMPTY_ARMOUR_ICONS = java.util.Map.of(
            EquipmentSlot.HEAD, InventoryMenu.EMPTY_ARMOR_SLOT_HELMET,
            EquipmentSlot.CHEST, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
            EquipmentSlot.LEGS, InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS,
            EquipmentSlot.FEET, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS);

    /**
     * The grid this player asked for (§7, §14 2.4).
     *
     * <p>Fixed for the life of the menu, because slot positions are final once built: applying a new size
     * means opening a new menu, which is exactly what a resize does.
     */
    private final TerminalLayout layout;

    /**
     * The 3x3 and its result, or {@code null} on a plain Storage Terminal (§4.5).
     *
     * <p>Nullable rather than a second menu class, for the same reason the Hub screen holds seven tabs: the two
     * screens share the frame, the item list, the delta stream, the search and every action, and the difference
     * is one section of slots. A parallel menu would have been that whole file again for nine slots.
     */
    private final @Nullable NetworkCraftingGrid crafting;
    private final boolean workArea;

    // ------------------------------------------------------------ server state

    /** What this player was last told, so a delta is a difference rather than a guess. */
    private final Object2LongMap<ItemResource> lastSentCounts = new Object2LongOpenHashMap<>();

    private boolean sentKeepList;

    private long lastSyncedVersion = Long.MIN_VALUE;
    private NetworkStatus lastSentStatus;
    private boolean sentInitialSnapshot;

    /** So the diagnostic below is one line per screen rather than one per tick. */
    private boolean loggedFirstSnapshot;

    /** Whether the staggered scanner has been asked to catch up for this screen. See {@link #syncNetwork}. */
    private boolean primedScanner;

    /** The last answer {@link #hasStations} worked out, carried across deltas rather than re-asked. */
    private boolean lastHasStations;

    /** §10 — a client-triggered snapshot is a cost, so it is allowed at most once a second. */
    private static final int RESYNC_COOLDOWN_TICKS = 20;

    /** How often this menu will rebuild a snapshot on request. The first request is always answered. */
    private final vstorage.network.sync.ResyncThrottle resyncThrottle =
            new vstorage.network.sync.ResyncThrottle(RESYNC_COOLDOWN_TICKS);

    // ------------------------------------------------------------ client state

    /** The client's item list, insertion-ordered so an unsorted view is at least stable. */
    private final Object2ObjectMap<ItemResource, NetworkItemEntry> clientEntries =
            new Object2ObjectLinkedOpenHashMap<>();

    private NetworkStatus clientStatus = NetworkStatus.INERT;
    private long clientRevision;

    /**
     * Whether a <em>full</em> snapshot has arrived, which is not the same question as whether anything has.
     *
     * <p>A delta is only meaningful on top of the snapshot it was computed against, so a client holding deltas
     * and no snapshot holds a list that is wrong rather than short. That state is reachable: the first snapshot
     * is dropped, the player then deposits something, and the delta for that one item arrives and populates an
     * otherwise empty grid — "the terminal only shows the items I put in", which is exactly how the third round
     * reported it. Counting deltas as "synced" made the screen stop asking for the list at the moment it most
     * needed to, so the two are tracked apart.
     */
    private boolean clientHasSnapshot;

    /** The keep list as the server last confirmed it, for the lock icons and the three toggles (§7). */
    private KeepList clientKeepList = KeepList.DEFAULT;

    /**
     * A reserve break the server refused and is waiting to be confirmed (§5.3).
     *
     * <p>Held on the menu rather than on the screen so the refusal survives the screen being rebuilt — a
     * resize, a resource reload — and so the payload handler does not have to touch a client-only class.
     */
    private @Nullable ReserveWarningPayload pendingReserveWarning;

    /** Whether this network has an Artisan Bench, i.e. whether the Craft button exists at all (§4.6). */
    private boolean canCraft;

    /**
     * Whether a Tool Link on this network has adopted a workstation, i.e. whether the Workstations button
     * exists at all (§4.10). Adoption, not existence — see {@link #hasStations(ServerLevel, NetworkGraphData,
     * boolean)} on the server side.
     */
    private boolean hasStations;

    /**
     * The station list as the server last answered, or {@code null} when nothing has been asked yet.
     *
     * <p>On the menu rather than on the screen so it survives the screen being rebuilt — a resize, a resource
     * reload — exactly like the plan and the reserve warning.
     */
    private @Nullable List<StationEntry> stations;

    /** Real vanilla workstation menu delegated inside this terminal; terminal remains active menu. */
    private @Nullable AbstractContainerMenu inlineStation;
    private long inlineStationPos = Long.MIN_VALUE;
    private long inlineLinkPos = Long.MIN_VALUE;
    private @Nullable Block inlineBlock;
    private String inlineStationTitle = "";
    private int inlineValidationTicks;

    /** The last plan the server answered with, or null. Held here so it survives the screen being rebuilt. */
    private @Nullable CraftPlanPayload plan;

    /** Kept on the menu because returning from JEI rebuilds the host screen and its planner. */
    public record CraftSelection(ItemResource resource, Identifier recipe) {}

    private @Nullable CraftSelection pendingCraftSelection;

    /**
     * Whether this menu was opened from a Wireless Terminal rather than from a block (§4.11).
     *
     * <p>It changes exactly one thing — what {@link #stillValid} means — and that one thing could not be shared:
     * every other menu in the mod is valid while the player is near the block, and a wireless terminal's whole
     * point is that they are not.
     */
    private final boolean wireless;

    /**
     * The player-inventory index of the Wireless Terminal this screen runs on, or {@code -1} (§4.11).
     *
     * <p><b>That stack cannot leave its slot while the screen is open.</b> {@link #stillValid} re-reads the source
     * every tick, so moving the terminal used to close the screen a tick later — and the moves that got there
     * were worse than the close: shift-click deposits into the network, so the terminal went into the very
     * storage it was the only way into from here, and a number key could swap it into the anvil of an inline
     * workstation page. Refusing the move is the rule a backpack's own slot follows in Sophisticated Backpacks and
     * a wireless terminal's follows in AE2, so it is the one a player already expects.
     *
     * <p>Hotkeys can protect a source elsewhere in inventory, including a backpack containing the upgrade.
     * {@code -1} means there is no vanilla inventory slot to lock: a block terminal, a legacy backpack strip,
     * or a Curios source, whose native equipped-slot ownership is checked by its session instead.
     */
    private int heldTerminalSlot;

    public TerminalMenu(
            int containerId, Inventory inventory, BlockPos pos, TerminalLayout layout, boolean crafting) {
        this(containerId, inventory, pos, layout, crafting, false);
    }

    public TerminalMenu(
            int containerId,
            Inventory inventory,
            BlockPos pos,
            TerminalLayout layout,
            boolean crafting,
            boolean wireless) {
        this(containerId, inventory, pos, layout, crafting, wireless, null);
    }

    /**
     * The full form, which a wireless terminal uses to name the dimension its network is in (§4.11).
     *
     * <p>Only §4.11's Echo Anchor tier ever passes anything but {@code null}: every other way of opening a
     * terminal is standing next to it. See {@code AbstractNetworkMenu.networkLevel} for why the distinction has
     * to exist at all — without it a cross-dimensional terminal reads the graph of the world the player is in
     * and finds nothing there, which is round 4's row 64.
     */
    public TerminalMenu(
            int containerId,
            Inventory inventory,
            BlockPos pos,
            TerminalLayout layout,
            boolean crafting,
            boolean wireless,
            @Nullable ResourceKey<Level> networkDimension) {
        this(containerId, inventory, pos, layout, crafting, wireless, networkDimension, crafting);
    }

    public TerminalMenu(
            int containerId, Inventory inventory, BlockPos pos, TerminalLayout layout,
            boolean crafting, boolean wireless, @Nullable ResourceKey<Level> networkDimension,
            boolean workArea) {
        super(
                VSMenus.TERMINAL.get(),
                containerId,
                inventory,
                pos,
                TerminalGeometry.inventoryLeft(layout.columns()),
                inventoryTopFor(layout, workArea),
                networkDimension);
        this.wireless = wireless;
        this.layout = layout;
        this.workArea = workArea;
        this.heldTerminalSlot = wireless ? vstorage.item.WirelessTerminalItem.heldSlot(inventory.player) : -1;
        this.lockHeldTerminalSlot();
        // §7 — the worn gear, in a card of its own beside the pack. Added before the crafting grid, because the
        // grid captures its own slot indices from menu.slots.size() as it is built and everything after it
        // would shift if these arrived later.
        this.addEquipmentSlots(inventory, layout, workArea);
        // §4.5 — the Crafting Terminal is this terminal with a 3x3 under it, so it is a section of this menu
        // rather than a second one. The grid's slots are added after the player's, which is what makes the
        // index ranges quickMoveStack tests below stable: inventory first, then the nine, then the result.
        this.crafting = crafting ? new NetworkCraftingGrid(this, inventory.player, craftTopFor(layout)) : null;
        // §4.5 — the grid is the block's, not the screen's: whatever was laid out last time comes back. Only on
        // the server, and only for a real block; a wireless terminal has nowhere to have remembered it.
        if (this.crafting != null && this.craftingBlock() instanceof CraftingTerminalBlockEntity terminal) {
            this.crafting.loadFrom(terminal.grid());
        }
    }

    /**
     * The four armour slots and the offhand, in a card of their own beside the player's pack (§7).
     *
     * <p><b>This is a new capability rather than a new arrangement of an old one</b>, which is why it is called
     * out here: everything else round 5 did to this screen moved something that was already on it. A terminal
     * could not swap armour before. It earns the exception because the terminal is the screen a player stands
     * at to reorganise, and "close the terminal, open the inventory, drag the chestplate, reopen the terminal"
     * is four steps for the one thing the screen already in front of you is about.
     *
     * <p>Vanilla's own {@link ArmorSlot}, not a plain {@code Slot} with a predicate. It is what refuses a
     * chestplate in the boots slot, what honours the curse that stops armour coming off, and what calls
     * {@code onEquipItem} so the equip sound plays and the attributes update. A hand-written equivalent would
     * be one that silently stops matching the next time equipment changes shape — and equipment has changed
     * shape twice in the 1.21–26.2 span.
     *
     * <p>The offhand is an anonymous slot for the same reason vanilla's is: there is no {@code ArmorSlot} for
     * it, because anything at all may be held there, and the only equipment-ish behaviour it needs is the
     * {@code onEquipItem} call.
     */
    private void addEquipmentSlots(Inventory inventory, TerminalLayout layout, boolean crafting) {
        Player owner = inventory.player;
        int left = TerminalGeometry.equipSlotsLeft(layout.columns());
        int top = TerminalGeometry.equipSlotsTop(layout.rows(), crafting);

        for (int i = 0; i < ARMOUR_SLOTS.length; i++) {
            EquipmentSlot equipment = ARMOUR_SLOTS[i];
            this.addSlot(new ArmorSlot(
                    inventory,
                    owner,
                    equipment,
                    // Vanilla's own mapping of equipment slot to container index rather than the literal 39-i
                    // its InventoryMenu writes: the numbers above the main inventory have moved before, and a
                    // literal here would put a helmet in the saddle slot the next time they do.
                    equipment.getIndex(Inventory.INVENTORY_SIZE),
                    left,
                    top + i * TerminalGeometry.CELL,
                    EMPTY_ARMOUR_ICONS.get(equipment)));
        }

        this.addSlot(new Slot(inventory, Inventory.SLOT_OFFHAND, left, top + 4 * TerminalGeometry.CELL) {
            @Override
            public void setByPlayer(ItemStack stack, ItemStack previous) {
                owner.onEquipItem(EquipmentSlot.OFFHAND, previous, stack);
                super.setByPlayer(stack, previous);
            }

            @Override
            public Identifier getNoItemIcon() {
                return InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
            }

            // The offhand gets its lock here rather than through lockHeldTerminalSlot's replacement, because this
            // slot is ours to write and replacing it would throw away the equip call and the shield outline above.
            @Override
            public boolean mayPickup(Player player) {
                return TerminalMenu.this.heldTerminalSlot != Inventory.SLOT_OFFHAND && super.mayPickup(player);
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                return TerminalMenu.this.heldTerminalSlot != Inventory.SLOT_OFFHAND && super.mayPlace(stack);
            }
        });
    }

    /**
     * Swaps the hotbar slot holding this screen's Wireless Terminal for one that refuses to give it up.
     *
     * <p>A replacement rather than a flag on the slot, because the slot is not ours: {@code addStandardInventorySlots}
     * builds it in the superclass constructor, before this class's fields exist and so before anything knows the
     * screen is wireless. Overriding {@code addSlot} to intercept it there was the alternative, and it would have
     * had to decide the lock from a half-built menu.
     *
     * <p>{@link Slot#mayPickup} is the gate, and not {@link #clicked} alone, because it is the one every path
     * already honours — vanilla's pickup, shift-click, throw, double-click gathering and bundle insertion, the
     * client's own prediction of all of those, and the inventory mods this has to live beside, which move items
     * through their own packets and check the same method. {@link #clicked} covers only the two paths that do not
     * ask it (see {@link #movesHeldTerminal}).
     */
    private void lockHeldTerminalSlot() {
        if (this.heldTerminalSlot < 0 || this.heldTerminalSlot == Inventory.SLOT_OFFHAND) {
            return;
        }
        for (int index = 0; index < this.slots.size(); index++) {
            Slot slot = this.slots.get(index);
            if (slot.container instanceof Inventory && slot.getContainerSlot() == this.heldTerminalSlot) {
                Slot locked = new HeldTerminalSlot(slot);
                // What addSlot would have written. The parallel lists vanilla keeps per index are untouched, so
                // this is the same slot as far as syncing is concerned, and only the pickup answer changes.
                locked.index = index;
                this.slots.set(index, locked);
                return;
            }
        }
    }

    /** A player-inventory slot whose stack stays put: nothing comes out of it and nothing goes into it. */
    private static final class HeldTerminalSlot extends Slot {
        private final Slot original;
        private HeldTerminalSlot(Slot replaced) {
            super(replaced.container, replaced.getContainerSlot(), replaced.x, replaced.y);
            this.original = replaced;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }

    /**
     * Whether a click would move this screen's Wireless Terminal by a route {@link Slot#mayPickup} does not guard.
     *
     * <p>Two routes. A number key or {@code F} names the terminal's slot as the <em>source</em> of a swap, and
     * vanilla reads that stack straight out of the inventory without asking any slot — so hovering the dirt and
     * pressing the terminal's hotbar number would have swapped it out. And while a workstation page is open, a
     * click on the terminal's own slot is forwarded to the station's copy of the player inventory, whose slots are
     * plain vanilla ones that will happily hand it over, into an anvil input or a furnace.
     *
     * <p>{@code CLONE} is let through: a creative middle-click copies the terminal and moves nothing.
     */
    private boolean movesHeldTerminal(int slot, int button, ContainerInput input) {
        if (this.heldTerminalSlot < 0) {
            return false;
        }
        if (input == ContainerInput.SWAP && button == this.heldTerminalSlot) {
            return true;
        }
        if (input == ContainerInput.CLONE || slot < 0 || slot >= this.slots.size()) {
            return false;
        }
        Slot target = this.slots.get(slot);
        return target.container instanceof Inventory && target.getContainerSlot() == this.heldTerminalSlot;
    }

    /** The inventory index the open screen keeps its Wireless Terminal in, or {@code -1}. */
    int heldTerminalSlot() {
        return this.heldTerminalSlot;
    }

    /** Hotkey sessions may own any carried inventory slot; update both slot gates and shortcut guards. */
    public void protectWirelessSource(int inventorySlot) {
        if (!this.wireless || inventorySlot < -1 || inventorySlot > Inventory.SLOT_OFFHAND) return;
        for (int i = 0; i < this.slots.size(); i++) {
            if (this.slots.get(i) instanceof HeldTerminalSlot locked) {
                locked.original.index = i;
                this.slots.set(i, locked.original);
            }
        }
        this.heldTerminalSlot = inventorySlot;
        this.lockHeldTerminalSlot();
    }

    /** The Crafting Terminal this menu was opened on, server side, or {@code null}. */
    private @Nullable BlockEntity craftingBlock() {
        ServerLevel level = this.serverLevel();
        return level == null || this.wireless ? null : level.getBlockEntity(this.pos);
    }

    /** The client-side constructor: the extra-data buffer carries the block, the size, and whether it crafts. */
    public TerminalMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(
                containerId,
                inventory,
                buffer.readBlockPos(),
                TerminalLayout.STREAM_CODEC.decode(buffer),
                buffer.readBoolean(),
                buffer.readBoolean(),
                null,
                buffer.readBoolean());
    }

    public static boolean stationAreaFor(ServerLevel level, BlockPos pos) {
        NetworkGraphData data = NetworkGraphData.get(level);
        return vstorage.station.StationLinks.anyOn(level, data, data.networkAt(pos));
    }

    /** Whether this terminal is in the player's hand rather than in a wall (§4.11). */
    public boolean isWireless() {
        return this.wireless;
    }

    private boolean backpackReturn;

    public boolean canReturnToBackpack() { return this.backpackReturn; }

    public void offerBackpackReturn() {
        this.backpackReturn = true;
        if (this.player instanceof ServerPlayer serverPlayer)
            PacketDistributor.sendToPlayer(serverPlayer,
                    new vstorage.network.payload.BackpackReturnPayload(this.containerId));
    }

    /**
     * A wireless terminal is valid while its link still reaches, not while the player is near the anchor.
     *
     * <p>Re-checked here rather than only on open, because §4.11 promises a terminal that loses its tier says so
     * instead of quietly continuing to work: {@code stillValid} is vanilla's own per-tick hook for exactly this,
     * so walking out of a Resonator's radius closes the screen the same way walking away from a chest does.
     *
     * <p>The block check the superclass makes still applies through {@link WirelessReach}, which refuses a link
     * whose hub is gone — so a wireless terminal cannot operate a network that no longer has an anchor.
     */
    @Override
    public boolean stillValid(Player player) {
        if (!this.wireless) {
            return super.stillValid(player);
        }
        // The *player's* level, deliberately, and not this menu's. Since the Echo Anchor fix this menu's level
        // is the network's, and WirelessReach decides the dimension question by comparing the level it is given
        // against the link's — hand it the network's level and every player looks like they are standing in the
        // same dimension as the hub, which would quietly grant §4.11's cross-dimension tier to everyone.
        if (!(player.level() instanceof ServerLevel level)) {
            // Client side there is nothing to check against; the server closing the menu is what ends it.
            return true;
        }
        var source = vstorage.wireless.WirelessSession.sourceOf(player);
        vstorage.wireless.WirelessLink link = source != null ? vstorage.wireless.WirelessSession.of(player)
                : vstorage.item.WirelessTerminalItem.linkHeldBy(player);
        if (link == null) {
            // §9.1 — a terminal opened by a backpack strip's swap button. The thing that granted the reach is an
            // upgrade in a pack whose screen closed as this one opened, so there is nothing in hand to find; the
            // session is what remembers it. Checked second, so a held terminal still wins.
            link = vstorage.wireless.WirelessSession.of(player);
        }
        return link != null && vstorage.wireless.WirelessReach.resolve(level, link, player).connected();
    }

    // ------------------------------------------------------------------ geometry

    public TerminalLayout layout() {
        return this.layout;
    }

    public int gridRows() {
        return this.layout.rows();
    }

    public int gridColumns() {
        return this.layout.columns();
    }

    /**
     * The panel's size, derived from the grid rather than fixed.
     *
     * <p>Both the screen and the menu need these, and they have to agree exactly — the inventory slots are
     * placed from the same numbers the screen draws the background with, so a disagreement would be slots
     * hanging off the panel. One source, used twice.
     */
    public int imageWidth() {
        return imageWidthFor(this.layout, this.workArea);
    }

    public int inventoryTop() {
        return inventoryTopFor(this.layout, this.workArea);
    }

    /** The inventory card's own top edge, which is where its header and the keep toggles go. */
    public int inventoryCardTop() {
        return TerminalGeometry.inventoryCardTop(this.layout.rows(), this.workArea);
    }

    /** The mod's card: everything about the network, and nothing about the player's pack. */
    public int panelCardHeight() {
        return TerminalGeometry.panelCardHeight(this.layout.rows(), this.workArea);
    }

    public int panelWidth() {
        return TerminalGeometry.panelWidth(this.layout.columns());
    }

    public int imageHeight() {
        return imageHeightFor(this.layout, this.workArea);
    }

    /** The 3x3's top edge, panel-relative. Null-safe so the screen can ask without checking first. */
    public int craftingTop() {
        return craftTopFor(this.layout);
    }

    /** Whether this terminal has a crafting grid under its item list (§4.5). */
    public boolean hasCraftingGrid() {
        return this.crafting != null;
    }

    public boolean hasWorkArea() {
        return this.workArea;
    }

    public @Nullable AbstractContainerMenu inlineStation() {
        return this.inlineStation;
    }

    public long inlineStationPos() {
        return this.inlineStationPos;
    }

    public String inlineStationTitle() {
        return this.inlineStationTitle;
    }

    /** The same arithmetic for a size that is not this menu's — what a resize drag is about to ask for. */
    public static int imageWidthFor(TerminalLayout layout, boolean crafting) {
        return TerminalGeometry.width(layout.columns(), crafting);
    }

    public static int imageHeightFor(TerminalLayout layout, boolean crafting) {
        return TerminalGeometry.height(layout.rows(), crafting);
    }

    private static int inventoryTopFor(TerminalLayout layout, boolean crafting) {
        return TerminalGeometry.inventoryTop(layout.rows(), crafting);
    }

    private static int craftTopFor(TerminalLayout layout) {
        return TerminalGeometry.craftingTop(layout.rows());
    }

    // -------------------------------------------------------------- client API

    /** The rows the screen draws. Sorting and filtering happen above this, on the client (§10). */
    public List<NetworkItemEntry> entries() {
        return new ArrayList<>(this.clientEntries.values());
    }

    public NetworkStatus clientStatus() {
        return this.clientStatus;
    }

    /**
     * Whether the server has told this screen anything yet.
     *
     * <p>"No rows" and "no answer yet" are different states that looked identical for one frame: the terminal
     * opened, drew "Nothing stored yet" against an empty map, and then filled in. Saying what is true — that
     * nothing has arrived — costs one boolean and removes the flash.
     */
    public KeepList keepList() {
        return this.clientKeepList;
    }

    public void applyKeepList(KeepList keepList) {
        this.clientKeepList = keepList;
    }

    public boolean hasSynced() {
        return this.clientHasSnapshot;
    }

    /** Bumped whenever the list changed, so the screen knows to rebuild its filtered view and not before. */
    public long clientRevision() {
        return this.clientRevision;
    }

    private final vstorage.crafting.RecentCrafts<net.minecraft.world.item.Item> recentCrafts =
            new vstorage.crafting.RecentCrafts<>();

    public vstorage.crafting.RecentCrafts<net.minecraft.world.item.Item> recentCrafts() {
        return this.recentCrafts;
    }

    public void markCrafted(ItemResource resource) {
        if (resource.isEmpty()) return;
        this.recentCrafts.mark(resource.getItem());
        this.clientRevision++;
    }

    /** A different open network must not inherit output notifications from a job left running elsewhere. */
    public void notifyCrafted(ServerPlayer player, ServerLevel level, int network, ItemResource resource) {
        if (this.serverLevel() == level && this.network() == network) {
            PacketDistributor.sendToPlayer(player,
                    new vstorage.network.payload.CraftedItemPayload(this.containerId, resource));
        }
    }

    // §7's "recently added" sort is gone (round 4: "recently added doesnt work but its also unneded"), and so
    // is the per-row arrival bookkeeping it needed — a HashMap write per changed row on every delta, for an
    // ordering nobody wanted. Removing it is the rare case where a feature's deletion is also a §10 saving.

    /** Applies a snapshot or a delta from the server. */
    public void applySync(TerminalSyncPayload payload) {
        if (payload.full()) {
            this.clientEntries.clear();
            this.clientHasSnapshot = true;
        }
        for (NetworkItemEntry entry : payload.entries()) {
            if (entry.isRemoval()) {
                this.clientEntries.remove(entry.resource());
            } else {
                this.clientEntries.put(entry.resource(), entry);
            }
        }
        this.clientStatus = payload.status();
        this.canCraft = payload.canCraft();
        this.hasStations = payload.hasStations();
        this.clientRevision++;

        if (this.clientRevision == 1) {
            // The client half of the server's "synced" line. Together they say which side a terminal that looks
            // empty is empty on, which is the one thing the screen itself cannot tell you.
            vstorage.VanillaStorage.LOGGER.info(
                    "Terminal client applied first sync: {} rows, status {}, {} entries held{}",
                    payload.entries().size(),
                    payload.status(),
                    this.clientEntries.size(),
                    this.crafting != null ? ", crafting grid" : "");
        }
    }

    /** §4.6 — whether the network can craft, which is what shows the Craft button. */
    public boolean canCraft() {
        return this.canCraft;
    }

    /** §4.10 — whether the network carries a Tool Link, which is what shows the Workstations button. */
    public boolean hasStations() {
        return this.hasStations;
    }

    /** The station rows the Workstations view draws, or {@code null} while the answer is still coming. */
    public @Nullable List<StationEntry> stations() {
        return this.stations;
    }

    public void applyStations(List<StationEntry> rows) {
        this.stations = rows;
    }

    /** The plan the planner overlay is drawing, or {@code null} when there is none. */
    public @Nullable CraftPlanPayload plan() {
        return this.plan;
    }

    public void applyPlan(@Nullable CraftPlanPayload plan) {
        this.plan = plan;
    }

    public void requestCraftPlan(ItemResource resource, Identifier recipe) {
        if (!resource.isEmpty()) {
            this.pendingCraftSelection = new CraftSelection(resource, recipe);
        }
    }

    public @Nullable CraftSelection takeCraftSelection() {
        CraftSelection selection = this.pendingCraftSelection;
        this.pendingCraftSelection = null;
        return selection;
    }

    /** The reserve break awaiting confirmation, or {@code null}. */
    public @Nullable ReserveWarningPayload pendingReserveWarning() {
        return this.pendingReserveWarning;
    }

    public void setPendingReserveWarning(@Nullable ReserveWarningPayload warning) {
        this.pendingReserveWarning = warning;
    }

    /** How much of an item the network holds, as the client last heard it. */
    public long clientCountOf(ItemResource resource) {
        NetworkItemEntry entry = this.clientEntries.get(resource);
        return entry == null ? 0L : entry.count();
    }

    // ------------------------------------------------------------------ syncing

    /**
     * Applies a new grid size (§7, §14 2.4).
     *
     * <p>Stored on the player, then the terminal is reopened: slot positions are final once a menu is built,
     * so a resize is a new menu by construction. Reopening also re-sends the item list, which is why the screen
     * comes back populated rather than blank.
     */
    public void handle(TerminalLayoutPayload payload) {
        ServerPlayer player = this.serverPlayer();
        if (player == null || !this.stillValid(player)) {
            return;
        }
        if (payload.layout().equals(this.layout)) {
            return;
        }

        player.setData(VSAttachments.TERMINAL_LAYOUT.get(), payload.layout());
        if (this.wireless) {
            // §4.11 — a resize is a new menu whichever kind of terminal you are holding, and a wireless one has
            // no block entity to reopen from. The item reopens itself, at the size just stored.
            vstorage.item.WirelessTerminalItem.reopen(player);
            return;
        }
        if (this.level.getBlockEntity(this.pos) instanceof StorageTerminalBlockEntity terminal) {
            StorageTerminalBlock.openTerminal(player, terminal, this.pos);
        }
    }

    @Override
    public void broadcastChanges() {
        ServerPlayer keepListPlayer = this.serverPlayer();
        if (!this.sentKeepList && keepListPlayer != null) {
            // Sent once on open: the screen has to draw its lock icons and toggles from what the server holds,
            // and there is no other moment the client could learn it.
            this.sentKeepList = true;
            PacketDistributor.sendToPlayer(
                    keepListPlayer,
                    new KeepListPayload(
                            this.containerId, keepListPlayer.getData(VSAttachments.KEEP_LIST.get())));
        }
        super.broadcastChanges();
        this.tickInlineStation();
        // The result slot cannot be pushed before the client has the menu (see NetworkCraftingGrid#markLive),
        // so a grid restored from the block resolves its recipe here rather than in the constructor.
        ServerLevel craftLevel = this.serverLevel();
        if (this.crafting != null && craftLevel != null) {
            this.crafting.markLive(craftLevel);
        }
        this.syncNetwork();
    }

    /** Only the selected workstation is ticked by hosts that already own their inventory and network sync. */
    public void tickInlineStation() {
        ServerPlayer keepListPlayer = this.serverPlayer();
        if (this.inlineStation != null && keepListPlayer != null) {
            if (++this.inlineValidationTicks >= 20) {
                this.inlineValidationTicks = 0;
                if (!this.inlineStillLinked()) {
                    this.closeInlineStation(keepListPlayer);
                }
            }
            if (this.inlineStation != null) {
                this.inlineStation.broadcastChanges();
            }
        }
    }

    /**
     * Forgets everything this player has been told, so the next broadcast is a full snapshot again.
     *
     * <p>The whole delta protocol rests on "the client has the snapshot I sent it", and there was no way back
     * from that being false. It was false at least once: a snapshot arriving while the client did not recognise
     * the container is dropped in silence (see {@code VSPayloads#terminalSync}), and the server then had no
     * reason to ever send another — the index version had not changed, so the screen sat on "Reading the
     * network" for as long as it was open. Rather than guess at every way a packet can be lost, the client is
     * allowed to say it has nothing, and this is what that means. Costs one snapshot, bounded by the client
     * asking at most three times per screen.
     */
    private void forgetClientState() {
        this.sentInitialSnapshot = false;
        this.lastSentStatus = null;
        this.lastSyncedVersion = Long.MIN_VALUE;
        this.lastSentCounts.clear();
    }

    /**
     * Sends this player whatever changed since they were last told, and nothing when nothing did.
     *
     * <p>The early-out is the whole point: an open terminal on an idle network is one comparison of a long per
     * tick. §10's "no work at all happens for a network with no open terminal" has this as its other half —
     * no traffic for a network where nothing moved either.
     */
    private void syncNetwork() {
        ServerPlayer player = this.serverPlayer();
        ServerLevel level = this.serverLevel();
        if (player == null || level == null) {
            return;
        }

        NetworkGraphData data = this.data();
        NetworkStatus status = this.status();
        if (data == null) {
            if (this.sentInitialSnapshot && status == this.lastSentStatus) {
                return;
            }
            this.sentInitialSnapshot = true;
            this.lastSentStatus = status;
            PacketDistributor.sendToPlayer(
                    player, new TerminalSyncPayload(this.containerId, true, status, List.of(), false, false));
            return;
        }

        if (!this.primedScanner && status == NetworkStatus.ACTIVE) {
            // Read anything the staggered pass has never got to, so the first frame is the network rather than
            // an empty grid (AG2). Costs nothing on a network that has been looked at before, because every
            // link already has a snapshot.
            //
            // Gated on its own flag rather than on sentInitialSnapshot, and that is the fix for the other half
            // of AG2 ("doesn't always find items on place, had to place a standard terminal and open it first").
            // A terminal opened the moment it is placed gets its first tick before the graph flush that puts it
            // on a network (§10 coalesces mutations to one flush per tick), so the first snapshot goes out with
            // the network still INERT — and the old gate then treated the priming as done for ever. The screen
            // sat on whatever the staggered scan happened to have, which on a fresh network is nothing, until
            // something else primed it: opening a second, older terminal, which is exactly the workaround that
            // was reported.
            this.primedScanner = true;
            data.scanner().prime(level, data, data.wiring().linksIn(this.network()), level.getGameTime());
        }

        long version = data.index().version();
        if (this.sentInitialSnapshot && version == this.lastSyncedVersion && status == this.lastSentStatus) {
            return;
        }
        this.lastSyncedVersion = version;

        Object2LongOpenHashMap<ItemResource> current = new Object2LongOpenHashMap<>();
        Object2LongOpenHashMap<ItemResource> offline = new Object2LongOpenHashMap<>();
        if (status == NetworkStatus.ACTIVE) {
            this.collect(level, data, current, offline);
        }

        boolean full = !this.sentInitialSnapshot || status != this.lastSentStatus;
        List<NetworkItemEntry> entries = full
                ? this.snapshotEntries(data, current, offline)
                : this.deltaEntries(data, current, offline);

        this.sentInitialSnapshot = true;
        this.lastSentStatus = status;
        this.lastSentCounts.clear();
        this.lastSentCounts.putAll(current);

        if (full && !this.loggedFirstSnapshot) {
            // One line per screen opened, at INFO, and it stays in: "the terminal is stuck saying Reading the
            // network" is a report that cannot be told apart from "the client never got the packet" by looking
            // at the screen, and the third round lost a whole result to exactly that ambiguity (AG2). This says
            // which side to look at, in the log the player already sends.
            this.loggedFirstSnapshot = true;
            vstorage.VanillaStorage.LOGGER.info(
                    "Terminal at {} synced: menu {}, network {}, status {}, {} rows{}",
                    this.pos,
                    this.containerId,
                    this.network(),
                    status,
                    entries.size(),
                    this.crafting != null ? ", crafting grid" : "");
        }

        if (full || !entries.isEmpty()) {
            PacketDistributor.sendToPlayer(
                    player,
                    new TerminalSyncPayload(
                            this.containerId,
                            full,
                            status,
                            entries,
                            vstorage.block.entity.ArtisanBenchBlockEntity.hasBench(level, data, this.network())
                                    && vstorage.config.VSConfig.SERVER.artisanBenchEnabled.get(),
                            this.hasStations(level, data, full)));
        }
    }

    /**
     * Whether the Workstations button has anything to show (§4.10).
     *
     * <p><b>Whether a Tool Link has <em>adopted</em> something, not whether one exists.</b> The button's own
     * rule is that "a button that opens an empty panel is a worse promise than no button", and it was tested
     * against the wrong thing: a Tool Link placed one block too far from the furnace — the exact mistake
     * {@code ToolLinkBlock}'s javadoc says the block invites — is a Tool Link the graph knows about that has
     * adopted nothing, and it put a button on the terminal that opened an empty list.
     *
     * <p><b>Recomputed only on a full snapshot, and that is what keeps it affordable.</b> Adoption is six block
     * reads per Tool Link and the answer cannot come out of the graph, which is why the cheap test was chosen
     * in the first place; but the sync fires whenever the index version moves, i.e. constantly on a base
     * anybody is using, while a full snapshot is one per screen opened. So the real question is asked once when
     * the screen opens — the only moment the client reads it, since the button's visibility is decided in
     * {@code init} — and every delta after that carries the answer forward unchanged.
     */
    private boolean hasStations(ServerLevel level, NetworkGraphData data, boolean full) {
        if (full) {
            this.lastHasStations = vstorage.station.StationLinks.anyOn(level, data, this.network());
        }
        return this.lastHasStations;
    }

    /**
     * Sums the network's clusters, splitting out what is currently unreachable.
     *
     * <p>Offline clusters are counted, not skipped: §3.3 says they stay listed with their last-known contents,
     * greyed. Tracking the offline part separately is what lets the terminal grey exactly that share of a row
     * instead of hiding the item or pretending all of it is available.
     */
    private void collect(
            ServerLevel level,
            NetworkGraphData data,
            Object2LongOpenHashMap<ItemResource> total,
            Object2LongOpenHashMap<ItemResource> offline) {
        vstorage.index.NetworkSnapshot.collect(level, data, this.network(), total, offline);
    }

    private List<NetworkItemEntry> snapshotEntries(
            NetworkGraphData data, Object2LongMap<ItemResource> current, Object2LongMap<ItemResource> offline) {
        return vstorage.index.NetworkSnapshot.rows(data, this.network(), current, offline);
    }

    private List<NetworkItemEntry> deltaEntries(
            NetworkGraphData data, Object2LongMap<ItemResource> current, Object2LongMap<ItemResource> offline) {
        List<NetworkItemEntry> entries = new ArrayList<>();
        for (Object2LongMap.Entry<ItemResource> entry : current.object2LongEntrySet()) {
            if (this.lastSentCounts.getLong(entry.getKey()) != entry.getLongValue()) {
                entries.add(this.entryFor(data, entry.getKey(), entry.getLongValue(), offline));
            }
        }
        // Anything we mentioned before and no longer hold is sent as a zero, which the client reads as
        // "drop this row" — one packet shape covers additions, changes and removals.
        for (Object2LongMap.Entry<ItemResource> entry : this.lastSentCounts.object2LongEntrySet()) {
            if (!current.containsKey(entry.getKey())) {
                entries.add(new NetworkItemEntry(entry.getKey(), 0L, 0, 0L));
            }
        }
        return entries;
    }

    private NetworkItemEntry entryFor(
            NetworkGraphData data, ItemResource resource, long count, Object2LongMap<ItemResource> offline) {
        return vstorage.index.NetworkSnapshot.row(data, this.network(), resource, count, offline);
    }

    /** Forces the next tick to resend everything — used when something outside the index changed the view. */
    public void invalidateSync() {
        this.sentInitialSnapshot = false;
        this.lastSyncedVersion = Long.MIN_VALUE;
    }

    // ------------------------------------------------------------- server acts

    /**
     * Handles a client's request (§7). Everything is re-decided here: the client's amount is a suggestion, its
     * resource is looked up in the real index, and its reserve confirmation only counts if a reserve is really
     * in the way.
     */
    public void handle(TerminalActionPayload payload) {
        if (payload.action() == TerminalActionPayload.Action.RETURN_BACKPACK) {
            if (payload.containerId() != this.containerId) return;
            // Returning to an owned backpack does not require network reach. The native context checks its
            // own access and identity; the normal removed handler conserves terminal inputs on the way out.
            if (this.backpackReturn && this.player instanceof ServerPlayer serverPlayer
                    && serverPlayer.containerMenu == this && !vstorage.wireless.WirelessSession.returnToBackpack(serverPlayer))
                serverPlayer.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "message.vstorage.backpack.unavailable"), true);
            return;
        }
        if (payload.action() == TerminalActionPayload.Action.RESYNC) {
            // Answered before the guards below, and without touching the network: a resync is a request about
            // this menu's own bookkeeping, so it must work on a network that has no graph yet — that is one of
            // the states a screen can be stuck in.
            //
            // Throttled, because rebuilding a snapshot is real work and this is the one request a client can
            // make that asks for it directly (§10). The honest client asks three times per screen; the cooldown
            // is about the other kind.
            // The throttle lives in its own game-free class because this arithmetic was wrong and the
            // failure was total: `now - Long.MIN_VALUE` overflows negative, so the *first* request was refused,
            // and a refusal recorded no time so every later one was too. A Crafting Terminal sat on "Reading
            // the network" for as long as it was open while the recovery path ran on schedule and did nothing.
            // See ResyncThrottleTest.
            ServerLevel resyncLevel = this.serverLevel();
            long now = resyncLevel == null ? 0L : resyncLevel.getGameTime();
            if (!this.resyncThrottle.allow(now)) {
                return;
            }
            this.forgetClientState();
            // At INFO because it is rare by construction — an honest client asks only when it has nothing —
            // and because it is the one line that says the difference between "the packet was lost" and "the
            // server never sent one". A terminal that recovers should be visible in the log the player sends.
            vstorage.VanillaStorage.LOGGER.info(
                    "Terminal at {} was asked for its list again: menu {}", this.pos, this.containerId);
            return;
        }

        ServerPlayer player = this.serverPlayer();
        ServerLevel level = this.serverLevel();
        NetworkGraphData data = this.data();
        if (player == null || level == null || data == null || !this.stillValid(player)) {
            return;
        }

        switch (payload.action()) {
            case RESYNC, RETURN_BACKPACK -> {}
            case DEPOSIT_CARRIED -> this.depositCarried(level, data);
            case DEPOSIT_ALL -> this.depositAll(player, level, data);
            case WITHDRAW_TO_CURSOR -> this.withdraw(player, level, data, payload, false);
            case WITHDRAW_TO_INVENTORY -> this.withdraw(player, level, data, payload, true);
            case CLEAR_GRID -> this.clearGrid(player, level, data);
            case REFILL_GRID -> this.refillGrid(player, level, data);
            case CRAFT_MAX -> {
                if (payload.containerId() == this.containerId && this.crafting != null && this.inlineStation == null
                        && this.getCarried().isEmpty()) this.crafting.craftBulk(level, data, this.network(), true);
            }
        }
    }

    /**
     * Quick deposit (§7): everything in the player's inventory the keep list allows.
     *
     * <p>The keep list is checked here, on the server, for every slot — the hotbar, offhand and armour
     * toggles, the per-stack mark (and any type pins from before it), and the {@code vstorage:never_deposit}
     * tag. A client cannot opt out of it by sending a different packet: nothing names which slots to deposit,
     * and the one packet that names a slot, {@link KeepMarkPayload}, can only change what the player keeps —
     * which is theirs to change anyway.
     *
     * <p>Partial deposits are normal and are not failures: a network with no room for your cobblestone keeps
     * the cobblestone in your pack (§5.6). What moved, moved.
     */
    private void depositAll(ServerPlayer player, ServerLevel level, NetworkGraphData data) {
        KeepList keep = player.getData(VSAttachments.KEEP_LIST.get());
        Inventory inventory = player.getInventory();
        int network = this.network();
        boolean moved = false;
        RoutingParticles.Batch trails = new RoutingParticles.Batch();

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            // The held Wireless Terminal whatever the keep list says: with the hotbar toggle off, this used to
            // deposit the terminal into the network it was open on, and the screen closed with it inside.
            if (slot == this.heldTerminalSlot || keep.keepsSlot(inventory, slot)) {
                continue;
            }
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || keep.keeps(stack)) {
                continue;
            }

            NetworkRouter.Result result = NetworkRouter.insert(
                    level, data, network, ItemResource.of(stack), stack.getCount(), false);
            int consumed = result.moved() + result.voided();
            if (consumed > 0) {
                inventory.setItem(slot, stack.copyWithCount(stack.getCount() - consumed));
                moved = true;
                // §7 — the trails, against one budget for the whole keypress rather than one per stack. A
                // full inventory is up to thirty-six inserts, so a per-insert cap would be a hundred lines.
                RoutingParticles.deposit(
                        level, this.pos.asLong(), result.plan(), ItemResource.of(stack), trails);
            }
        }

        if (moved) {
            // §7 — the chest-open sound is the feedback that something happened, since the grid it went into
            // is a list rather than a place you can watch.
            level.playSound(
                    null,
                    this.pos,
                    net.minecraft.sounds.SoundEvents.BARREL_CLOSE,
                    net.minecraft.sounds.SoundSource.BLOCKS,
                    0.4F,
                    1.6F);
        }
    }

    /** Stores an edited keep list and echoes it back, so the screen draws what the server actually has. */
    public void handle(KeepListPayload payload) {
        ServerPlayer player = this.serverPlayer();
        if (player == null || !this.stillValid(player)) {
            return;
        }
        player.setData(VSAttachments.KEEP_LIST.get(), payload.keepList());
        PacketDistributor.sendToPlayer(
                player, new KeepListPayload(this.containerId, payload.keepList()));
    }

    /**
     * The pin gesture (§7): marks or unmarks the one stack in the clicked slot.
     *
     * <p>This replaced a client-side {@code togglePin(stack.getItem())} sent as a whole new keep list, which is
     * how the reported bug happened — the click named a stack and the list stored its type, so every diamond sword
     * was locked along with the one you meant. See {@link vstorage.registry.VSDataComponents#KEPT}.
     *
     * <p><b>A stack of a type pinned the old way is converted, not toggled.</b> Toggling would have marked it
     * while the type pin still held every sibling, so the click would have appeared to do nothing; removing only
     * the pin would have unlocked the very stack the player just clicked. Removing the type and marking this stack
     * is what the player was asking for all along, in one click, and it is how the old pins drain away.
     *
     * <p>The stack is changed in place rather than replaced with a marked copy, so nothing moves in or out of a
     * slot and the held Wireless Terminal's locked slot needs no exception (a mark on the terminal is harmless:
     * Deposit All skips that slot anyway). The change reaches the client through the menu's ordinary slot sync,
     * which compares components with {@code ItemStack.matches}.
     */
    public void handle(KeepMarkPayload payload) {
        ServerPlayer player = this.serverPlayer();
        if (player == null || !this.stillValid(player)) {
            return;
        }
        if (payload.slot() < 0 || payload.slot() >= this.slots.size()) {
            return;
        }
        Slot slot = this.slots.get(payload.slot());
        // The player's own inventory only, re-checked rather than trusted from the screen, which refuses the
        // gesture elsewhere too: a Crafting Terminal's grid slots are menu slots as well (§4.5), and a kept
        // ingredient is a statement about nobody's pack.
        if (slot.container != player.getInventory() || !slot.hasItem()) {
            return;
        }

        ItemStack stack = slot.getItem();
        KeepList keep = player.getData(VSAttachments.KEEP_LIST.get());
        if (keep.pins().contains(stack.getItem())) {
            player.setData(VSAttachments.KEEP_LIST.get(), keep.withoutPin(stack.getItem()));
            // Re-sent from the next broadcastChanges rather than sent from here, so the shorter list and the
            // newly marked stack reach the screen in the same pass: the sibling stacks lose their corner in the
            // same frame this one keeps it.
            this.sentKeepList = false;
            vstorage.settings.KeepMarks.mark(stack, slot.getContainerSlot());
        } else if (KeepList.marked(stack)) {
            stack.remove(VSDataComponents.KEPT.get());
        } else {
            vstorage.settings.KeepMarks.mark(stack, slot.getContainerSlot());
        }
        slot.setChanged();
    }

    private void depositCarried(ServerLevel level, NetworkGraphData data) {
        ItemStack carried = this.getCarried();
        if (carried.isEmpty()) {
            return;
        }

        ItemResource resource = ItemResource.of(carried);
        NetworkRouter.Result result = NetworkRouter.insert(
                level, data, this.network(), resource, carried.getCount(), false);

        int consumed = result.moved() + result.voided();
        if (consumed <= 0) {
            // §5.6 — a failed deposit stays on your cursor. Nothing is dropped, nothing disappears.
            return;
        }
        this.setCarried(carried.copyWithCount(carried.getCount() - consumed));
        // §7 — where it went, drawn from the terminal you dropped it on.
        RoutingParticles.deposit(level, this.pos.asLong(), result.plan(), resource);
    }

    private void withdraw(
            ServerPlayer player,
            ServerLevel level,
            NetworkGraphData data,
            TerminalActionPayload payload,
            boolean toInventory) {
        ItemResource resource = payload.resource();
        if (resource.isEmpty()) {
            return;
        }

        int wanted = Math.min(Math.max(1, payload.amount()), resource.getMaxStackSize());
        if (!toInventory && !this.getCarried().isEmpty()) {
            // Withdrawing onto a full cursor would either void what is held or silently merge into it; asking
            // the player to put down what they are carrying first is the honest option.
            if (!ItemResource.of(this.getCarried()).equals(resource)) {
                return;
            }
            wanted = Math.min(wanted, resource.getMaxStackSize() - this.getCarried().getCount());
            if (wanted <= 0) {
                return;
            }
        }

        // §5.3 — a player may always break a reserve, but never by accident.
        int breach = NetworkRouter.reserveBreach(level, data, this.network(), resource, wanted);
        if (breach > 0 && !payload.confirmed()) {
            long available = data.index().totalOf(data.wiring().linksIn(this.network()), resource);
            PacketDistributor.sendToPlayer(
                    player,
                    new ReserveWarningPayload(
                            this.containerId,
                            resource,
                            wanted,
                            NetworkRouter.reserveOf(data, this.network(), resource),
                            Math.max(0L, available - wanted)));
            return;
        }

        NetworkRouter.Result result = NetworkRouter.extract(
                level, data, this.network(), resource, wanted, this.pos.asLong(), false, false);
        if (result.moved() <= 0) {
            return;
        }

        if (toInventory) {
            this.giveToPlayer(player, resource, result.moved(), level, data);
        } else {
            ItemStack carried = this.getCarried();
            this.setCarried(carried.isEmpty()
                    ? resource.toStack(result.moved())
                    : carried.copyWithCount(carried.getCount() + result.moved()));
        }
    }

    /**
     * Puts a withdrawal in the player's inventory, and puts back whatever did not fit.
     *
     * <p>The put-back is what stops a full inventory from eating a withdrawal: the items were already taken out
     * of the network, so refusing to handle the remainder would destroy them.
     */
    private void giveToPlayer(
            ServerPlayer player, ItemResource resource, int amount, ServerLevel level, NetworkGraphData data) {
        int accepted;
        try (Transaction transaction = Transaction.openRoot()) {
            accepted = PlayerInventoryWrapper.of(player).insert(resource, amount, transaction);
            transaction.commit();
        }
        int leftover = amount - accepted;
        if (leftover > 0) {
            NetworkRouter.Result returned =
                    NetworkRouter.insert(level, data, this.network(), resource, leftover, false);
            int stillHeld = leftover - returned.moved() - returned.voided();
            if (stillHeld > 0) {
                player.drop(resource.toStack(stillHeld), false);
            }
        }
    }

    // --------------------------------------------------- remote stations (§4.10)

    /**
     * "What can this network open, and open that one."
     *
     * <p>Both halves are re-decided here. The list is built from the world at the moment of asking, because a
     * Tool Link stores nothing about what it adopted (see {@code StationLinks}); and an open is checked against
     * the network the terminal is really on, so a client naming a chest across the base gets nothing.
     *
     * <p>Vanilla workstation pages stay inside this terminal. Modded menus use a native-screen fallback.
     */
    public void handle(vstorage.network.payload.StationActionPayload payload) {
        ServerPlayer player = this.serverPlayer();
        ServerLevel level = this.serverLevel();
        NetworkGraphData data = this.data();
        if (player == null || level == null || data == null || !this.stillValid(player)) {
            return;
        }

        switch (payload.action()) {
            case LIST -> PacketDistributor.sendToPlayer(
                    player,
                    new vstorage.network.payload.StationListPayload(
                            this.containerId,
                            vstorage.station.StationLinks.listOn(level, data, this.network())));
            case OPEN -> this.openStation(player, level, data, BlockPos.of(payload.station()));
            case CRAFTING -> this.closeStationPageForSwitch(player);
        }
    }

    /** Easy Anvils retains native slots and a standard client factory, but registers its own menu type. */
    private static boolean supportsInlineStation(AbstractContainerMenu menu) {
        Identifier type = BuiltInRegistries.MENU.getKey(menu.getType());
        return "minecraft".equals(type.getNamespace())
                || (type.equals(Identifier.fromNamespaceAndPath("easyanvils", "repair"))
                        && menu instanceof net.minecraft.world.inventory.AnvilMenu);
    }

    private void openStation(
            ServerPlayer player, ServerLevel level, NetworkGraphData data, BlockPos station) {
        vstorage.station.StationLinks.Adopted adopted =
                vstorage.station.StationLinks.resolve(level, data, this.network(), station);
        if (adopted == null) {
            // §4.10 — the station's chunk may be unloaded, the block may have been mined, or another Tool Link
            // may have taken it. All three are "not right now" rather than errors, and the player is standing in
            // front of a screen that can say so.
            vstorage.network.PlacementNotices.hint(player, "hint.vstorage.station_unavailable");
            return;
        }

        // Supported pages run as delegates of this menu. The native menu never replaces TerminalMenu, so
        // network items, search, inventory and carried stack all remain on the same live screen.
        String blockNamespace = BuiltInRegistries.BLOCK.getKey(level.getBlockState(station).getBlock()).getNamespace();
        if (this.workArea && ("minecraft".equals(blockNamespace) || "easyanvils".equals(blockNamespace))) {
            AbstractContainerMenu stationMenu = adopted.provider().createMenu(
                    this.containerId, player.getInventory(), player);
            if (stationMenu != null && supportsInlineStation(stationMenu)) {
                this.closeStationPageForSwitch(player);
                this.inlineStation = stationMenu;
                this.inlineStationPos = station.asLong();
                this.inlineLinkPos = adopted.link().asLong();
                this.inlineBlock = level.getBlockState(station).getBlock();
                this.inlineStationTitle = adopted.provider().getDisplayName().getString();
                vstorage.station.StationSession.selectInline(player, adopted.link(), station, this.pos,
                        this.level.dimension(), this.wireless, this.crafting != null, this.stationWirelessLink());
                vstorage.station.StationXp.watchFurnace(player, stationMenu);
                // §7 — never opened with openMenu, so the keep-mark watcher's open event never sees it, and a
                // kept stack clicked into a furnace through this page would keep its mark in the furnace. Before
                // the synchronizer, in the order ServerPlayer#initMenu uses: adding a listener broadcasts, and the
                // synchronizer then sends the full state.
                vstorage.settings.KeepMarks.watch(this.inlineStation);
                this.inlineStation.setSynchronizer(new InlineSynchronizer(player));
                this.onInlineStationSelected(player);
                boolean banks = vstorage.station.StationXp.banksAt(level, station, data, adopted.link().asLong());
                if (banks) {
                    vstorage.station.StationXp.send(player, data, adopted.link().asLong());
                } else {
                    PacketDistributor.sendToPlayer(player,
                            new vstorage.network.payload.StationBankPayload(0, false, false));
                }
                return;
            }
            if (stationMenu != null) {
                stationMenu.setCarried(ItemStack.EMPTY);
                stationMenu.removed(player);
            }
        }

        // Native fallback closes this terminal. Release an inline session first, before its reach grant.
        this.closeStationPageForSwitch(player);

        // §4.10 — the reach grant has to happen before the menu opens, because a vanilla station menu checks
        // the distance on its very first tick and would shut itself. It also has to be able to refuse: the
        // attribute it raises is capped at 64 blocks, and a station further off than that cannot be operated
        // this way at all. Saying so beats opening a screen that closes itself. See StationSession.
        vstorage.wireless.WirelessLink wirelessLink = this.stationWirelessLink();
        if (!vstorage.station.StationSession.grant(
                player, adopted.link(), station, this.pos, this.level.dimension(),
                this.wireless, this.crafting != null, wirelessLink)) {
            vstorage.network.PlacementNotices.hint(player, "hint.vstorage.station_too_far");
            return;
        }
        // §4.10 — the Claim XP button is drawn on the station's own screen, which is vanilla's, so the only way
        // the client can know what the bank holds is to be told. Sent *before* the open, and that ordering is
        // the whole of it: the button is added when the station's screen is built, so the client has to already
        // know there is a bank by then. Sending afterwards means the screen has been and gone.
        //
        // Only stations with an XP source or an existing bank get a claim button. Furnace subclasses now have
        // a real earned-smelting ledger collector; orb-producing stations retain their pack-configurable tag.
        // Chests, anvils and other XP consumers still do not grow a misleading zero-valued bank (§4.10).
        boolean banks = vstorage.station.StationXp.banksAt(level, station, data, adopted.link().asLong());
        if (banks) {
            vstorage.station.StationXp.send(player, data, adopted.link().asLong());
        }
        this.beforeNativeStationOpen(player);
        java.util.OptionalInt opened = vstorage.station.StationSession.withCarried(
                player, () -> player.openMenu(adopted.provider()));
        if (opened.isPresent()) {
            vstorage.station.StationXp.watchFurnace(player, player.containerMenu);
            vstorage.station.StationPanel.send(player);
        } else {
            vstorage.station.StationSession.revoke(player);
        }
    }

    /** A hosted page uses the link on its host upgrade rather than a terminal held in a player hand. */
    protected @Nullable WirelessLink stationWirelessLink() {
        if (!this.wireless) {
            return null;
        }
        var link = vstorage.item.WirelessTerminalItem.linkHeldBy(this.player);
        return link != null ? link : this.player instanceof ServerPlayer serverPlayer
                ? vstorage.wireless.WirelessSession.of(serverPlayer) : null;
    }

    protected void beforeNativeStationOpen(ServerPlayer player) {}

    protected void onInlineStationSelected(ServerPlayer player) {}

    /** Releases station inputs through its native removed handler while leaving the host's cursor alone. */
    public void closeStationPage(ServerPlayer player) {
        this.closeInlineStation(player);
    }

    /** A successful recipe/page switch returns real manual inputs before native cleanup can give them away. */
    public void closeStationPageForSwitch(ServerPlayer player) {
        var level = this.serverLevel();
        var data = this.data();
        if (this.inlineStation != null && level != null && data != null)
            DisplacedInputs.returnStation(player, level, data, this.network(), this.inlineStation);
        this.closeInlineStation(player);
    }

    private void closeInlineStation(ServerPlayer player) {
        if (this.inlineStation == null) {
            return;
        }
        AbstractContainerMenu old = this.inlineStation;
        this.inlineStation = null;
        this.inlineStationPos = Long.MIN_VALUE;
        this.inlineLinkPos = Long.MIN_VALUE;
        this.inlineBlock = null;
        this.inlineStationTitle = "";
        old.setCarried(ItemStack.EMPTY);
        old.removed(player);
        vstorage.station.StationSession.revoke(player);
        PacketDistributor.sendToPlayer(player,
                new vstorage.network.payload.StationInlineSyncPayload(
                        this.containerId, Long.MIN_VALUE, "", "", List.of(), List.of()));
        PacketDistributor.sendToPlayer(player,
                new vstorage.network.payload.StationBankPayload(0, false, false));
    }

    private boolean inlineStillLinked() {
        ServerLevel level = this.serverLevel();
        NetworkGraphData data = this.data();
        if (this.inlineStation == null || level == null || data == null
                || !level.isLoaded(BlockPos.of(this.inlineStationPos))
                || level.getBlockState(BlockPos.of(this.inlineStationPos)).getBlock() != this.inlineBlock) {
            return false;
        }
        vstorage.station.StationLinks.Adopted adopted = vstorage.station.StationLinks.resolve(
                level, data, this.network(), BlockPos.of(this.inlineStationPos));
        return adopted != null && adopted.link().asLong() == this.inlineLinkPos;
    }

    /** Client builds matching vanilla menu for page rendering; server owns every resulting slot action. */
    public void applyInlineStation(vstorage.network.payload.StationInlineSyncPayload payload) {
        if (payload.menuType().isEmpty()) {
            this.inlineStation = null;
            this.inlineStationPos = Long.MIN_VALUE;
            this.inlineStationTitle = "";
            return;
        }
        if (this.inlineStation == null || this.inlineStationPos != payload.stationPos()) {
            MenuType<?> type = BuiltInRegistries.MENU.getValue(
                    Identifier.parse(payload.menuType()));
            if (type == null) {
                return;
            }
            this.inlineStation = this.createInlineClientMenu(type);
            this.inlineStationPos = payload.stationPos();
        }
        this.inlineStationTitle = payload.title();
        for (int i = 0; i < Math.min(payload.slots().size(), this.inlineStation.slots.size()); i++) {
            if (!(this.inlineStation.slots.get(i).container instanceof Inventory)) {
                this.inlineStation.setItem(i, this.inlineStation.getStateId(), payload.slots().get(i));
            }
        }
        for (int i = 0; i < payload.data().size(); i++) {
            this.inlineStation.setData(i, payload.data().get(i));
        }
        this.inlineStation.setCarried(this.getCarried());
        this.inlineStation.broadcastChanges();
    }

    public void applyInlineDelta(vstorage.network.payload.StationInlineDeltaPayload payload) {
        if (this.inlineStation == null || payload.stationPos() != this.inlineStationPos) {
            return;
        }
        if (payload.slot() >= 0 && payload.slot() < this.inlineStation.slots.size()) {
            if (!(this.inlineStation.slots.get(payload.slot()).container instanceof Inventory)) {
                this.inlineStation.setItem(payload.slot(), this.inlineStation.getStateId(), payload.stack());
            }
        }
        if (payload.dataId() >= 0) {
            this.inlineStation.setData(payload.dataId(), payload.value());
        }
        this.inlineStation.broadcastChanges();
    }

    protected AbstractContainerMenu createInlineClientMenu(MenuType<?> type) {
        return type.create(this.containerId, this.player.getInventory());
    }

    /** Embedded hosts have their own vanilla button handler, so page buttons need a separate trusted route. */
    public void handle(vstorage.network.payload.StationInlineButtonPayload payload) {
        ServerPlayer player = this.serverPlayer();
        if (player != null && this.stillValid(player) && this.inlineStation != null
                && payload.stationPos() == this.inlineStationPos && this.inlineStillLinked()) {
            this.inlineStation.clickMenuButton(player, payload.button());
            this.inlineStation.broadcastChanges();
            this.broadcastChanges();
        }
    }

    /** Station slots use their own indexes; terminal inventory clicks are mapped by player inventory index. */
    public void handle(vstorage.network.payload.StationInlineClickPayload payload) {
        ServerPlayer player = this.serverPlayer();
        boolean quickCraft = payload.input() == ContainerInput.QUICK_CRAFT;
        boolean supported = quickCraft || payload.input() == ContainerInput.PICKUP
                || payload.input() == ContainerInput.QUICK_MOVE || payload.input() == ContainerInput.CLONE;
        boolean validSlot = payload.slot() >= 0 && this.inlineStation != null
                && payload.slot() < this.inlineStation.slots.size();
        if (player == null || this.inlineStation == null || !this.stillValid(player)
                || payload.stationPos() != this.inlineStationPos || !this.inlineStillLinked()
                || !supported || (!validSlot && !(quickCraft && payload.slot() == -999))
                || payload.button() < 0 || payload.button() > (quickCraft ? 9 : 2)) {
            return;
        }
        // The station's own copy of the player inventory is reachable by index from this payload too, and its
        // slots are vanilla's — so the held terminal's is refused here as well as in clicked (§4.11).
        if (validSlot) {
            Slot stationSlot = this.inlineStation.slots.get(payload.slot());
            if (stationSlot.container instanceof Inventory
                    && this.isStationPlayerSlotLocked(stationSlot.getContainerSlot())) {
                return;
            }
        }
        this.clickInline(payload.slot(), payload.button(), payload.input(), player);
    }

    protected boolean isStationPlayerSlotLocked(int slot) {
        return slot == this.heldTerminalSlot && this.heldTerminalSlot >= 0;
    }

    public void handle(vstorage.network.payload.StationInlineRenamePayload payload) {
        ServerPlayer player = this.serverPlayer();
        if (player != null && this.stillValid(player) && payload.stationPos() == this.inlineStationPos
                && this.inlineStillLinked()
                && this.inlineStation instanceof net.minecraft.world.inventory.AnvilMenu anvil) {
            anvil.setItemName(payload.name());
            anvil.broadcastChanges();
        }
    }

    public void handle(vstorage.network.payload.StationInlineBeaconPayload payload) {
        ServerPlayer player = this.serverPlayer();
        if (player == null || !this.stillValid(player) || payload.stationPos() != this.inlineStationPos
                || !this.inlineStillLinked()
                || !(this.inlineStation instanceof net.minecraft.world.inventory.BeaconMenu beacon)) {
            return;
        }
        java.util.List<net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect>> effects =
                net.minecraft.world.level.block.entity.BeaconBlockEntity.BEACON_EFFECTS.stream()
                        .flatMap(List::stream).toList();
        if (payload.primary() < 0 || payload.primary() >= effects.size()
                || payload.secondary() < -1 || payload.secondary() >= effects.size()) {
            return;
        }
        beacon.updateEffects(java.util.Optional.of(effects.get(payload.primary())),
                payload.secondary() < 0 ? java.util.Optional.empty()
                        : java.util.Optional.of(effects.get(payload.secondary())));
        beacon.broadcastChanges();
    }

    public void clickInline(int slot, int button, ContainerInput input, Player player) {
        if (this.inlineStation == null) {
            return;
        }
        AbstractContainerMenu station = this.inlineStation;
        ServerLevel stationLevel = this.serverLevel();
        BlockPos stationPos = BlockPos.of(this.inlineStationPos);
        var before = stationLevel == null ? null : stationLevel.getBlockState(stationPos);
        station.setCarried(this.getCarried());
        if (player instanceof ServerPlayer serverPlayer
                && this.inlineStation instanceof net.minecraft.world.inventory.AbstractFurnaceMenu
                && slot == 2 && this.inlineStation.getSlot(2).hasItem()) {
            var open = vstorage.station.StationSession.of(serverPlayer);
            var level = this.serverLevel();
            if (open != null && level != null) vstorage.station.StationXp.send(serverPlayer,
                    NetworkGraphData.get(level), open.linkPos());
        }
        station.clicked(slot, button, input, player);
        this.setCarried(station.getCarried());
        // Anvil wear is the native operation's own block replacement, not a different workstation (§4.10).
        // The old exact-block guard closed the page as soon as an anvil chipped. Accept only the damage
        // successor produced during this click; arbitrary replacement and final break still invalidate it.
        if (this.inlineStation == station && station instanceof net.minecraft.world.inventory.AnvilMenu
                && before != null && before.getBlock() == this.inlineBlock
                && before.is(net.minecraft.tags.BlockTags.ANVIL)) {
            var damaged = net.minecraft.world.level.block.AnvilBlock.damage(before);
            if (damaged != null && stationLevel.getBlockState(stationPos).equals(damaged))
                this.inlineBlock = damaged.getBlock();
        }
        if (player instanceof ServerPlayer) {
            station.broadcastChanges();
            this.broadcastChanges();
        }
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player) {
        // First, ahead of the workstation forwarding below, because that forwarding is one of the two routes
        // this closes.
        if (this.movesHeldTerminal(slot, button, input)) {
            return;
        }
        if (player instanceof ServerPlayer serverPlayer && this.inlineStation != null
                && !this.inlineStillLinked()) {
            this.closeInlineStation(serverPlayer);
        }
        if (this.inlineStation != null && slot >= 0 && slot < this.slots.size()) {
            Slot terminalSlot = this.slots.get(slot);
            if (terminalSlot.container instanceof Inventory) {
                for (int i = 0; i < this.inlineStation.slots.size(); i++) {
                    Slot stationSlot = this.inlineStation.slots.get(i);
                    if (stationSlot.container instanceof Inventory
                            && stationSlot.getSlotIndex() == terminalSlot.getSlotIndex()) {
                        this.clickInline(i, button, input, player);
                        return;
                    }
                }
            } else if (this.crafting != null
                    && (this.crafting.isGridSlot(slot) || this.crafting.isResultSlot(slot))) {
                return;
            }
        }
        super.clicked(slot, button, input, player);
    }

    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
        if (player instanceof ServerPlayer serverPlayer && this.inlineStation != null
                && !this.inlineStillLinked()) {
            this.closeInlineStation(serverPlayer);
        }
        return this.inlineStation != null && this.inlineStation.clickMenuButton(player, buttonId);
    }

    private final class InlineSynchronizer implements ContainerSynchronizer {
        private final ServerPlayer player;

        private InlineSynchronizer(ServerPlayer player) {
            this.player = player;
        }

        @Override
        public void sendInitialData(AbstractContainerMenu menu, List<ItemStack> slots, ItemStack carried, int[] data) {
            List<Integer> values = new ArrayList<>(data.length);
            List<ItemStack> stationItems = new ArrayList<>(slots.size());
            for (int i = 0; i < slots.size(); i++) {
                stationItems.add(menu.slots.get(i).container instanceof Inventory
                        ? ItemStack.EMPTY : slots.get(i).copy());
            }
            for (int value : data) {
                values.add(value);
            }
            PacketDistributor.sendToPlayer(this.player,
                    new vstorage.network.payload.StationInlineSyncPayload(
                            TerminalMenu.this.containerId, TerminalMenu.this.inlineStationPos,
                            BuiltInRegistries.MENU.getKey(menu.getType()).toString(),
                            TerminalMenu.this.inlineStationTitle, stationItems, values));
        }

        @Override
        public void sendSlotChange(AbstractContainerMenu menu, int slot, ItemStack stack) {
            if (menu.slots.get(slot).container instanceof Inventory) {
                return; // TerminalMenu already synchronizes this exact player inventory.
            }
            PacketDistributor.sendToPlayer(this.player,
                    new vstorage.network.payload.StationInlineDeltaPayload(
                            TerminalMenu.this.containerId, TerminalMenu.this.inlineStationPos,
                            slot, stack.copy(), -1, 0));
        }

        @Override
        public void sendCarriedChange(AbstractContainerMenu menu, ItemStack stack) {
            // TerminalMenu's own carried slot is already synchronized by vanilla.
        }

        @Override
        public void sendDataChange(AbstractContainerMenu menu, int id, int value) {
            PacketDistributor.sendToPlayer(this.player,
                    new vstorage.network.payload.StationInlineDeltaPayload(
                            TerminalMenu.this.containerId, TerminalMenu.this.inlineStationPos,
                            -1, ItemStack.EMPTY, id, value));
        }

        @Override
        public RemoteSlot createSlot() {
            return new RemoteSlot() {
                private ItemStack previous = ItemStack.EMPTY;

                @Override
                public void force(ItemStack stack) { this.previous = stack.copy(); }

                @Override
                public void receive(net.minecraft.network.HashedStack stack) {}

                @Override
                public boolean matches(ItemStack stack) { return ItemStack.matches(this.previous, stack); }
            };
        }

    }

    // ------------------------------------------------------- the planner (§4.6)

    /** "How would I make this?" — answered in {@link TerminalCrafting}, which nothing moves. */
    public void handle(CraftQueryPayload payload) {
        TerminalCrafting.query(this, payload);
    }

    /** "Run it." Re-planned server-side before a single item moves. */
    public void handle(CraftStartPayload payload) {
        TerminalCrafting.start(this, payload);
    }

    // ---------------------------------------------------------- crafting (§4.5)

    /**
     * The grid changed, so the result is re-resolved.
     *
     * <p>Called by the crafting container itself on every edit, which is also what a JEI transfer goes through
     * — so filling the grid from a recipe and filling it by hand cannot end up with different results.
     */
    @Override
    public void slotsChanged(net.minecraft.world.Container container) {
        super.slotsChanged(container);
        ServerLevel level = this.serverLevel();
        if (this.crafting != null && level != null) {
            this.crafting.recipeChanged(level);
        }
    }

    /**
     * Closing a Crafting Terminal hands the grid to the block, or to the network if there is no block.
     *
     * <p>A terminal in a wall remembers; a wireless one cannot, so its grid goes back to the network, then the
     * player, then the floor (§5.6) exactly as before. Either way nothing is left anywhere it can be lost.
     */
    @Override
    public void removed(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            this.closeInlineStation(serverPlayer);
        }
        super.removed(player);
        // The client has a mirror of the grid, never ownership of its items. Calling returnContents there
        // inserted those displayed stacks into the local inventory without a server transaction, creating
        // phantom items after close/reopen. Vanilla's own close path has the same ServerPlayer gate (§5.6).
        if (this.crafting == null || !(player instanceof ServerPlayer)) {
            return;
        }
        if (this.craftingBlock() instanceof CraftingTerminalBlockEntity terminal) {
            terminal.storeGrid(this.crafting.snapshot());
            this.crafting.forget();
        } else {
            this.crafting.returnContents(this.serverLevel(), this.data(), this.network());
        }
    }

    /**
     * The Clear button under the 3×3 (§4.5).
     *
     * <p>Now that the grid persists, emptying it has to be something a player can ask for; before, closing the
     * screen was the way. Same destination as the old close: the network, then the pack, then the floor.
     */
    private void clearGrid(ServerPlayer player, ServerLevel level, NetworkGraphData data) {
        if (this.crafting != null && this.crafting.clearToNetwork(level, data, this.network())) {
            level.playSound(
                    null,
                    player.blockPosition(),
                    net.minecraft.sounds.SoundEvents.ITEM_PICKUP,
                    net.minecraft.sounds.SoundSource.PLAYERS,
                    0.4F,
                    1.4F);
        }
    }

    /**
     * §4.5's Refill button: the 3×3's occupied slots topped up from the network.
     *
     * <p>Server-side like every other terminal action, because what it can take is the network's business and a
     * client that decided for itself would be a client that could take a reserve it was refused.
     */
    private void refillGrid(ServerPlayer player, ServerLevel level, NetworkGraphData data) {
        if (this.crafting == null) {
            return;
        }
        this.crafting.topUpFromNetwork(level, data, this.network());
        level.playSound(
                null,
                player.blockPosition(),
                net.minecraft.sounds.SoundEvents.ITEM_PICKUP,
                net.minecraft.sounds.SoundSource.PLAYERS,
                0.4F,
                1.2F);
    }

    /** The result slot is not a place a shift-click may gather into, exactly as in a crafting table. */
    @Override
    public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
        return (this.crafting == null || !this.crafting.isResultSlot(target.index))
                && super.canTakeItemForPickAll(carried, target);
    }

    /**
     * Adds one of the crafting section's slots.
     *
     * <p>{@code addSlot} is protected on vanilla's menu, so the grid — which is a field rather than a subclass —
     * cannot call it. One package-visible line beats making the grid a subclass of the menu it belongs to.
     */
    void addCraftSlot(Slot slot) {
        this.addSlot(slot);
    }

    /**
     * Fills the crafting grid from a JEI recipe transfer (§9.3).
     *
     * <p>Everything the client said is re-checked: that this terminal even has a grid, that the payload names
     * nine slots, and — inside the grid — that every named item is really in the player's inventory or on the
     * network. A transfer that cannot be completed leaves the grid exactly as it was.
     */
    public void handle(vstorage.network.payload.RecipeTransferPayload payload) {
        ServerPlayer player = this.serverPlayer();
        ServerLevel level = this.serverLevel();
        NetworkGraphData data = this.data();
        if (player == null
                || level == null
                || data == null
                || this.crafting == null
                || !this.stillValid(player)
                || payload.slots().size() != vstorage.network.payload.RecipeTransferPayload.SLOT_COUNT) {
            return;
        }

        this.crafting.fillForTransfer(
                level, data, this.network(), payload.slots(), payload.maxTransfer() ? 64 : 1);
    }

    /** The 3x3 and its result, or {@code null}. Package-visible: the JEI transfer handler writes into it. */
    @Nullable NetworkCraftingGrid craftingGrid() {
        return this.crafting;
    }

    /** The physical inputs, excluding the generated result and the player's equipment. */
    public boolean isCraftInputSlot(int slot) {
        return this.crafting != null && this.crafting.isGridSlot(slot);
    }

    // ----------------------------------------------------------- vanilla slots

    /**
     * Shift-clicking an inventory slot deposits it into the network (§7).
     *
     * <p>Always returns empty, which stops vanilla's repeat loop after one pass. The routing already moved as
     * much as it could in one call, so a second pass would only re-run the same decision.
     */
    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        Slot slot = this.slots.get(slotIndex);
        // mayPickup as well as hasItem: vanilla asks it before calling this, but an inventory mod calling this
        // directly may not, and a deposit here is the one move that puts a held Wireless Terminal in the network.
        if (!slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }

        ServerLevel level = this.serverLevel();
        NetworkGraphData data = this.data();
        if (level == null || data == null) {
            return ItemStack.EMPTY;
        }

        // §4.5 — shift-clicking the result crafts one output stack. Handled before the deposit
        // path below, and it has to be: depositing a result slot would hand the network a crafted item without
        // consuming a single ingredient.
        if (this.crafting != null && this.crafting.isResultSlot(slotIndex)) {
            this.crafting.craftBulk(level, data, this.network(), false);
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        NetworkRouter.Result result = NetworkRouter.insert(
                level, data, this.network(), ItemResource.of(stack), stack.getCount(), false);

        int consumed = result.moved() + result.voided();
        if (consumed > 0) {
            slot.setByPlayer(stack.copyWithCount(stack.getCount() - consumed));
            slot.setChanged();
            // §7 — a shift-click is a deposit like any other and gets the same trail.
            RoutingParticles.deposit(level, this.pos.asLong(), result.plan(), ItemResource.of(stack));
        }
        return ItemStack.EMPTY;
    }
}
