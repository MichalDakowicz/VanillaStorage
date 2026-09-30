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
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeType;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeWrapper;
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
 * <p><b>No per-storage limit.</b> A second one on the same pack is redundant rather than forbidden — see
 * {@code LIMIT} on why enforcing my own rule meant taking a longer path through Sophisticated's checks than
 * every unlimited upgrade it ships takes.
 */
public class BackpackTerminalUpgradeItem extends CraftingUpgradeItem {

    /**
     * The wrapper factory Sophisticated calls when it finds one of these installed.
     *
     * <p>Static and shared: {@link UpgradeType} is the identity Sophisticated matches on, so it must be one
     * object rather than one per item instance.
     */
    public static final UpgradeType<CraftingUpgradeWrapper> TYPE =
            new UpgradeType<>(BackpackTerminalUpgradeWrapper::new);

    /**
     * No limit, which is what Sophisticated's own unlimited upgrades report.
     *
     * <p>This started as "one per storage" — a rule nothing asked for, invented on the reasoning that a second
     * one would draw a second identical tab. It is gone because of what returning a finite number <em>does</em>:
     * {@code checkUpgradePerStorageTypeLimit} returns success immediately only when both limits are
     * {@link Integer#MAX_VALUE}, and any other value drops the check into a branch that iterates the upgrade
     * handler and compares set sizes. Taking a longer path through somebody else's code to enforce a rule of my
     * own invention is a bad trade, and it is the kind of thing that is very hard to see from the outside when
     * an upgrade slot refuses in silence.
     *
     * <p>A second one is now possible and simply redundant, which is the same answer Sophisticated gives for
     * most of its own upgrades.
     */
    private static final IUpgradeCountLimitConfig LIMIT = new IUpgradeCountLimitConfig() {
        @Override
        public int getMaxUpgradesPerStorage(String storageType, Identifier upgradeId) {
            return Integer.MAX_VALUE;
        }

        @Override
        public int getMaxUpgradesInGroupPerStorage(String storageType, UpgradeGroup group) {
            return Integer.MAX_VALUE;
        }
    };

    public BackpackTerminalUpgradeItem(Properties properties) {
        super(LIMIT, properties);
    }

    @Override
    public UpgradeType<CraftingUpgradeWrapper> getType() {
        return TYPE;
    }

    @Override
    public List<IUpgradeItem.UpgradeConflictDefinition> getUpgradeConflicts() {
        return List.of();
    }

    /**
     * Logs why the upgrade slot refused, when it refuses.
     *
     * <p><b>Pure instrumentation: {@code super} is the inherited interface default, so the answer is unchanged.</b>
     * It exists because Sophisticated's upgrade slot refuses in <em>silence</em> — {@code mayPlace} returns false
     * and the stack simply does not move, with no message anywhere — which makes "the backpack will not take it"
     * a symptom that fits every check in {@code canAddUpgradeTo} equally well. Two rounds of reading decompiled
     * bytecode narrowed it and did not settle it; one line in the log does.
     *
     * <p>Rate-limited to the first few refusals rather than logged every call, because {@code mayPlace} is asked
     * far more often than a player clicks — a screen redraw can ask it — and a log that scrolls is a log nobody
     * reads. Successes are silent: this is only ever interesting when the answer is no.
     */
    @Override
    public net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeSlotChangeResult canAddUpgradeTo(
            net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper storageWrapper,
            ItemStack upgradeStack,
            boolean firstLevelStorage,
            boolean isClientSide) {
        net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeSlotChangeResult result =
                super.canAddUpgradeTo(storageWrapper, upgradeStack, firstLevelStorage, isClientSide);
        if (refusalsLogged++ < MAX_LOGGED_REFUSALS) {
            // Both outcomes, not just refusals. Logging only the "no" made silence ambiguous between "this was
            // never called" and "this was called and said yes" — two findings that point in opposite
            // directions — and that ambiguity cost a round of testing on its own.
            vstorage.VanillaStorage.LOGGER.warn(
                    "Backpack Terminal Upgrade asked of a {} upgrade slot ({} side): {}",
                    storageWrapper.getStorageType(),
                    isClientSide ? "client" : "server",
                    result.successful()
                            ? "accepted"
                            : "refused — "
                                    + result.getErrorMessage()
                                            .map(Component::getString)
                                            .orElse("no reason given"));
        }
        return result;
    }

    /** How many answers get a line before this goes quiet. See {@link #canAddUpgradeTo}. */
    private static final int MAX_LOGGED_REFUSALS = 24;

    private static int refusalsLogged;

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
