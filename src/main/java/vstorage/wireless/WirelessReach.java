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
 * <p><b>Nothing here scans per tick.</b> A network's emitters are sets the graph already keeps by kind
 * ({@code WiringGraph#resonatorsIn}, {@code #uplinksIn}, {@code #hasAnchor}), measured in ones and twos, and the
 * whole local answer is a squared-distance comparison against each. The one question that would cost a look at
 * the world — whether an uplink's beacon is still standing — is answered from {@link UplinkTracker}'s cache, for
 * exactly this reason: an open terminal asks this method every tick. An unloaded emitter is skipped and is never
 * a reason to load a chunk (§3.3) — a Resonator in an unloaded chunk is one nobody is standing next to by
 * definition.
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
     * @param uplinkObstructed whether the network has a Beacon Uplink whose beacon is not currently standing —
     *                 §4.11's "Uplink offline — beacon obstructed", which is a different errand from every
     *                 other failure here and so cannot be folded into one of them
     */
    public record Result(
            WirelessTier tier,
            WirelessTier best,
            int network,
            @Nullable BlockPos nearest,
            boolean uplinkObstructed) {
        public static final Result NONE =
                new Result(WirelessTier.NONE, WirelessTier.NONE, WiringGraph.NO_NETWORK, null, false);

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

        // The three emitter facts, each read from a set the graph already keeps. None of this walks the
        // network: Resonators, uplinks and anchors are rare enough to be indexed by kind (see WiringGraph), and
        // whether an uplink's beacon is standing is a cached answer rather than a look at the world (§4.11).
        boolean resonatorPresent = false;
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        int radius = VSConfig.SERVER.resonatorRadius.get();

        LongList resonators = data.wiring().resonatorsIn(network);
        for (int index = 0; index < resonators.size(); index++) {
            long packed = resonators.getLong(index);
            BlockPos pos = new BlockPos(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            // An emitter in an unloaded chunk grants nothing and is never a reason to load one (§3.3). It is
            // also not a Resonator anybody is stood next to, by definition.
            if (!networkLevel.isLoaded(pos)) {
                continue;
            }
            resonatorPresent = true;
            if (!sameDimension) {
                continue;
            }
            double distance = pos.distToCenterSqr(player.getX(), player.getY(), player.getZ());
            if (distance < nearestDistance && WirelessTier.LOCAL.reaches(true, distance, radius)) {
                nearestDistance = distance;
                nearest = pos;
            }
        }

        LongList uplinks = data.wiring().uplinksIn(network);
        boolean uplinkActive = data.uplinks().anyActive(uplinks);
        boolean anchorPresent = data.wiring().hasAnchor(network);

        WirelessTier.Emitters emitters =
                new WirelessTier.Emitters(resonatorPresent, nearest != null, uplinkActive, anchorPresent);
        WirelessTier.Switches switches = switches();
        WirelessTier best = WirelessTier.granted(emitters, switches);
        WirelessTier reaching = WirelessTier.reaching(sameDimension, emitters, switches);

        // "Has an uplink and it is not working" is the one failure a player can fix without building anything
        // new, so it is worth telling them apart from "you never built one". Reported only when the uplink
        // would have mattered: with the tier switched off in config, the beacon is not the reason.
        boolean obstructed = switches.unlimited() && !uplinks.isEmpty() && !uplinkActive;
        return new Result(reaching, best, network, nearest, obstructed);
    }

    /** The three §4.11 switches as the tier arithmetic wants them. One read each, no caching: config caches. */
    /**
     * The tier a network <em>offers</em>, with nobody's position in it (OVERVIEW §4.11, §6 tab 6).
     *
     * <p>What the Diagnostics tab reports, and it is deliberately {@link WirelessTier#granted} rather than
     * {@link WirelessTier#reaching}: the hub screen is answering "what does this network have", not "does it
     * reach me at this desk". A player reading the tab is usually stood at the hub anyway, where the answer to
     * the second question is always yes and therefore says nothing.
     *
     * <p>Costs no look at the world. Resonators and anchors are node kinds the graph already indexes, and
     * whether the uplink's beacon is standing is the boolean {@code UplinkTracker} keeps precisely so that
     * nobody has to count 164 blocks to ask.
     */
    public static WirelessTier grantedOn(NetworkGraphData data, int network) {
        if (network == WiringGraph.NO_NETWORK) {
            return WirelessTier.NONE;
        }
        WirelessTier.Emitters emitters = new WirelessTier.Emitters(
                !data.wiring().resonatorsIn(network).isEmpty(),
                // Position-dependent, and nothing here has a position. `granted` never reads it.
                false,
                data.uplinks().anyActive(data.wiring().uplinksIn(network)),
                data.wiring().hasAnchor(network));
        return WirelessTier.granted(emitters, switches());
    }

    /**
     * Whether the network has a Beacon Uplink that is not currently working (§4.11).
     *
     * <p>Separate from the tier because it is the one wireless failure a player can fix without building
     * anything new — the beacon lost its pyramid, or something was built over its sky. Reported only when the
     * uplink would have mattered: with the tier switched off in config, the beacon is not the reason.
     */
    public static boolean uplinkObstructedOn(NetworkGraphData data, int network) {
        if (network == WiringGraph.NO_NETWORK) {
            return false;
        }
        LongList uplinks = data.wiring().uplinksIn(network);
        return switches().unlimited() && !uplinks.isEmpty() && !data.uplinks().anyActive(uplinks);
    }

    private static WirelessTier.Switches switches() {
        return new WirelessTier.Switches(
                VSConfig.SERVER.wirelessLocal.get(),
                VSConfig.SERVER.wirelessUnlimited.get(),
                VSConfig.SERVER.wirelessCrossDimension.get());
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

    /**
     * The level the network actually lives in.
     *
     * <p>The link names a hub in a dimension, and with §4.11's top tier that dimension need not be the one the
     * player is standing in. Anything that reads or moves items therefore has to resolve the graph <em>there</em>
     * — a network id is meaningless in another level's graph, and looking one up in the player's level would
     * silently answer "no network" for every cross-dimension use. {@link #resolve} already does this internally;
     * this exposes it for callers that go on to route.
     */
    public static @Nullable ServerLevel networkLevel(ServerLevel level, WirelessLink link) {
        return level.getServer().getLevel(link.dimension());
    }

    /**
     * Which sentence a refusal earns.
     *
     * <p>Ordered by what the player has to <em>do</em>, not by how bad the failure is. A standing uplink whose
     * beacon has been built over comes first because it is the only case where something that used to work has
     * stopped (§4.11 promises that message by name); then "walk closer", which needs no building at all; and
     * only then "build an emitter", which is the answer for a network that has never had one.
     *
     * <p>Lives here rather than on the Wireless Terminal because it is now asked by two callers — the item and
     * the backpack strip (§9.1) — and two copies of this ordering would drift.
     */
    public static String refusalKey(Result reach) {
        if (reach.uplinkObstructed()) {
            return "message.vstorage.wireless.uplink_offline";
        }
        return reach.outOfRange()
                ? "message.vstorage.wireless.out_of_range"
                : "message.vstorage.wireless.no_emitter";
    }

    /** Whether a block is a hub, for the link gesture. Kept here so the item does not need the block class. */
    public static boolean isHub(Level level, BlockPos pos) {
        Block block = level.getBlockState(pos).getBlock();
        return block instanceof vstorage.block.NetworkHubBlock;
    }
}
