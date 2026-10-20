package vstorage.compat.sophisticated;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeContainerType;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeContainer;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeWrapper;
import vstorage.network.NetworkGraphData;
import vstorage.routing.NetworkRouter;
import vstorage.wireless.WirelessReach;

/**
 * The menu-side half of the Backpack Terminal Upgrade (OVERVIEW §9.1).
 *
 * <p>Core's crafting container supplies nine persistent inputs, a real result slot, recipe handling and JEI's
 * crafting interface. Network entries remain virtual so menu sync stays bounded by fifteen crafting/equipment slots rather
 * than the size of the network. Width and crafting preferences use Core's settings channel; network operations
 * use our authenticated payload path and recheck wireless reach on the server.
 */
public class BackpackTerminalContainer extends CraftingUpgradeContainer {

    private static final String COLUMNS = "columns";
    private static final String ROWS = "rows";
    private static final String CRAFT_MAX = "craftMax";
    private boolean maximumCraft;
    private @org.jspecify.annotations.Nullable BackpackWorkstationMenu workstations;

    public BackpackTerminalContainer(
            Player player,
            int upgradeContainerId,
            CraftingUpgradeWrapper wrapper,
            UpgradeContainerType<CraftingUpgradeWrapper, CraftingUpgradeContainer> type) {
        super(player, upgradeContainerId, wrapper, type);
        EquipmentSlot[] armour = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        Identifier[] outlines = {InventoryMenu.EMPTY_ARMOR_SLOT_HELMET, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
                InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS};
        for (int i = 0; i < armour.length; i++) {
            this.slots.add(new ArmorSlot(player.getInventory(), player, armour[i],
                    armour[i].getIndex(Inventory.INVENTORY_SIZE), -2000, 0, outlines[i]));
        }
        this.slots.add(new Slot(player.getInventory(), Inventory.SLOT_OFFHAND, -2000, 0) {
            @Override
            public void setByPlayer(ItemStack stack, ItemStack previous) {
                player.onEquipItem(EquipmentSlot.OFFHAND, previous, stack);
                super.setByPlayer(stack, previous);
            }

            @Override
            public Identifier getNoItemIcon() {
                return InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
            }
        });
    }

    @Override
    public boolean mergeIntoStorageFirst(Slot slot) {
        return !(slot.container instanceof Inventory) && super.mergeIntoStorageFirst(slot);
    }

    @Override
    public void handlePacket(CompoundTag tag) {
        super.handlePacket(tag);
        tag.getInt(COLUMNS).ifPresent(columns -> this.getUpgradeWrapper().setColumns(columns));
        tag.getInt(ROWS).ifPresent(rows -> this.getUpgradeWrapper().setRows(rows));
        if (tag.getBoolean(CRAFT_MAX).orElse(false) && this.getPlayer() instanceof ServerPlayer player
                && player.containerMenu instanceof net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase<?> owner
                && this.isOpen() && owner.stillValid(player) && owner.getCarried().isEmpty()
                && (this.workstations == null || this.workstations.inlineStation() == null)) {
            this.maximumCraft = true;
            try {
                owner.clicked(this.getSlots().get(9).index, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, player);
                owner.broadcastChanges();
            } finally {
                this.maximumCraft = false;
            }
        }
    }

    /** Keep Core's native consumption, destination preference, remainders and refill path. */
    @Override
    public int getRepeatedQuickMoveLimit(Slot slot, ItemStack transferredStack) {
        if (slot == this.getSlots().get(9)) return Math.max(1, vstorage.crafting.ShiftCrafting.limit(
                transferredStack.getCount(), transferredStack.getMaxStackSize(), this.maximumCraft));
        return super.getRepeatedQuickMoveLimit(slot, transferredStack);
    }

    public void craftMaximum() {
        this.sendDataToServer(() -> {
            var tag = new CompoundTag();
            tag.putBoolean(CRAFT_MAX, true);
            return tag;
        });
    }

    @Override
    public BackpackTerminalUpgradeWrapper getUpgradeWrapper() {
        return (BackpackTerminalUpgradeWrapper) super.getUpgradeWrapper();
    }

    /** How many item columns the strip should draw, or {@code 0} for "decide from the screen". */
    public int columns() {
        return this.getUpgradeWrapper().columns();
    }

    /**
     * Stores a new width.
     *
     * <p>Applied locally as well as sent, so the strip redraws on the click rather than on the round trip. The
     * server clamps and is the truth; this is only what the player sees while the packet is in flight.
     */
    public void setColumns(int columns) {
        this.getUpgradeWrapper().setColumns(columns);
        this.sendDataToServer(() -> {
            CompoundTag tag = new CompoundTag();
            tag.putInt(COLUMNS, columns);
            return tag;
        });
    }

    public int rows() {
        return this.getUpgradeWrapper().rows();
    }

    /** Lazy because Core constructs an upgrade container before its owner becomes the player's open menu. */
    @org.jspecify.annotations.Nullable BackpackWorkstationMenu workstations(net.minecraft.world.inventory.AbstractContainerMenu owner) {
        var link = this.getUpgradeWrapper().link();
        if (link == null) {
            return null;
        }
        if (this.workstations != null && !this.workstations.linkedTo(link)) {
            if (this.getPlayer() instanceof ServerPlayer player) this.workstations.closeStationPage(player);
            this.workstations = null;
        }
        if (this.workstations == null) {
            this.workstations = new BackpackWorkstationMenu(owner, this, link);
        }
        return this.workstations;
    }

    /** Send both axes together so dragging the full terminal's grip does not reopen the backpack menu. */
    public void setGridSize(int columns, int rows) {
        this.getUpgradeWrapper().setColumns(columns);
        this.getUpgradeWrapper().setRows(rows);
        this.sendDataToServer(() -> {
            CompoundTag tag = new CompoundTag();
            tag.putInt(COLUMNS, columns);
            tag.putInt(ROWS, rows);
            return tag;
        });
    }

    /** Button operations use real slots, so Core re-resolves the result and persists every changed input. */
    public void manageGrid(ServerPlayer player, boolean clear) {
        var link = this.getUpgradeWrapper().link();
        if (link == null) {
            return;
        }
        var reach = WirelessReach.resolve(player.level(), link, player);
        ServerLevel level = WirelessReach.networkLevel(player.level(), link);
        if (!reach.connected() || level == null) {
            return;
        }
        var data = NetworkGraphData.get(level);
        for (int i = 0; i < 9; i++) {
            var slot = this.getSlots().get(i);
            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) {
                continue;
            }
            if (clear) {
                var inserted = NetworkRouter.insert(level, data, reach.network(), ItemResource.of(stack),
                        stack.getCount(), false);
                int left = stack.getCount() - inserted.moved() - inserted.voided();
                slot.set(left == 0 ? ItemStack.EMPTY : stack.copyWithCount(left));
            } else {
                int wanted = stack.getMaxStackSize() - stack.getCount();
                if (wanted > 0) {
                    var taken = NetworkRouter.extract(level, data, reach.network(), ItemResource.of(stack),
                            wanted, player.blockPosition().asLong(), false, false);
                    if (taken.moved() > 0) {
                        slot.set(stack.copyWithCount(stack.getCount() + taken.moved()));
                    }
                }
            }
        }
    }
}
