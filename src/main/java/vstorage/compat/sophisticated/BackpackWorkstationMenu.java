package vstorage.compat.sophisticated;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import vstorage.menu.TerminalMenu;
import vstorage.settings.TerminalLayout;
import vstorage.wireless.WirelessLink;
import vstorage.wireless.WirelessReach;

/**
 * Reuses the terminal's native workstation delegation inside an existing backpack menu (OVERVIEW §9.1).
 *
 * <p><b>This is never opened as a second menu.</b> Its player slots are only the terminal delegate's bounded
 * bookkeeping. The backpack remains the active menu and owns both cursor and inventory synchronization;
 * the upgrade continues to own its persistent crafting inputs. Only the selected workstation is ticked.
 */
final class BackpackWorkstationMenu extends TerminalMenu {
    private final AbstractContainerMenu owner;
    private final BackpackTerminalContainer upgrade;
    private final WirelessLink link;
    private int pendingButton = -1;

    boolean linkedTo(WirelessLink link) { return this.link.equals(link); }

    @Override
    protected boolean isStationPlayerSlotLocked(int index) {
        return this.owner.slots.stream().anyMatch(slot -> slot.container == this.player.getInventory()
                && slot.getContainerSlot() == index && !slot.mayPickup(this.player));
    }

    int consumeButton() {
        int button = this.pendingButton;
        this.pendingButton = -1;
        return button;
    }

    @Override
    protected AbstractContainerMenu createInlineClientMenu(MenuType<?> type) {
        var inventory = this.player.getInventory();
        // Native screens select their button through the menu before sending vanilla's packet. Capture that
        // exact accepted id, including scrolled recipe offsets, instead of maintaining a second hit map.
        if (type == MenuType.STONECUTTER) {
            return new net.minecraft.world.inventory.StonecutterMenu(this.containerId, inventory) {
                @Override public boolean clickMenuButton(Player player, int button) {
                    boolean accepted = super.clickMenuButton(player, button);
                    if (accepted) BackpackWorkstationMenu.this.pendingButton = button;
                    return accepted;
                }
            };
        }
        if (type == MenuType.LOOM) {
            return new net.minecraft.world.inventory.LoomMenu(this.containerId, inventory) {
                @Override public boolean clickMenuButton(Player player, int button) {
                    boolean accepted = super.clickMenuButton(player, button);
                    if (accepted) BackpackWorkstationMenu.this.pendingButton = button;
                    return accepted;
                }
            };
        }
        if (type == MenuType.ENCHANTMENT) {
            return new net.minecraft.world.inventory.EnchantmentMenu(this.containerId, inventory) {
                @Override public boolean clickMenuButton(Player player, int button) {
                    boolean accepted = super.clickMenuButton(player, button);
                    if (accepted) BackpackWorkstationMenu.this.pendingButton = button;
                    return accepted;
                }
            };
        }
        return super.createInlineClientMenu(type);
    }

    BackpackWorkstationMenu(AbstractContainerMenu owner, BackpackTerminalContainer upgrade, WirelessLink link) {
        super(owner.containerId, upgrade.getPlayer().getInventory(), link.pos(), TerminalLayout.DEFAULT,
                false, true, link.dimension(), true);
        this.owner = owner;
        this.upgrade = upgrade;
        this.link = link;
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.owner == null || player.containerMenu != this.owner || !this.upgrade.isOpen()
                || !this.owner.stillValid(player)) {
            return false;
        }
        var link = this.upgrade.getUpgradeWrapper().link();
        return this.link.equals(link)
                && this.owner instanceof net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase<?> storage
                && storage.getUpgradeContainers().values().contains(this.upgrade)
                && (!(player instanceof ServerPlayer serverPlayer)
                        || WirelessReach.resolve(serverPlayer.level(), link, player).connected());
    }

    @Override
    public ItemStack getCarried() {
        return this.owner == null ? super.getCarried() : this.owner.getCarried();
    }

    @Override
    public void setCarried(ItemStack stack) {
        if (this.owner == null) {
            super.setCarried(stack);
        } else {
            this.owner.setCarried(stack);
        }
    }

    @Override
    public void broadcastChanges() {
        // The host already syncs inventory and network contents; a second TerminalMenu scan would duplicate it.
        if (this.owner != null) {
            this.tickInlineStation();
            this.owner.broadcastChanges();
        }
    }

    @Override
    protected WirelessLink stationWirelessLink() {
        return this.upgrade.getUpgradeWrapper().link();
    }

    @Override
    protected void beforeNativeStationOpen(ServerPlayer player) {
        vstorage.station.StationSession.keepAcrossMenuSwitch(player);
    }

    @Override
    protected void onInlineStationSelected(ServerPlayer player) {
        SophisticatedHooks.trackPage(player, this);
    }
}
