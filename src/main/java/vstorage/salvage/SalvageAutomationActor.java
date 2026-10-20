package vstorage.salvage;

import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

/**
 * Native grindstone hooks need a player, but unattended salvage has no network connection (§4.14).
 *
 * <p>NeoForge's FakePlayer constructs a server packet listener. Foxified Networking initializes that listener
 * as if it belonged to a connected client and crashes on the absent channel. A plain Player supplies the
 * native inventory and hook identity without ever constructing a packet listener. It is never joined to the
 * world, ticked, or used as a source/destination inventory. Reuse one per level and release it on unload.
 */
public final class SalvageAutomationActor extends Player {
    private static final Map<ServerLevel, SalvageAutomationActor> ACTORS = new HashMap<>();
    private static final GameProfile PROFILE = new GameProfile(
            UUID.fromString("a2f17b7e-40c1-49e7-a1c9-3828df975113"), "[VStorage]");

    private SalvageAutomationActor(ServerLevel level) {
        super(level, PROFILE);
    }

    public static SalvageAutomationActor of(ServerLevel level) {
        return ACTORS.computeIfAbsent(level, SalvageAutomationActor::new);
    }

    public static void release(ServerLevel level) { ACTORS.remove(level); }

    @Override public GameType gameMode() { return GameType.SURVIVAL; }

    @Override public boolean isFakePlayer() { return true; }
}
