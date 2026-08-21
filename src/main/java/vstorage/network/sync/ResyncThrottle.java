package vstorage.network.sync;

/**
 * How often a client may ask the server to rebuild its terminal snapshot (OVERVIEW §10).
 *
 * <p><b>The first ask is always allowed; the ones after it are spaced.</b> Both halves are load-bearing. The
 * spacing is what stops a client turning "send me the list again" into a per-tick network read, and the
 * exemption for the first ask is what makes the recovery path work at all — a terminal that has just lost its
 * only snapshot has to be answered immediately, because nothing else will ever prompt the server to send one.
 *
 * <p>It is a class rather than two lines inside the menu because those two lines were wrong: they compared
 * {@code now - lastAsk} against the cooldown with {@code lastAsk} initialised to {@link Long#MIN_VALUE}, which
 * overflows to a negative number, so the first ask was refused and — a refusal recording no time — so was every
 * ask after it. A Crafting Terminal sat on "Reading the network" for as long as it was open while the recovery
 * code it needed ran on schedule and did nothing. Game-free, so the arithmetic is pinned by a test.
 */
public final class ResyncThrottle {
    private final int cooldownTicks;

    /** Whether anything has been allowed yet, tracked apart from the time so no sentinel is subtracted. */
    private boolean asked;

    private long lastAllowedTick;

    public ResyncThrottle(int cooldownTicks) {
        this.cooldownTicks = cooldownTicks;
    }

    /**
     * Whether a request arriving now may be honoured, recording it when it may.
     *
     * @param now the level's game time, which may legitimately be 0 or move backwards across a world reload
     */
    public boolean allow(long now) {
        if (this.asked && now - this.lastAllowedTick < this.cooldownTicks && now >= this.lastAllowedTick) {
            return false;
        }
        this.asked = true;
        this.lastAllowedTick = now;
        return true;
    }
}
