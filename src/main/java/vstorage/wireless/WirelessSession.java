package vstorage.wireless;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * A wireless terminal opened by something other than a Wireless Terminal (OVERVIEW §9.1, §4.11).
 *
 * <p>{@code TerminalMenu#stillValid} asks, every tick, whether the player is still holding a linked Wireless
 * Terminal — which is exactly right for the item and exactly wrong for the backpack strip's swap button, where
 * the thing that granted the reach is an upgrade inside a pack whose screen has just closed. Without this, a
 * terminal opened from a strip would close itself on the next tick.
 *
 * <p><b>Not persisted, and keyed by player.</b> A grant is a property of one open screen; one that survived a
 * restart would be a network operated from nothing at all. The same call {@code StationSession} made, for the
 * same reason.
 *
 * <p><b>Cleared when a terminal closes, not when any menu closes.</b> Opening a menu closes the one that was
 * open, so the grant is made after the new terminal opens. Resizing closes that terminal as well: capture the
 * grant and backpack return context first, then restore both after the replacement opens. Clearing on every
 * menu close would discard a backpack's grant immediately; failing to restore it after resize would do the same.
 */
public final class WirelessSession {
    private WirelessSession() {}

    private static final Map<UUID, WirelessLink> GRANTS = new HashMap<>();
    private static final Map<UUID, Predicate<ServerPlayer>> BACKPACKS = new HashMap<>();
    private static final Map<UUID, WirelessSource> SOURCES = new HashMap<>();

    /** Records that this player may operate {@code link} for as long as the terminal they are opening is up. */
    public static void grant(Player player, WirelessLink link) {
        grant(player, link, null);
    }

    public static void grant(Player player, WirelessLink link, @Nullable Predicate<ServerPlayer> backpack) {
        GRANTS.put(player.getUUID(), link);
        SOURCES.remove(player.getUUID());
        if (backpack == null) BACKPACKS.remove(player.getUUID());
        else BACKPACKS.put(player.getUUID(), backpack);
        if (backpack != null && player.containerMenu instanceof vstorage.menu.TerminalMenu terminal)
            terminal.offerBackpackReturn();
    }

    /** The grant, or {@code null}. */
    public static @Nullable WirelessLink of(Player player) {
        var source = SOURCES.get(player.getUUID());
        if (source != null && !source.valid().test(player)) return null;
        return GRANTS.get(player.getUUID());
    }

    public static @Nullable WirelessSource sourceOf(Player player) { return SOURCES.get(player.getUUID()); }

    public static void grantSource(ServerPlayer player, WirelessSource source) {
        grantSource(player, source, null);
    }

    public static void grantSource(ServerPlayer player, WirelessSource source, @Nullable Predicate<ServerPlayer> backpack) {
        grant(player, source.link(), backpack);
        SOURCES.put(player.getUUID(), source);
        if (player.containerMenu instanceof vstorage.menu.TerminalMenu terminal) {
            terminal.protectWirelessSource(source.inventorySlot());
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new vstorage.network.payload.TerminalSourcePayload(terminal.containerId, source.inventorySlot()));
        }
    }

    public static void clear(Player player) {
        GRANTS.remove(player.getUUID());
        BACKPACKS.remove(player.getUUID());
        SOURCES.remove(player.getUUID());
    }

    public static @Nullable Predicate<ServerPlayer> backpackOf(Player player) {
        return BACKPACKS.get(player.getUUID());
    }

    public static boolean returnToBackpack(ServerPlayer player) {
        var target = backpackOf(player);
        return target != null && target.test(player);
    }
}
