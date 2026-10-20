package vstorage.crafting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecentCraftsTest {
    @Test
    void newOutputsLeadAndOtherItemsKeepSelectedOrder() {
        var recent = new RecentCrafts<String>();
        recent.mark("zinc");
        recent.mark("iron");
        var rows = new ArrayList<>(List.of("apple", "iron", "stone", "zinc"));
        rows.sort(Comparator.comparingLong(recent::rank).reversed());
        assertEquals(List.of("iron", "zinc", "apple", "stone"), rows);
    }

    @Test
    void craftingSameOutputAgainMovesItAhead() {
        var recent = new RecentCrafts<String>();
        recent.mark("zinc");
        recent.mark("iron");
        recent.mark("zinc");
        assertTrue(recent.rank("zinc") > recent.rank("iron"));
        assertEquals(3, recent.revision());
    }

    @Test
    void reopeningStartsWithNoPins() {
        var oldSession = new RecentCrafts<String>();
        oldSession.mark("iron");
        assertEquals(0, new RecentCrafts<String>().rank("iron"));
        assertEquals(1, oldSession.rank("iron"));
    }
}
