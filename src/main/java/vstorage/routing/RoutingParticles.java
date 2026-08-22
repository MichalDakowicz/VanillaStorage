package vstorage.routing;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.List;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.config.VSConfig;
import vstorage.network.graph.PackedPos;

/**
 * The trail a deposit leaves from the terminal to the cluster that took it (OVERVIEW §7).
 *
 * <p>§7: "subtle item-fly particles from terminal toward the receiving cluster (config, on) so routing reads at
 * a glance." It is the only thing in the spec that makes a routing decision visible <em>without</em> opening a
 * screen — the Hub's Flow tab (§6, tab 3) answers the same question properly, but you have to go and ask it,
 * and the answer a player wants after pressing deposit is "where did that go" while they are still standing
 * there. It had never been built and had no TASKLIST line in any phase.
 *
 * <p><b>Server-side, and no payload.</b> {@code ServerLevel.sendParticles} already distributes to whoever is
 * near enough to see, which is exactly the audience: a trail is only information to somebody in the room. A
 * payload of our own would have to work out that audience again and would be a second answer to a question
 * vanilla already answers.
 *
 * <p><b>Bounded on both axes, because this is drawn from a player action and not from a tick.</b> A deposit is
 * a click; a quick deposit is one key and can touch a dozen clusters. So a flight is a fixed number of marks
 * however far it travels, at most a few destinations are drawn, and a cluster further away than a player could
 * see is not drawn at all. The worst case is a small constant of particle packets per keypress, which is the
 * cost of any other click that plays a sound.
 *
 * <p>Nothing here affects what moved. It runs after the routing decision and reads its plan.
 */
public final class RoutingParticles {
    /**
     * Marks along one flight, whatever its length.
     *
     * <p>A constant rather than a function of distance, so a deposit into the chest behind you and one across
     * the base cost the same. It reads as a direction either way, which is all the trail has to say.
     */
    private static final int MARKS = 5;

    /**
     * Destinations drawn for one operation.
     *
     * <p>A quick deposit can spread an inventory across every cluster on the network, and thirty simultaneous
     * trails is a firework rather than an explanation. The first few are the ones a player is looking for.
     */
    private static final int MAX_DESTINATIONS = 3;

    /**
     * Beyond this, a trail is not information.
     *
     * <p>Roughly the far edge of what is on screen at a default render distance. A line drawn to a cluster
     * three hundred blocks away would be a few particles pointing at the horizon, which says less than nothing.
     */
    private static final double MAX_DISTANCE = 48.0;

    private static final double MAX_DISTANCE_SQUARED = MAX_DISTANCE * MAX_DISTANCE;

    private RoutingParticles() {}

    /**
     * Draws the trails for one deposit.
     *
     * @param from the access block the items left from, packed
     * @param plan the routing plan that was actually run; its cluster keys are the destinations
     * @param what the item, so the marks are made of the thing that moved
     */
    public static void deposit(ServerLevel level, long from, List<RoutingStep> plan, ItemResource what) {
        deposit(level, from, plan, what, new Batch());
    }

    /**
     * A budget shared across the several deposits one gesture makes.
     *
     * <p><b>Not an optimisation — without it the feature is unusable.</b> Quick deposit inserts once per
     * inventory slot, so a per-deposit cap of three destinations is a cap of over a hundred trails for one
     * keypress: every stack would draw its own lines and the room would fill with particles. The budget makes
     * {@link #MAX_DESTINATIONS} mean what it says for the <em>gesture</em>, and it dedupes across stacks too,
     * so thirty-six stacks that all went to the same chest wall draw one line and not thirty-six.
     */
    public static final class Batch {
        /** Every cluster already considered, drawn or not, so one is never measured twice. */
        private final LongList seen = new LongArrayList();

        /** Only the ones a line was actually drawn to. The cap counts these. */
        private int drawn;

        /**
         * Whether this cluster is new to the gesture.
         *
         * <p>Separate from {@link #drawn} deliberately: a cluster too far away to be worth a trail must not
         * spend a slot, or three distant clusters early in the plan would silently use up the budget and the
         * chest wall behind you — the one the player is looking at — would get no line at all.
         */
        private boolean isNew(long clusterKey) {
            if (this.seen.contains(clusterKey)) {
                return false;
            }
            this.seen.add(clusterKey);
            return true;
        }

        private boolean spent() {
            return this.drawn >= MAX_DESTINATIONS;
        }
    }

    /** The same, against a budget shared with the rest of the gesture. */
    public static void deposit(
            ServerLevel level, long from, List<RoutingStep> plan, ItemResource what, Batch batch) {
        if (plan.isEmpty() || what.isEmpty() || batch.spent() || !VSConfig.SERVER.routingParticles.get()) {
            return;
        }

        for (RoutingStep step : plan) {
            if (batch.spent()) {
                break;
            }
            // A cluster can appear twice in one plan — the two passes of §5.1 can both name it — and drawing
            // the same line on top of itself spends the budget saying one thing.
            if (step.amount() > 0 && batch.isNew(step.clusterKey()) && trail(level, from, step.clusterKey(), what)) {
                batch.drawn++;
            }
        }
    }

    /** One line of marks from the access block to a cluster's link. False when it was not worth drawing. */
    private static boolean trail(ServerLevel level, long from, long to, ItemResource what) {
        double fromX = PackedPos.x(from) + 0.5;
        double fromY = PackedPos.y(from) + 0.9;
        double fromZ = PackedPos.z(from) + 0.5;
        double toX = PackedPos.x(to) + 0.5;
        double toY = PackedPos.y(to) + 0.5;
        double toZ = PackedPos.z(to) + 0.5;

        double dx = toX - fromX;
        double dy = toY - fromY;
        double dz = toZ - fromZ;
        double lengthSquared = dx * dx + dy * dy + dz * dz;
        if (lengthSquared > MAX_DISTANCE_SQUARED || lengthSquared < 1.0) {
            // Too far to read, or so close that a trail would be a clump on top of the block you are stood at.
            return false;
        }

        ItemParticleOption option = new ItemParticleOption(ParticleTypes.ITEM, what.getItem());
        for (int mark = 1; mark <= MARKS; mark++) {
            double t = (double) mark / (MARKS + 1);
            // Lifted along the way and settling at the end, so the trail arcs rather than cutting through the
            // floor on a deposit into a chest below the terminal.
            double arc = Math.sin(t * Math.PI) * 0.6;
            level.sendParticles(
                    option,
                    fromX + dx * t,
                    fromY + dy * t + arc,
                    fromZ + dz * t,
                    1,
                    0.0,
                    0.0,
                    0.0,
                    0.0);
        }
        return true;
    }
}
