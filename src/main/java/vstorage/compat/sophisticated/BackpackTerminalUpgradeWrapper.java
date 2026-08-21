package vstorage.compat.sophisticated;

import java.util.function.Consumer;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeWrapperBase;
import org.jspecify.annotations.Nullable;
import vstorage.registry.VSDataComponents;
import vstorage.wireless.WirelessLink;

/**
 * The installed Backpack Terminal Upgrade's state (OVERVIEW §9.1).
 *
 * <p>There is barely any: a link to a hub and a column preference, both of them components on the upgrade stack
 * rather than fields of their own. That is not laziness — it is the same call {@link WirelessLink} made for the
 * Wireless Terminal, and for the same reason. <b>An upgrade in a backpack in a chest in an unloaded chunk is an
 * item stack and nothing else</b>: it has no block entity, no saved data, and no tick in which to be refreshed,
 * so anything it needs to remember has to be a component or it does not survive being put down.
 *
 * <p>The wrapper is therefore a view over that stack, created fresh whenever Sophisticated builds one, and every
 * write goes back through {@link #save()} so the stack in the pack is the truth rather than a copy of it.
 *
 * <p><b>No ticking of any kind.</b> {@code ITickableUpgrade} is deliberately not implemented: a terminal strip is
 * a screen, and a screen that is not open should cost a backpack in your inventory precisely nothing (§10). The
 * strip asks the server when it is looking; nothing asks on its behalf when it is not.
 */
public class BackpackTerminalUpgradeWrapper
        extends UpgradeWrapperBase<BackpackTerminalUpgradeWrapper, BackpackTerminalUpgradeItem> {

    /** The widest the strip may be drawn, in item columns. Past this it is a terminal, not a strip. */
    public static final int MAX_COLUMNS = 6;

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
     * <p>Clamped here rather than trusted, because the value arrives from a client: this is the only number in
     * the whole feature a player can send, and an unclamped one would let a packet ask for a strip four thousand
     * columns wide.
     */
    public void setColumns(int columns) {
        this.upgrade.set(VSDataComponents.STRIP_COLUMNS.get(), Math.clamp(columns, 0, MAX_COLUMNS));
        this.save();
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
