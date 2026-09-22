package vstorage.network.sync;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import vstorage.wireless.WirelessTier;

/**
 * What the Diagnostics tab measures (OVERVIEW §6, tab 6; §10).
 *
 * <p>§10's closing promise is that budgets are <em>visible, not hidden</em> — a laggy setup should be
 * diagnosable by the player rather than a mystery. These are the numbers the server actually paid, not
 * estimates: the scan cost is the measured moving average the scanner keeps, and the rebuild rate is a real
 * sliding-window count.
 *
 * <p>Only what the client cannot work out for itself is sent. Cluster counts, slot totals and how many
 * clusters are offline are all derivable from the cluster list the screen already has, and sending them again
 * would be two sources of truth for one fact.
 *
 * @param scanAverageMillis  measured diff-scan cost per tick, averaged over recent scanning ticks
 * @param scanLastMillis     the most recent scanning tick, which is what a spike shows up in first
 * @param trackedClusters    clusters the scanner has in its rotation, level-wide
 * @param backedOffClusters  how many of those have backed off to a longer interval for never changing
 * @param rebuildsPerMinute  structural graph rebuilds in the last minute, level-wide
 * @param nodeCount          Vanilla Storage blocks on this network
 * @param hubCount           hubs on this network — anything but 1 is the conflict the tab has to name
 * @param networkCount       separate networks in this level, so "why is my terminal empty" has an answer
 * @param toolLinks          Tool Links on this network (§4.10)
 * @param linkedStations     how many of them have actually adopted a workstation — the difference between the
 *                           two is the only interesting thing about a Tool Link, and it is a mistake that is
 *                           invisible on the block
 * @param craftingJobs       jobs running on this network (§4.6). §6 names the job queue as one of this tab's
 *                           rows and it was absent for three phases after the jobs themselves shipped
 * @param stalledJobs        how many of those cannot get their ingredients — the difference is the whole point
 *                           of the row, because "eight jobs" and "eight jobs, six stuck" are opposite states
 * @param wirelessTier       the tier the network offers, as {@link WirelessTier#ordinal()} (§4.11)
 * @param uplinkObstructed   the network has a Beacon Uplink whose beacon is not standing. Its own field rather
 *                           than a tier value, because it is the one wireless failure a player fixes by
 *                           repairing something rather than by building something
 */
public record NetworkDiagnostics(
        double scanAverageMillis,
        double scanLastMillis,
        int trackedClusters,
        int backedOffClusters,
        float rebuildsPerMinute,
        int nodeCount,
        int hubCount,
        int networkCount,
        int toolLinks,
        int linkedStations,
        int craftingJobs,
        int stalledJobs,
        int wirelessTier,
        boolean uplinkObstructed) {

    public static final NetworkDiagnostics EMPTY =
            new NetworkDiagnostics(0.0, 0.0, 0, 0, 0.0F, 0, 0, 0, 0, 0, 0, 0, 0, false);

    public static final StreamCodec<RegistryFriendlyByteBuf, NetworkDiagnostics> STREAM_CODEC =
            StreamCodec.of(NetworkDiagnostics::write, NetworkDiagnostics::read);

    private static void write(RegistryFriendlyByteBuf buffer, NetworkDiagnostics diagnostics) {
        buffer.writeDouble(diagnostics.scanAverageMillis);
        buffer.writeDouble(diagnostics.scanLastMillis);
        buffer.writeVarInt(diagnostics.trackedClusters);
        buffer.writeVarInt(diagnostics.backedOffClusters);
        buffer.writeFloat(diagnostics.rebuildsPerMinute);
        buffer.writeVarInt(diagnostics.nodeCount);
        buffer.writeVarInt(diagnostics.hubCount);
        buffer.writeVarInt(diagnostics.networkCount);
        buffer.writeVarInt(diagnostics.toolLinks);
        buffer.writeVarInt(diagnostics.linkedStations);
        buffer.writeVarInt(diagnostics.craftingJobs);
        buffer.writeVarInt(diagnostics.stalledJobs);
        buffer.writeVarInt(diagnostics.wirelessTier);
        buffer.writeBoolean(diagnostics.uplinkObstructed);
    }

    private static NetworkDiagnostics read(RegistryFriendlyByteBuf buffer) {
        return new NetworkDiagnostics(
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readFloat(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readBoolean());
    }

    /** The wireless tier as the enum, never out of range — see {@link WirelessTier#byIndex}. */
    public WirelessTier tier() {
        return WirelessTier.byIndex(this.wirelessTier);
    }

    /**
     * The per-tick scan budget §10 commits to, in milliseconds.
     *
     * <p>Named rather than written twice: the Hub's Diagnostics tab draws the measured cost as a fraction of
     * it, and a bar whose full length was a different number from the one deciding the colour beside it would
     * be two answers to the same question.
     */
    public static final double SCAN_BUDGET_MILLIS = 0.5;

    /**
     * Whether the measured scan cost is inside the budget §10 commits to.
     *
     * <p>Drawn in colour on the tab: a green figure is a promise being kept, and a red one is the player's cue
     * to look at the cluster count before blaming the server.
     */
    public boolean withinScanBudget() {
        return this.scanAverageMillis <= SCAN_BUDGET_MILLIS;
    }
}
