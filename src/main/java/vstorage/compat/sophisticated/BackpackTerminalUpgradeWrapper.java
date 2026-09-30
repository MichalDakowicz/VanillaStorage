package vstorage.compat.sophisticated;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeWrapper;
import org.jspecify.annotations.Nullable;
import vstorage.network.NetworkGraphData;
import vstorage.registry.VSDataComponents;
import vstorage.settings.TerminalLayout;
import vstorage.routing.NetworkRouter;
import vstorage.wireless.WirelessLink;
import vstorage.wireless.WirelessReach;

/**
 * The installed Backpack Terminal Upgrade's state (OVERVIEW §9.1).
 *
 * <p>The hub link, grid dimensions and Core's nine crafting inputs all live in components on the upgrade
 * stack. An upgrade in an unloaded backpack is only an item stack, so this keeps ingredients across closing,
 * removal and reload without introducing a second inventory owner.
 *
 * <p>The wrapper is therefore a view over that stack, created fresh whenever Sophisticated builds one, and every
 * write goes back through {@link #save()} so the stack in the pack is the truth rather than a copy of it.
 *
 * <p><b>No ticking of any kind.</b> {@code ITickableUpgrade} is deliberately not implemented: a terminal strip is
 * a screen, and a screen that is not open should cost a backpack in your inventory precisely nothing (§10). The
 * strip asks the server when it is looking; nothing asks on its behalf when it is not.
 */
public class BackpackTerminalUpgradeWrapper extends CraftingUpgradeWrapper {

    /** Maximum network-grid columns, shared with the standalone terminal. */
    public static final int MAX_COLUMNS = TerminalLayout.MAX_COLUMNS;

    public BackpackTerminalUpgradeWrapper(
            IStorageWrapper storageWrapper, ItemStack upgrade, Consumer<ItemStack> upgradeSaveHandler) {
        super(storageWrapper, upgrade, upgradeSaveHandler);
    }

    /** Which hub this upgrade points at, or {@code null} if it has never been pointed at one. */
    public @Nullable WirelessLink link() {
        return this.upgrade.get(VSDataComponents.WIRELESS_LINK.get());
    }

    /** How many item columns the player asked for, or {@code 0} meaning "decide from the screen". */
    public int columns() {
        return this.upgrade.getOrDefault(VSDataComponents.STRIP_COLUMNS.get(), 0);
    }

    /**
     * Stores a column preference.
     *
     * <p>Clamped here rather than trusted, because dimensions arrive from a client. The server stores only a
     * supported preference; the client then fits it to the available space beside its current backpack.
     */
    public void setColumns(int columns) {
        this.upgrade.set(VSDataComponents.STRIP_COLUMNS.get(), columns == 0 ? 0
                : Math.clamp(columns, TerminalLayout.MIN_COLUMNS, MAX_COLUMNS));
        this.save();
    }

    public int rows() {
        return this.upgrade.getOrDefault(VSDataComponents.STRIP_ROWS.get(), 0);
    }

    public void setRows(int rows) {
        this.upgrade.set(VSDataComponents.STRIP_ROWS.get(), rows == 0 ? 0
                : Math.clamp(rows, TerminalLayout.MIN_ROWS, TerminalLayout.MAX_ROWS));
        this.save();
    }

    /** Results go to the player, matching the full terminal, while its real crafting grid stays on the upgrade. */
    @Override
    public boolean shouldShiftClickIntoStorage() {
        return this.upgrade.getOrDefault(ModCoreDataComponents.SHIFT_CLICK_INTO_STORAGE, false);
    }

    @Override
    public boolean shouldRefillCraftingGridNBT() {
        return this.upgrade.getOrDefault(ModCoreDataComponents.REFILL_CRAFTING_GRID, true);
    }

    /** Core handles recipes and remainders; only the refill source changes from backpack to linked network. */
    @Override
    public boolean extractFromStorageOrPlayer(Player player, ItemStack stack) {
        if (!(player instanceof ServerPlayer serverPlayer) || this.link() == null) {
            return false;
        }
        WirelessReach.Result reach = WirelessReach.resolve(serverPlayer.level(), this.link(), serverPlayer);
        ServerLevel level = WirelessReach.networkLevel(serverPlayer.level(), this.link());
        if (!reach.connected() || level == null) {
            return false;
        }
        return NetworkRouter.extract(level, NetworkGraphData.get(level), reach.network(), ItemResource.of(stack),
                1, player.blockPosition().asLong(), false, false).moved() == 1;
    }

    /**
     * Whether this upgrade can be switched off in the backpack's own upgrade list.
     *
     * <p>It cannot, and the reason is that "off" would mean nothing: the upgrade has no behaviour that runs on
     * its own, so disabling it could only hide the tab — which is what closing the tab already does.
     */
    @Override
    public boolean canBeDisabled() {
        return false;
    }
}
