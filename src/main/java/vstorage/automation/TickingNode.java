package vstorage.automation;

import net.minecraft.server.level.ServerLevel;
import vstorage.network.NetworkGraphData;

/**
 * A block that acts on its own, driven by the level's one per-tick pass (OVERVIEW §4.7, §10).
 *
 * <p>Not a ticker, and the distinction is the whole point. A block entity implementing this does not register a
 * ticker with the chunk; it joins {@code NetworkGraphData}'s node set on load and is offered one operation per
 * tick from the single pass that set already existed for. A level with no such blocks reads {@code isEmpty} and
 * stops, and a block whose own interval has not elapsed costs one subtraction.
 *
 * <p>Two implementations, and they have nothing else in common: the three automation nodes (§4.7) and the Salvage
 * Bench with its automation switched on (§4.14). The interface exists so the tick pass does not have to name
 * either of them, which is what kept adding the second one to a one-line change.
 */
public interface TickingNode {
    /**
     * One operation, or nothing at all.
     *
     * @return true when something actually happened, which is the figure the Health tab reports as work done
     */
    boolean run(ServerLevel level, NetworkGraphData data, long gameTime);
}
