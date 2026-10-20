package vstorage.item;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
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
    /**
     * Whether this variant opens the §4.5 grid as well as the item list.
     *
     * <p>A field on one class rather than two classes, because the difference really is one boolean: the link,
     * the reach rules, the resize and every refusal are identical, and a subclass would have inherited all of it
     * to override nothing. {@link #linkHeldBy} finds either variant for the same reason.
     */
    private final boolean crafting;

    public WirelessTerminalItem(Properties properties) {
        this(properties, false);
    }

    public WirelessTerminalItem(Properties properties, boolean crafting) {
        super(properties);
        this.crafting = crafting;
    }

    public boolean crafting() {
        return this.crafting;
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
        Held held = heldBy(player);
        return held == null ? null : held.link();
    }

    /** A linked terminal in a hand, and which kind it is. */
    public record Held(WirelessLink link, boolean crafting) {}

    /**
     * The linked terminal in either hand, or {@code null}.
     *
     * <p>Separate from {@link #linkHeldBy} because the resize path needs to reopen the <em>same kind</em> of
     * terminal: resizing a Wireless Crafting Terminal and getting a plain one back would silently throw away the
     * grid the player had laid out.
     */
    public static @Nullable Held heldBy(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = player.getItemInHand(hand);
            if (held.getItem() instanceof WirelessTerminalItem terminal) {
                WirelessLink link = linkOf(held);
                if (link != null) {
                    return new Held(link, terminal.crafting());
                }
            }
        }
        return null;
    }

    /**
     * The player-inventory index of the stack {@link #heldBy} would find, or {@code -1}.
     *
     * <p>Same hands, same order, same "must be linked" rule as {@link #heldBy}, and that agreement is the point:
     * this is the stack {@code TerminalMenu#stillValid} reads every tick, so it is the one stack the open screen
     * locks in place. Locking the hand that was <em>used</em> instead would have needed the hand threaded through
     * every opener — the resize, the backpack strip, the return from a workstation page — and two of those have no
     * hand at all. Deriving it here also means the client works out the same slot from the same synced inventory,
     * so its menu refuses the pickup before the server has to, and the terminal never flickers onto the cursor.
     */
    public static int heldSlot(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = player.getItemInHand(hand);
            if (held.getItem() instanceof WirelessTerminalItem && linkOf(held) != null) {
                return hand == InteractionHand.MAIN_HAND
                        ? player.getInventory().getSelectedSlot()
                        : Inventory.SLOT_OFFHAND;
            }
        }
        return -1;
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
            hint(serverPlayer, WirelessReach.refusalKey(reach));
            return InteractionResult.SUCCESS_SERVER;
        }

        open(serverPlayer, link, reach.tier(), this.crafting);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Reopens the screen at the player's current grid size (§7, §14 2.4).
     *
     * <p>Called by the resize drag, which is a new menu by construction — slot positions are final once a menu is
     * built. A wall terminal reopens from its block entity; this has none, so the item reopens itself.
     */
    public static void reopen(ServerPlayer player) {
        var backpack = vstorage.wireless.WirelessSession.backpackOf(player);
        var source = vstorage.wireless.WirelessSession.sourceOf(player);
        Held held = heldBy(player);
        WirelessLink link = source != null ? vstorage.wireless.WirelessSession.of(player)
                : held == null ? null : held.link();
        if (source != null && link == null) return;
        // The same kind of terminal, not just the same network: a Wireless Crafting Terminal that came back as a
        // plain one would have dropped the grid the player had laid out (see Held).
        // The current menu is authoritative about its kind. A backpack upgrade has no terminal in hand,
        // and deriving its kind from Held changed the full crafting terminal into a storage-only one on resize.
        boolean crafting = player.containerMenu instanceof TerminalMenu terminal
                ? terminal.hasCraftingGrid() : held != null && held.crafting();
        // §9.1 — a terminal opened from a backpack strip has nothing in hand to re-read, so the resize drag
        // would close it instead of resizing it. The session is what remembers which network it was.
        boolean fromSession = link == null;
        if (fromSession) {
            link = vstorage.wireless.WirelessSession.of(player);
        }
        if (link == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        WirelessReach.Result reach = WirelessReach.resolve(level, link, player);
        if (!reach.connected()) {
            return;
        }
        open(player, link, reach.tier(), crafting);
        if (source != null) {
            vstorage.wireless.WirelessSession.grantSource(player, source, backpack);
        } else if (fromSession) {
            // Re-granted *after* the open, not before: opening a menu closes the one that was open, and the
            // menu that just closed was this same terminal — which is exactly the case that clears the grant.
            vstorage.wireless.WirelessSession.grant(player, link, backpack);
        }
    }

    /** The key only asks to open; source ownership and wireless reach are derived on the server. */
    public static void openFromKey(ServerPlayer player) {
        if (player.containerMenu != player.inventoryMenu || !player.containerMenu.getCarried().isEmpty()) return;
        var source = vstorage.wireless.WirelessSource.find(player);
        if (source == null) {
            if (!vstorage.compat.sophisticated.SophisticatedSupport.tryOpenTerminalFromKey(player))
                hint(player, "message.vstorage.wireless.no_terminal");
            return;
        }
        var reach = WirelessReach.resolve(player.level(), source.link(), player);
        if (!reach.connected()) { hint(player, WirelessReach.refusalKey(reach)); return; }
        open(player, source.link(), reach.tier(), source.crafting());
        vstorage.wireless.WirelessSession.grantSource(player, source);
    }

    /**
     * Opens a {@link TerminalMenu} anchored to the hub.
     *
     * <p>A {@link SimpleMenuProvider} rather than a block entity, and the anchor is the hub rather than the
     * player: a menu needs a position on the network to resolve its network from, and the hub is the one position
     * this link guarantees. What it must <em>not</em> be used for is the distance check, which is why
     * {@code TerminalMenu#stillValid} replaces it with a reach check when the wireless flag is set.
     *
     * <p><b>The grid is optional, and this paragraph used to say it was impossible.</b> The objection was that
     * §4.5's grid holds real items and a menu with no block behind it would have nowhere to put them when the
     * screen closed — "into the network, then the player, then the floor", needing a block position that is not
     * thirty blocks away. That was already wrong when it was written: {@code NetworkCraftingGrid.returnContents}
     * puts the grid back into the network, then into the player's own inventory, and only then drops it — with
     * {@code player.drop}, which is at the <em>player's</em> feet and not at the anchor. Round 4 asked for the
     * missing item ("there is no wireless crafting terminal, it should be added") and the return path it needed
     * turned out to have been in place the whole time.
     *
     * @param crafting whether to open §4.5's 3x3 under the item list
     */
    public static void open(ServerPlayer player, WirelessLink link, WirelessTier tier) {
        open(player, link, tier, false);
    }

    public static void open(
            ServerPlayer player, WirelessLink link, WirelessTier tier, boolean crafting) {
        BlockPos anchor = WirelessReach.anchorOf(link);
        TerminalLayout layout = StorageTerminalBlockEntity.layoutOf(player);
        // §4.11 — the link's dimension, not the player's. An Echo Anchor is the whole point of the distinction:
        // used from the Nether, the menu has to read the Overworld's graph, and passing the player's level was
        // round 4's "opens no items shown though and cant deposit". Not sent to the client, which has no other
        // level to look at and does every graph read through the server anyway.
        MenuProvider provider = new SimpleMenuProvider(
                (containerId, inventory, viewer) ->
                        new TerminalMenu(
                                containerId, inventory, anchor, layout, crafting, true, link.dimension(),
                                crafting || stationArea(player, link, anchor)),
                Component.translatable(
                        crafting
                                ? "item.vstorage.wireless_crafting_terminal"
                                : "item.vstorage.wireless_terminal"));

        player.openMenu(provider, buffer -> {
            buffer.writeBlockPos(anchor);
            TerminalLayout.STREAM_CODEC.encode(buffer, layout);
            buffer.writeBoolean(crafting);
            buffer.writeBoolean(true);
            buffer.writeBoolean(crafting || stationArea(player, link, anchor));
        });
        player.sendSystemMessage(Component.translatable(tier.translationKey()), true);
    }

    private static boolean stationArea(ServerPlayer player, WirelessLink link, BlockPos anchor) {
        ServerLevel level = player.level().getServer().getLevel(link.dimension());
        return level != null && TerminalMenu.stationAreaFor(level, anchor);
    }

    private static void hint(ServerPlayer player, String key) {
        player.sendSystemMessage(Component.translatable(key), true);
    }
}
