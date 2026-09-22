package vstorage.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.ArtisanBenchBlockEntity;
import vstorage.crafting.CraftingUpgrade;
import vstorage.crafting.UpgradeSet;
import vstorage.item.CraftingUpgradeItem;
import vstorage.registry.VSMenus;
import vstorage.settings.TerminalGeometry;

/**
 * The Artisan Bench's upgrade slots (OVERVIEW §4.6).
 *
 * <p>One real slot per upgrade and the player's inventory, and nothing else — no delta stream, no periodic
 * resend, no item list. The bench is a form with five answers on it, and vanilla's slot protocol already syncs
 * five slots perfectly well.
 *
 * <p>The client gets a container of its own rather than the block entity's, because a block entity is a server
 * object; vanilla's slot syncing then fills it. That is the same shape every vanilla machine menu uses.
 */
public class ArtisanBenchMenu extends AbstractNetworkMenu {
    public static final int IMAGE_WIDTH = 176;

    /** The inner margin of both cards. Five: at 176 pixels wide, nine slots and their well leave no more. */
    public static final int CARD_PAD = 5;

    /**
     * The well the four effect rows sit in, and the queue line under it.
     *
     * <p>They used to be four bare sentences on the panel, pushed down from 84 to clear the inventory — "the
     * lines were correct and unreadable" is the third round's note about the version before that. A well and a
     * state chip per row is what makes them scannable: the sentence explains, the chip is the answer.
     */
    public static final int EFFECTS_TOP = 58;

    public static final int EFFECT_ROW_HEIGHT = 11;

    public static final int EFFECTS_HEIGHT = 4 * EFFECT_ROW_HEIGHT + 4;

    /** The queue line: what this bench is doing right now, which its own screen never said. */
    public static final int QUEUE_Y = EFFECTS_TOP + EFFECTS_HEIGHT + 4;

    public static final int CARD_HEIGHT = QUEUE_Y + 9 + CARD_PAD;

    public static final int INVENTORY_TOP =
            CARD_HEIGHT + TerminalGeometry.GAP + TerminalGeometry.inventorySlotsTop(CARD_PAD);

    public static final int IMAGE_HEIGHT =
            CARD_HEIGHT + TerminalGeometry.GAP + TerminalGeometry.inventoryCardHeight(CARD_PAD);

    /** Where the upgrade slots sit, panel-relative. Shared with the screen so the frame cannot drift. */
    public static final int SLOTS_LEFT = (IMAGE_WIDTH - ArtisanBenchBlockEntity.SLOTS * 18) / 2;

    public static final int SLOTS_TOP = 34;

    private final Container upgrades;

    /**
     * Jobs running on this network (§4.6), synced by vanilla's own container-data mechanism.
     *
     * <p>Every player's, not the reader's — the bench is the network's and a job somebody else queued is every
     * bit as much a reason its slots are busy. The Hub's Diagnostics tab counts them the same way.
     */
    private final net.minecraft.world.inventory.ContainerData jobCount =
            new net.minecraft.world.inventory.SimpleContainerData(1);

    /** The bench itself, server side only. The client reasons from the slots vanilla syncs into {@link #upgrades}. */
    private final @Nullable ArtisanBenchBlockEntity bench;

    public ArtisanBenchMenu(
            int containerId, Inventory inventory, BlockPos pos, @Nullable ArtisanBenchBlockEntity bench) {
        super(
                VSMenus.ARTISAN_BENCH.get(),
                containerId,
                inventory,
                pos,
                TerminalGeometry.inventorySlotsLeft(CARD_PAD),
                INVENTORY_TOP);
        this.bench = bench;
        // §4.6 — how many jobs are running on this network, through vanilla's own int-syncing rather than a
        // payload of our own: one number that changes rarely is exactly what data slots are for, and a packet
        // would have been a second protocol to keep in step with the menu's lifetime.
        this.addDataSlots(this.jobCount);
        this.upgrades = bench != null ? bench.upgradeSlots() : new SimpleContainer(ArtisanBenchBlockEntity.SLOTS);

        for (int index = 0; index < ArtisanBenchBlockEntity.SLOTS; index++) {
            this.addSlot(new UpgradeSlot(this.upgrades, index, SLOTS_LEFT + index * 18, SLOTS_TOP));
        }
    }

    public ArtisanBenchMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(containerId, inventory, buffer.readBlockPos(), null);
    }

    /** How many crafting jobs are running on this bench's network. Zero on a network with no scheduler yet. */
    public int jobs() {
        return this.jobCount.get(0);
    }

    /**
     * Recounts the jobs once a tick, alongside the slot sync vanilla is already doing.
     *
     * <p>Cheap enough to do every tick — it is a walk of the jobs that exist, and a network with none does no
     * work at all (§10) — and it has to be here rather than on a timer, because {@code broadcastChanges} is
     * what actually sends a changed data slot.
     */
    @Override
    public void broadcastChanges() {
        vstorage.network.NetworkGraphData data = this.data();
        if (data != null) {
            int count = 0;
            for (vstorage.crafting.CraftingJobs.Job ignored : data.jobs().jobsOn(data, this.network())) {
                count++;
            }
            this.jobCount.set(0, count);
        }
        super.broadcastChanges();
    }

    /**
     * What the bench currently amounts to, for the screen's summary lines.
     *
     * <p>Derived from the slots on both sides, so the client's answer and the server's are the same computation
     * over the same four items rather than a number that had to be synced.
     */
    public UpgradeSet upgrades() {
        UpgradeSet set = UpgradeSet.NONE;
        for (int index = 0; index < ArtisanBenchBlockEntity.SLOTS; index++) {
            ItemStack stack = this.upgrades.getItem(index);
            if (stack.getItem() instanceof CraftingUpgradeItem upgrade) {
                set = set.plus(upgrade.upgrade(), stack.getCount());
            }
        }
        return set;
    }

    /**
     * Shift-click moves an upgrade in from the inventory, or back out again.
     *
     * <p>Deliberately not the terminal's "deposit into the network" behaviour: this screen is about four slots in
     * front of you, and shift-clicking an upgrade into the network would be the opposite of what the gesture
     * plainly means here.
     */
    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        Slot slot = this.slots.get(slotIndex);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        int firstUpgradeSlot = 36;

        if (slotIndex < firstUpgradeSlot) {
            if (!this.moveItemStackTo(stack, firstUpgradeSlot, this.slots.size(), false)) {
                return ItemStack.EMPTY;
            }
        } else if (!this.moveItemStackTo(stack, 0, firstUpgradeSlot, true)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    /** A slot that takes exactly one kind of upgrade, and no more of it than does something (§4.6). */
    private final class UpgradeSlot extends Slot {
        private UpgradeSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        /** The upgrade this slot is for, which is also what the screen draws a ghost of. */
        private CraftingUpgrade upgrade() {
            return ArtisanBenchBlockEntity.upgradeForSlot(this.getContainerSlot());
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            // Client side there is no bench to ask, so the same rule is applied over the synced slots. The
            // server's answer is the one that counts; this one only stops the cursor looking as if it worked.
            if (ArtisanBenchMenu.this.bench != null) {
                return ArtisanBenchMenu.this.bench.accepts(stack, this.getContainerSlot());
            }
            return stack.getItem() instanceof CraftingUpgradeItem item && item.upgrade() == this.upgrade();
        }

        @Override
        public int getMaxStackSize() {
            // As many as change anything: three for Speed, one for the rest. A count beyond that is refused
            // rather than accepted and ignored, so what the slot holds is what the bench is doing.
            return this.upgrade().maxUseful();
        }
    }
}
