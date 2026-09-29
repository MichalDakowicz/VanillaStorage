package vstorage.station;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import vstorage.config.VSConfig;
import vstorage.network.NetworkGraphData;
import vstorage.network.payload.StationBankPayload;

/**
 * The Tool Link's experience bank (OVERVIEW §4.10).
 *
 * <p><b>Why a bank exists at all:</b> a remote grindstone spawns its orbs at the grindstone
 * ({@code GrindstoneMenu} awards them at {@code Vec3.atCenterOf(pos)}), and a player operating it from sixty
 * blocks away never sees them. §4.10's answer is that XP-producing stations <em>claim</em> rather than drop: the
 * orbs are caught, the points are banked on the Tool Link, and the station's screen grows a Claim XP button.
 *
 * <p><b>A full bank refuses; it never voids.</b> The cap is a real refusal — the orbs are left in the world where
 * the station made them, so the experience still exists and can be collected by walking there. Deleting the
 * overflow would be the one place in the mod that destroys something a player earned, which §5.6 forbids for
 * items and there is no reason to permit for experience.
 *
 * <p>Nothing here runs on a tick. Banking happens when an orb is created beside a station somebody has open, and
 * a claim happens when a button is pressed.
 */
public final class StationXp {
    private StationXp() {}

    /**
     * Banks an orb's value against the Tool Link that owns the station it appeared at.
     *
     * @return true when the orb was taken, i.e. when the caller should cancel it
     */
    public static boolean capture(ServerLevel level, ServerPlayer player, StationSession.Open open, int points) {
        NetworkGraphData data = NetworkGraphData.get(level);
        // Whole orbs or none. An orb's value is decided when it is created and there is no way to take half of
        // one without editing the entity, so a partial acceptance would either bank points twice or lose them.
        // Refusing the whole orb leaves it in the world, where the experience still exists.
        int cap = VSConfig.SERVER.xpBankCap.get();
        if (data.bankedXp(open.linkPos()) + points > cap) {
            // §4.10 — "XP bank full — claim it first", said rather than silently doing nothing.
            player.sendSystemMessage(
                    net.minecraft.network.chat.Component.translatable("hint.vstorage.xp_bank_full"), true);
            return false;
        }

        data.bankXp(open.linkPos(), points);
        send(player, data, open.linkPos());
        return true;
    }

    /**
     * Hands a player what their open station's Tool Link has banked.
     *
     * <p>The link comes from the server's own session record, never from the packet, so there is no way to claim
     * a bank belonging to a station you are not looking at.
     */
    public static void claim(ServerPlayer player) {
        StationSession.Open open = StationSession.of(player);
        if (open == null) {
            return;
        }

        // Wireless inline pages can operate across dimensions; the bank belongs to the Tool Link's level.
        ServerLevel level = player.level().getServer().getLevel(open.networkDimension());
        if (level == null) return;

        NetworkGraphData data = NetworkGraphData.get(level);
        int points = data.takeBankedXp(open.linkPos());
        if (points > 0) {
            // Given as points straight into the player rather than as orbs at their feet: orbs can be missed,
            // and this is experience that has already been earned once and set aside.
            player.giveExperiencePoints(points);
        }
        send(player, data, open.linkPos());
    }

    /** Tells a player's open station screen what its bank holds. */
    public static void send(ServerPlayer player, NetworkGraphData data, long linkPos) {
        int held = data.bankedXp(linkPos);
        PacketDistributor.sendToPlayer(
                player, new StationBankPayload(held, held >= VSConfig.SERVER.xpBankCap.get(), true));
    }

    /**
     * Pops a broken Tool Link's bank out as orbs (§4.10).
     *
     * <p>Orbs rather than points, because there is no player to hand them to: the block can be broken by a
     * creeper, or by somebody who is not the person who banked them. Dropping them where the block stood is the
     * same answer breaking a container gives.
     */
    public static void dropOnBreak(ServerLevel level, BlockPos linkPos) {
        NetworkGraphData data = NetworkGraphData.get(level);
        int points = data.takeBankedXp(linkPos.asLong());
        if (points > 0) {
            ExperienceOrb.award(level, Vec3.atCenterOf(linkPos), points);
        }
    }
}
