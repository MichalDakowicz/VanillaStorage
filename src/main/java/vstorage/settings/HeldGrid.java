package vstorage.settings;

import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * Keeps grid identities in their cells during a held transfer gesture (OVERVIEW §7).
 *
 * <p><b>Counts refresh, positions do not.</b> Removing a depleted row would slide a different item under
 * the next click, so missing identities become zero-count placeholders until release. New identities and
 * filter/sort changes from stock updates also wait until release. Explicit user view changes reset the hold.
 * Current rows are separate from sorted matches: falling below a count filter must not invent a zero count.
 */
public final class HeldGrid<T, K> {
    private final Function<T, K> identity;
    private final UnaryOperator<T> empty;
    private List<T> rows;
    private boolean holding;

    public HeldGrid(Function<T, K> identity, UnaryOperator<T> empty) {
        this.identity = identity;
        this.empty = empty;
    }

    public boolean holding() { return this.holding; }

    /** Search, sorting and group expansion are deliberate layout changes, so they start a fresh hold. */
    public void reset() { this.rows = null; }

    public List<T> update(List<T> sortedMatches, List<T> current, boolean hold) {
        this.holding = hold;
        if (!hold || this.rows == null || this.rows.isEmpty()) {
            this.rows = List.copyOf(sortedMatches);
        } else {
            var latest = new HashMap<K, T>();
            for (T row : current) latest.put(this.identity.apply(row), row);
            this.rows = this.rows.stream().map(previous -> {
                T live = latest.get(this.identity.apply(previous));
                return live == null ? this.empty.apply(previous) : live;
            }).toList();
        }
        return this.rows;
    }
}
