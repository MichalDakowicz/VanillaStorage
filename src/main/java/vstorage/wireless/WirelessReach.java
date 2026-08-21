package vstorage.wireless;

import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;
import vstorage.config.VSConfig;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.PackedPos;
import vstorage.network.graph.WiringGraph;

/**
 * Whether a player can currently reach a network without wires (OVERVIEW §4.11).
 *
 * <p>The one place that answers the question, asked from two directions: a Wireless Terminal asks before it opens,
 * and the open menu asks again every tick — because §4.11 says the terminal "falls back to local range with a
 * clear message" when its tier goes away, and a screen that only checked on open would be a screen you could
 * carry out of range and keep using.
 *
 * <p><b>Nothing here scans per tick.</b> A network's emitters are a set the graph already keeps
 * ({@code WiringGraph#resonatorsIn}), measured in ones and twos, and the whole answer is a squared-distance
 * comparison against each. An unloaded emitter is skipped and is never a reason to load a chunk (§3.3) — a
 * Resonator in an unloaded chunk is one nobody is standing next to by definition.
 */
public final class WirelessReach {
    private WirelessReach() {}

    /**
     * What a player can currently do with a link.
     *
     * @param tier     the best tier that actually reaches, or {@link WirelessTier#NONE}
     * @param best     the best tier the network <em>has</em>, whether or not it reaches from here
     * @param network  the network id the link resolved to, or {@link WiringGraph#NO_NETWORK}
     * @param nearest  the emitter that granted the reach, for a diagnostic message. Null when nothing did
     */
    public record Result(WirelessTier tier, WirelessTier best, int network, @Nullable BlockPos nearest) {
        public static final Result NONE =
                new Result(WirelessTier.NONE, WirelessTier.NONE, WiringGraph.NO_NETWORK, null);

        /** Whether the terminal opens. */
        public boolean connected() {
            return this.tier.connects() && this.network != WiringGraph.NO_NETWORK;
        }

        /**
         * Whether the network has an emitter the player is simply too far from.
         *
         * <p>Worth distinguishing from "no emitter at all", because they need opposite advice: one says walk
         * closer, the other says build a Resonator.
         */
        public boolean outOfRange() {
            return !this.tier.connects() && this.best.connects();
        }
    }

    /**
     * Resolves a link for a player standing where they are standing.
     *
     * <p>The link names a hub, not a network id, so the first thing this does is turn the hub back into a network
     * — every time, never cached. See {@link WirelessLink} on why: ids renumber, hubs do not.
     *
     * <p>The hub's own dimension is where the network lives. A player in another dimension therefore needs
     * {@link WirelessTier#CROSS_DIMENSION}, and gets {@link Result#tier} of {@code NONE} otherwise, with
     * {@link Result#best} still saying what the network has so the message can be specific.
     */
    public static Result resolve(ServerLevel level, WirelessLink link, Player player) {
        ServerLevel networkLevel = level.getServer().getLevel(link.dimension());
        if (networkLevel == null) {
            return Result.NONE;
        }

        NetworkGraphData data = NetworkGraphData.get(networkLevel);
        BlockPos hub = link.pos();
        // The hub has to still be a hub. A link to a broken hub is a link to nothing, and saying so is better
        // than resolving whatever network happens to occupy that position now.
        if (!networkLevel.isLoaded(hub)
                || !(networkLevel.getBlockState(hub).getBlock() instanceof vstorage.block.NetworkHubBlock)) {
            return Result.NONE;
        }

        int network = data.networkAt(hub);
        if (data.statusOf(network) != NetworkStatus.ACTIVE) {
            return Result.NONE;
        }

        boolean sameDimension = level.dimension().equals(link.dimension());

        // 4.3 and 4.4 add the DIMENSION and CROSS_DIMENSION branches here, from the Beacon Uplink's and Echo
        // Anchor's own positions. The tier enum and both config switches already exist so that adding them is a
        // branch rather than a redesign; today a network's best tier is whatever its Resonators grant.
        WirelessTier best = WirelessTier.NONE;
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;

        if (VSConfig.SERVER.wirelessLocal.get()) {
            LongList emitters = data.wiring().resonatorsIn(network);
            int radius = VSConfig.SERVER.resonatorRadius.get();
            for (int index = 0; index < emitters.size(); index++) {
                long packed = emitters.getLong(index);
                BlockPos pos = new BlockPos(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
                if (!networkLevel.isLoaded(pos)) {
                    continue;
                }
                best = best.best(WirelessTier.LOCAL);
                if (!sameDimension) {
                    continue;
                }
                double distance = pos.distToCenterSqr(player.getX(), player.getY(), player.getZ());
                if (distance < nearestDistance && WirelessTier.LOCAL.reaches(true, distance, radius)) {
                    nearestDistance = distance;
                    nearest = pos;
                }
            }
        }

        WirelessTier reaching = nearest != null ? WirelessTier.LOCAL : WirelessTier.NONE;
        return new Result(reaching, best, network, nearest);
    }

    /**
     * The block a wireless menu is anchored to.
     *
     * <p>A menu needs a position on the network, and for a wireless terminal the honest answer is the hub: it is
     * the block the link names, it is guaranteed to be one of ours, and using it means the menu's network lookup
     * is the same single map read every other menu does. What it is <em>not</em> is where the player is standing,
     * which is why the distance half of {@code stillValid} has to be replaced rather than merely widened.
     */
    public static BlockPos anchorOf(WirelessLink link) {
        return link.pos();
    }

    /** Whether a block is a hub, for the link gesture. Kept here so the item does not need the block class. */
    public static boolean isHub(Level level, BlockPos pos) {
        Block block = level.getBlockState(pos).getBlock();
        return block instanceof vstorage.block.NetworkHubBlock;
    }
}
