package vstorage.wireless;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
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
 * open, so the grant is made <em>before</em> the backpack's screen ends — clearing on every close would throw it
 * away a tick before it was used. That is the same ordering trap the Claim XP button hit (§4.10), written down
 * twice because it is not visible in either piece of code on its own.
 */
public final class WirelessSession {
    private WirelessSession() {}

    private static final Map<UUID, WirelessLink> GRANTS = new HashMap<>();

    /** Records that this player may operate {@code link} for as long as the terminal they are opening is up. */
    public static void grant(Player player, WirelessLink link) {
        GRANTS.put(player.getUUID(), link);
    }

    /** The grant, or {@code null}. */
    public static @Nullable WirelessLink of(Player player) {
        return GRANTS.get(player.getUUID());
    }

    public static void clear(Player player) {
        GRANTS.remove(player.getUUID());
    }
}
