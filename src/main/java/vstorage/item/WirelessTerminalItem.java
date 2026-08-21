package vstorage.item;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.StorageTerminalBlockEntity;
import vstorage.menu.TerminalMenu;
import vstorage.registry.VSDataComponents;
import vstorage.settings.TerminalLayout;
import vstorage.wireless.WirelessLink;
import vstorage.wireless.WirelessReach;
import vstorage.wireless.WirelessTier;

/**
 * The Wireless Terminal (OVERVIEW §4.11, §4.12).
 *
 * <p>A full terminal in your hand: right-click a hub to link it, right-click anything else to open the same
 * screen a wall terminal opens, at the same grid size, with the same search and the same actions. It is not a
 * lesser terminal — §4.12 says "full terminal in hand", and reusing {@link TerminalMenu} is how that promise is
 * kept rather than asserted.
 *
 * <p><b>No durability, no charge, no fuel.</b> §4.11 prices wireless in build cost: the item is cheap and the
 * <em>range</em> is what you pay for, in Resonators and later in a beacon. An item that needed charging would
 * move the cost back onto the player's attention, which is the thing this mod is trying to spend less of.
 *
 * <p><b>The link is a hub, not a network.</b> See {@link WirelessLink}: network ids renumber whenever wiring
 * changes, and an item cannot be handed a fresh id every tick the way an open menu can. So the component stores
 * the hub and every use resolves it again.
 */
public class WirelessTerminalItem extends Item {
    public WirelessTerminalItem(Properties properties) {
        super(properties);
    }

    /** The link on a stack, or {@code null} if it has never been pointed at a hub. */
    public static @Nullable WirelessLink linkOf(ItemStack stack) {
        return stack.get(VSDataComponents.WIRELESS_LINK.get());
    }

    /**
     * The link on whichever hand holds one of these.
     *
     * <p>Both hands are checked because the menu asks this every tick and a player may well swap hands with a
     * screen open. Neither hand holding one closes the screen, which is the right answer: a terminal you put down
     * is a terminal you stopped using.
     */
    public static @Nullable WirelessLink linkHeldBy(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = player.getItemInHand(hand);
            if (held.getItem() instanceof WirelessTerminalItem) {
                WirelessLink link = linkOf(held);
                if (link != null) {
                    return link;
                }
            }
        }
        return null;
    }

    /**
     * Right-clicking a block.
     *
     * <p>A hub links; anything else falls through to {@link #use}, which opens the screen. Deliberately not "a
     * hub opens the screen too": pointing this at a hub is the one gesture that has an unambiguous meaning, and
     * making it do two things depending on whether the item was already linked would make relinking impossible.
     */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (!WirelessReach.isHub(level, pos)) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }

        ItemStack stack = context.getItemInHand();
        stack.set(VSDataComponents.WIRELESS_LINK.get(), WirelessLink.of(level.dimension(), pos.immutable()));
        serverPlayer.sendSystemMessage(
                Component.translatable("message.vstorage.wireless.linked", pos.getX(), pos.getY(), pos.getZ()),
                true);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Right-clicking with it: open the terminal, or say why not.
     *
     * <p>The three failures are three different sentences, because they need three different actions from the
     * player: link it, walk closer, or build a Resonator. A single "out of range" would leave a player who has
     * never placed one with nothing to go on.
     */
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }

        ItemStack stack = player.getItemInHand(hand);
        WirelessLink link = linkOf(stack);
        if (link == null) {
            hint(serverPlayer, "message.vstorage.wireless.unlinked");
            return InteractionResult.SUCCESS_SERVER;
        }

        WirelessReach.Result reach = WirelessReach.resolve(serverLevel, link, player);
        if (!reach.connected()) {
            hint(serverPlayer, refusalKey(reach));
            return InteractionResult.SUCCESS_SERVER;
        }

        open(serverPlayer, link, reach.tier());
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Reopens the screen at the player's current grid size (§7, §14 2.4).
     *
     * <p>Called by the resize drag, which is a new menu by construction — slot positions are final once a menu is
     * built. A wall terminal reopens from its block entity; this has none, so the item reopens itself.
     */
    public static void reopen(ServerPlayer player) {
        WirelessLink link = linkHeldBy(player);
        if (link == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        WirelessReach.Result reach = WirelessReach.resolve(level, link, player);
        if (reach.connected()) {
            open(player, link, reach.tier());
        }
    }

    /**
     * Opens a {@link TerminalMenu} anchored to the hub.
     *
     * <p>A {@link SimpleMenuProvider} rather than a block entity, and the anchor is the hub rather than the
     * player: a menu needs a position on the network to resolve its network from, and the hub is the one position
     * this link guarantees. What it must <em>not</em> be used for is the distance check, which is why
     * {@code TerminalMenu#stillValid} replaces it with a reach check when the wireless flag is set.
     *
     * <p><b>No crafting grid.</b> §4.5's grid holds real items, and a grid whose contents are in a menu with no
     * block behind it would have nowhere to put them when the screen closed — the Crafting Terminal's own answer
     * is "into the network, then the player, then the floor", which needs a block position that is not thirty
     * blocks away. A Wireless Terminal is the item list, the search and the actions.
     */
    private static void open(ServerPlayer player, WirelessLink link, WirelessTier tier) {
        BlockPos anchor = WirelessReach.anchorOf(link);
        TerminalLayout layout = StorageTerminalBlockEntity.layoutOf(player);
        MenuProvider provider = new SimpleMenuProvider(
                (containerId, inventory, viewer) ->
                        new TerminalMenu(containerId, inventory, anchor, layout, false, true),
                Component.translatable("item.vstorage.wireless_terminal"));

        player.openMenu(provider, buffer -> {
            buffer.writeBlockPos(anchor);
            TerminalLayout.STREAM_CODEC.encode(buffer, layout);
            buffer.writeBoolean(false);
            buffer.writeBoolean(true);
        });
        player.sendSystemMessage(Component.translatable(tier.translationKey()), true);
    }

    /**
     * Which sentence a refusal earns.
     *
     * <p>Ordered by what the player has to <em>do</em>, not by how bad the failure is. A standing uplink whose
     * beacon has been built over comes first because it is the only case where something that used to work has
     * stopped (§4.11 promises that message by name); then "walk closer", which needs no building at all; and
     * only then "build an emitter", which is the answer for a network that has never had one.
     */
    private static String refusalKey(WirelessReach.Result reach) {
        if (reach.uplinkObstructed()) {
            return "message.vstorage.wireless.uplink_offline";
        }
        return reach.outOfRange()
                ? "message.vstorage.wireless.out_of_range"
                : "message.vstorage.wireless.no_emitter";
    }

    private static void hint(ServerPlayer player, String key) {
        player.sendSystemMessage(Component.translatable(key), true);
    }
}
