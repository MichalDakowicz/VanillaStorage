package vstorage.crafting;

import java.util.HashMap;
import java.util.Map;

/** Temporary display priority for outputs actually made while a terminal is open (OVERVIEW §4.6). */
public final class RecentCrafts<T> {
    private final Map<T, Long> ranks = new HashMap<>();
    private long revision;

    public void mark(T item) {
        this.ranks.put(item, ++this.revision);
    }

    /** Newer crafts sort first; ordinary items all share zero and retain the selected sort. */
    public long rank(T item) {
        return this.ranks.getOrDefault(item, 0L);
    }

    public long revision() {
        return this.revision;
    }
}
