package vstorage.compat.sophisticated;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeContainerBase;
import net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeContainerType;

/**
 * The menu-side half of the Backpack Terminal Upgrade (OVERVIEW §9.1).
 *
 * <p>Sophisticated builds one of these on both sides for every upgrade that has a tab, and hands the tab a
 * reference to it. Its whole job here is to be the thing the tab is built from, plus one setting.
 *
 * <p><b>It owns no slots.</b> Every other upgrade container in Sophisticated exists to carry filter slots into
 * the tab; the strip has none, because <b>the item column is not made of slots</b> — the same decision, for the
 * same reason, as the terminal's own grid (§10): vanilla's slot protocol syncs every slot a menu owns on every
 * change, so a column backed by real slots would cost per tick in proportion to the network. The column is drawn
 * from a synced list and clicking it sends an intent.
 *
 * <p><b>The column preference is the only thing that travels on Sophisticated's own channel.</b> Everything else
 * the strip does goes through this mod's payloads, because it is network work and belongs with the rest of it;
 * but "how wide should this be drawn" is a property of the upgrade and Sophisticated already has a packet for
 * changing a property of an upgrade. Adding a payload of ours to carry one integer would be a second protocol
 * for a setting that never leaves this screen.
 */
public class BackpackTerminalContainer
        extends UpgradeContainerBase<BackpackTerminalUpgradeWrapper, BackpackTerminalContainer> {

    private static final String COLUMNS = "columns";

    public BackpackTerminalContainer(
            Player player,
            int upgradeContainerId,
            BackpackTerminalUpgradeWrapper wrapper,
            UpgradeContainerType<BackpackTerminalUpgradeWrapper, BackpackTerminalContainer> type) {
        super(player, upgradeContainerId, wrapper, type);
    }

    @Override
    public void handlePacket(CompoundTag tag) {
        tag.getInt(COLUMNS).ifPresent(columns -> this.upgradeWrapper.setColumns(columns));
    }

    /** How many item columns the strip should draw, or {@code 0} for "decide from the screen". */
    public int columns() {
        return this.upgradeWrapper.columns();
    }

    /**
     * Stores a new width.
     *
     * <p>Applied locally as well as sent, so the strip redraws on the click rather than on the round trip. The
     * server clamps and is the truth; this is only what the player sees while the packet is in flight.
     */
    public void setColumns(int columns) {
        this.upgradeWrapper.setColumns(columns);
        this.sendDataToServer(() -> {
            CompoundTag tag = new CompoundTag();
            tag.putInt(COLUMNS, columns);
            return tag;
        });
    }
}
