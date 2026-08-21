package vstorage.block.entity;

import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;
import vstorage.crafting.CraftingUpgrade;
import vstorage.crafting.UpgradeSet;
import vstorage.item.CraftingUpgradeItem;
import vstorage.menu.ArtisanBenchMenu;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.PackedPos;
import vstorage.registry.VSBlockEntities;

/**
 * The Artisan Bench's upgrade slots (OVERVIEW §4.6).
 *
 * <p>Does not tick, and holds nothing but the upgrades. The planner and its jobs live on the network side; this
 * block is the <em>statement</em> that the network may craft at all, and the slots are what it may do while
 * crafting.
 *
 * <p><b>One slot per upgrade, in enum order.</b> The third test round asked for it and it is plainly right:
 * four anonymous slots for five upgrades meant a player could fill the bench with three Speed Upgrades and then
 * be unable to fit the Sub-recipe Upgrade that decides whether the planner works at all, with nothing on the
 * screen to say so. Now slot <i>n</i> takes upgrade <i>n</i> and nothing else, the screen draws a dim ghost of
 * what belongs there, and Speed's slot holds the three that stack. "Capacity 4" was never a budget anybody
 * chose; it was the number of slots that happened to be drawn.
 *
 * <p><b>The upgrades are not exposed as an item capability.</b> Every other inventory in this mod wants to be
 * reachable — a rack joins a cluster, a chest is the whole point — but an upgrade slot reached by a hopper would
 * mean a network could reconfigure itself, and an Export Node pointed at a bench would strip it. So the slots
 * live in a plain container the block never advertises, and the only way in is the screen.
 */
public class ArtisanBenchBlockEntity extends BlockEntity implements MenuProvider {
    /** One per {@link CraftingUpgrade}, indexed by its ordinal. */
    public static final int SLOTS = CraftingUpgrade.all().length;

    /**
     * The slots.
     *
     * <p>Subclassed only to forward {@code setChanged} to the block entity: 26.2's {@code SimpleContainer} has
     * no listener hook, and a bench whose upgrades were not saved until something else marked the chunk dirty
     * would lose them on the next unload.
     */
    private final SimpleContainer upgrades = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            ArtisanBenchBlockEntity.this.setChanged();
        }
    };

    public ArtisanBenchBlockEntity(BlockPos pos, BlockState state) {
        super(VSBlockEntities.ARTISAN_BENCH.get(), pos, state);
    }

    /** The slots, for the menu and for dropping them when the block breaks. */
    public Container upgradeSlots() {
        return this.upgrades;
    }

    /**
     * What this one bench can do.
     *
     * <p>Read from the slots each time rather than cached: the set is four {@code instanceof} checks, the slots
     * change only when a player edits them, and a cache of this would be a second thing to invalidate for no
     * measurable gain.
     */
    public UpgradeSet upgrades() {
        UpgradeSet set = UpgradeSet.NONE;
        for (int slot = 0; slot < SLOTS; slot++) {
            ItemStack stack = this.upgrades.getItem(slot);
            if (stack.getItem() instanceof CraftingUpgradeItem upgrade) {
                set = set.plus(upgrade.upgrade(), stack.getCount());
            }
        }
        return set;
    }

    /**
     * Which upgrade one slot is for. Slot order is {@link CraftingUpgrade}'s own, so there is nothing to keep
     * in step: the enum is the layout.
     */
    public static CraftingUpgrade upgradeForSlot(int slot) {
        return CraftingUpgrade.all()[Math.clamp(slot, 0, SLOTS - 1)];
    }

    /**
     * Whether this bench would accept an upgrade in a given slot.
     *
     * <p>Two refusals, and both are about the slot telling the truth. <b>The wrong kind</b>, because a slot is
     * labelled with a ghost of what it takes and a slot that then accepted something else would be lying. And
     * <b>more than {@link CraftingUpgrade#maxUseful}</b>, because a second Sub-recipe Upgrade does nothing at
     * all, and a slot holding an upgrade that does nothing is a slot the player thinks is working.
     */
    public boolean accepts(ItemStack stack, int slot) {
        if (!(stack.getItem() instanceof CraftingUpgradeItem item)) {
            return false;
        }
        CraftingUpgrade upgrade = item.upgrade();
        if (slot < 0 || slot >= SLOTS || upgradeForSlot(slot) != upgrade) {
            return false;
        }
        return this.upgrades.getItem(slot).getCount() < upgrade.maxUseful();
    }

    /**
     * Drops the upgrades where the bench stood, and empties the slots.
     *
     * <p>Called from {@code playerWillDestroy} rather than only from the removal hook. The third round reported
     * the upgrades not dropping, and the removal hook is the wrong place to be sure from: by the time it runs the
     * block is already gone, so whether the block entity is still reachable depends on the path that took the
     * block away. {@code playerWillDestroy} runs while the bench is still standing, which is the one moment the
     * container is certainly there. {@link net.minecraft.world.Containers#dropContents} clears as it drops, so
     * the removal hook running afterwards finds nothing left to duplicate.
     */
    public void dropUpgrades(ServerLevel level) {
        Containers.dropContents(level, this.worldPosition, this.upgrades);
    }

    // ------------------------------------------------------------ the network

    /**
     * Every bench on a network, pooled (§4.6).
     *
     * <p>Benches are {@code TERMINAL}-kind nodes like every other access block, so they are found by walking the
     * network's access blocks — a list measured in tens, not in clusters — rather than by keeping a fourth
     * position set. An unloaded bench contributes nothing and is never a reason to load a chunk (§3.3).
     */
    public static UpgradeSet networkUpgrades(ServerLevel level, NetworkGraphData data, int network) {
        UpgradeSet set = UpgradeSet.NONE;
        LongList terminals = data.wiring().terminalsIn(network);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < terminals.size(); i++) {
            long packed = terminals.getLong(i);
            cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            if (level.isLoaded(cursor)
                    && level.getBlockEntity(cursor) instanceof ArtisanBenchBlockEntity bench) {
                set = set.merge(bench.upgrades());
            }
        }
        return set;
    }

    /** Whether the network has a bench at all, which is what puts a Craft button on its terminals (§4.6). */
    public static boolean hasBench(ServerLevel level, NetworkGraphData data, int network) {
        LongList terminals = data.wiring().terminalsIn(network);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < terminals.size(); i++) {
            long packed = terminals.getLong(i);
            cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            if (level.isLoaded(cursor)
                    && level.getBlockEntity(cursor) instanceof ArtisanBenchBlockEntity) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------- menu

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.vstorage.artisan_bench");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new ArtisanBenchMenu(containerId, inventory, this.getBlockPos(), this);
    }

    // ------------------------------------------------------------ persistence

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, this.upgrades.getItems());
    }

    /**
     * Reads the slots back, re-bucketing anything that is in the wrong one.
     *
     * <p>Slots used to be untyped, so a save written before that changed has its upgrades wherever they happened
     * to be dropped. Sorting them on load is a few lines and means an existing bench keeps working rather than
     * showing five upgrades none of its slots will accept.
     */
    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, items);
        for (int slot = 0; slot < SLOTS; slot++) {
            this.upgrades.setItem(slot, ItemStack.EMPTY);
        }
        for (ItemStack stack : items) {
            if (!(stack.getItem() instanceof CraftingUpgradeItem item)) {
                continue;
            }
            int slot = item.upgrade().ordinal();
            ItemStack existing = this.upgrades.getItem(slot);
            int room = item.upgrade().maxUseful() - existing.getCount();
            if (room > 0) {
                this.upgrades.setItem(
                        slot, stack.copyWithCount(existing.getCount() + Math.min(room, stack.getCount())));
            }
        }
    }
}
