package vstorage.compat.sophisticated;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeCountLimitConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeGroup;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeItemBase;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeType;
import vstorage.registry.VSDataComponents;
import vstorage.wireless.WirelessLink;
import vstorage.wireless.WirelessReach;

/**
 * The Backpack Terminal Upgrade (OVERVIEW §9.1).
 *
 * <p>Slot it into a Sophisticated backpack (or storage block — the API is Core's, so both work), point it at a
 * hub, and the storage screen grows a terminal strip beside it. §9.1's "split menu" answer: rather than fighting
 * Minecraft's one-menu-at-a-time rule, the terminal becomes part of a menu that is already open.
 *
 * <p><b>Linked exactly like a Wireless Terminal, on purpose.</b> Right-click a Network Hub and the same
 * {@code wireless_link} component is written, with the same message. Two ways to point a thing at a network
 * would be one way too many, and reusing the component means the reach rules of §4.11 apply to a backpack strip
 * with no second implementation: a strip is in range exactly when a Wireless Terminal held in the same place
 * would be.
 *
 * <p><b>One per storage.</b> A second strip on one pack would be a second view of the same network in the same
 * screen, which is not a feature, and the tab list has finite room.
 */
public class BackpackTerminalUpgradeItem extends UpgradeItemBase<BackpackTerminalUpgradeWrapper> {

    /**
     * The wrapper factory Sophisticated calls when it finds one of these installed.
     *
     * <p>Static and shared: {@link UpgradeType} is the identity Sophisticated matches on, so it must be one
     * object rather than one per item instance.
     */
    public static final UpgradeType<BackpackTerminalUpgradeWrapper> TYPE =
            new UpgradeType<>(BackpackTerminalUpgradeWrapper::new);

    /**
     * One per storage, always.
     *
     * <p>A constant rather than a config entry, unlike Sophisticated's own upgrades, because there is nothing to
     * tune: the limit is not about balance, it is that a second one would draw a second identical tab.
     */
    private static final IUpgradeCountLimitConfig LIMIT = new IUpgradeCountLimitConfig() {
        @Override
        public int getMaxUpgradesPerStorage(String storageType, Identifier upgradeId) {
            return 1;
        }

        @Override
        public int getMaxUpgradesInGroupPerStorage(String storageType, UpgradeGroup group) {
            return 1;
        }
    };

    public BackpackTerminalUpgradeItem(Properties properties) {
        super(LIMIT, properties);
    }

    @Override
    public UpgradeType<BackpackTerminalUpgradeWrapper> getType() {
        return TYPE;
    }

    @Override
    public List<IUpgradeItem.UpgradeConflictDefinition> getUpgradeConflicts() {
        return List.of();
    }

    /** The link on a stack, or {@code null} if it has never been pointed at a hub. */
    public static WirelessLink linkOf(ItemStack stack) {
        return stack.get(VSDataComponents.WIRELESS_LINK.get());
    }

    /**
     * Right-clicking a Network Hub links the upgrade to it.
     *
     * <p>Only a hub: pointing it at anything else falls through, so the gesture has one meaning and relinking is
     * possible. The hub block itself only implements {@code useWithoutItem}, which is why holding this reaches
     * the item at all rather than opening the hub screen.
     */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null || !WirelessReach.isHub(level, pos)) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }

        context.getItemInHand()
                .set(VSDataComponents.WIRELESS_LINK.get(), WirelessLink.of(level.dimension(), pos.immutable()));
        serverPlayer.sendSystemMessage(
                Component.translatable("message.vstorage.wireless.linked", pos.getX(), pos.getY(), pos.getZ()),
                true);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Says where the link points, or that there is none.
     *
     * <p>Overridden rather than extended: the base class adds a line from a Sophisticated translation key that
     * this item does not have, and the mod's own tooltip pass ({@code VSTooltips}) already supplies the
     * description and the shift-detail from the item id. What is left to say is the one thing that varies
     * between two otherwise identical upgrades, which is the hub.
     */
    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay display,
            Consumer<Component> lines,
            TooltipFlag flag) {
        WirelessLink link = linkOf(stack);
        if (link == null) {
            lines.accept(Component.translatable("tooltip.vstorage.backpack_terminal_upgrade.unlinked")
                    .withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        BlockPos hub = link.pos();
        lines.accept(Component.translatable(
                        "tooltip.vstorage.backpack_terminal_upgrade.linked",
                        hub.getX(),
                        hub.getY(),
                        hub.getZ())
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
