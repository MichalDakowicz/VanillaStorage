package vstorage.cosmetic;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.function.LongPredicate;
import vstorage.network.graph.PackedPos;

/**
 * Which blocks a copy-from reaches (OVERVIEW §8.3).
 *
 * <p>Deliberately free of Minecraft: "every block of this kind touching this one" is a flood fill, and a flood
 * fill with a cap on it is the sort of thing that is either right or subtly wrong forever. Expressed as a
 * predicate over packed positions, it is a dozen lines and a unit test — see {@code PaintScopeTest} — instead of
 * something only a live world can exercise.
 *
 * <p>The third scope, "every block of this kind on the network", is not here: that one is a filter over a set the
 * wiring graph already holds, so it is a one-line stream in the caller rather than an algorithm.
 */
public final class PaintScope {

    private PaintScope() {}

    /**
     * Every position reachable from {@code start} through face-sharing neighbours that {@code sameKind} accepts.
     *
     * <p><b>The start is included even if the predicate would reject it</b>, and the caller relies on that: the
     * source block is by definition of the same kind as itself, and asking the predicate about it would mean the
     * caller had to keep the two answers in step.
     *
     * <p><b>Insertion-ordered</b> so that a paint bigger than the cap is the {@code limit} blocks <em>nearest</em>
     * the source rather than an arbitrary {@code limit} of them. A player who paints half a wall and sees where
     * it stopped can finish the job; a player who paints a scattered half of it cannot.
     *
     * @param limit the most positions to return, including the start; the fill stops rather than throwing
     */
    public static LongSet touching(long start, LongPredicate sameKind, int limit) {
        LongLinkedOpenHashSet found = new LongLinkedOpenHashSet();
        if (limit <= 0) {
            return found;
        }
        found.add(start);

        LongArrayFIFOQueue frontier = new LongArrayFIFOQueue();
        frontier.enqueue(start);
        long[] neighbours = new long[PackedPos.FACE_COUNT];

        while (!frontier.isEmpty() && found.size() < limit) {
            long current = frontier.dequeueLong();
            PackedPos.neighbors(current, neighbours);
            for (long neighbour : neighbours) {
                if (found.size() >= limit) {
                    break;
                }
                if (!found.contains(neighbour) && sameKind.test(neighbour)) {
                    found.add(neighbour);
                    frontier.enqueue(neighbour);
                }
            }
        }
        return found;
    }
}
