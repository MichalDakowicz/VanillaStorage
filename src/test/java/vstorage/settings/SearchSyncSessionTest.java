package vstorage.settings;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class SearchSyncSessionTest {
    private static final class Boxes {
        String terminal = "terminal";
        String viewer = "viewer";
        final List<String> sent = new ArrayList<>();
        final SearchSyncSession sync = new SearchSyncSession(query -> {
            this.terminal = query;
            this.sync.terminalChanged(query); // EditBox's responder fires synchronously on setValue.
        }, query -> {
            this.viewer = query;
            this.sent.add(query);
        });

        void select(SearchSyncMode mode) { this.sync.select(mode, this.terminal, this.viewer); }
        void type(String query) { this.terminal = query; this.sync.terminalChanged(query); }
    }

    @Test
    void separateSearchesNeverWriteEitherOtherBox() {
        var boxes = new Boxes();
        boxes.select(SearchSyncMode.SEPARATE);
        boxes.type("iron");
        boxes.sync.poll("gold");
        assertEquals("iron", boxes.terminal);
        assertEquals("viewer", boxes.viewer);
        assertTrue(boxes.sent.isEmpty());
    }

    @Test
    void terminalToViewerPublishesImmediatelyAndIgnoresIncomingChanges() {
        var boxes = new Boxes();
        boxes.select(SearchSyncMode.TERMINAL_TO_JEI);
        assertEquals("terminal", boxes.viewer);
        boxes.type("iron");
        boxes.sync.poll("gold");
        assertEquals("iron", boxes.terminal);
        assertEquals(List.of("terminal", "iron"), boxes.sent);
    }

    @Test
    void viewerToTerminalAdoptsImmediatelyAndDoesNotEchoOrPublishTyping() {
        var boxes = new Boxes();
        boxes.select(SearchSyncMode.JEI_TO_TERMINAL);
        assertEquals("viewer", boxes.terminal);
        boxes.type("iron");
        boxes.sync.poll("gold");
        assertEquals("gold", boxes.terminal);
        assertTrue(boxes.sent.isEmpty());
        // Clearing JEI is a real update, not a missing query.
        boxes.sync.poll("");
        assertEquals("", boxes.terminal);
    }

    @Test
    void bothDirectionsWorkWithoutResponderEchoes() {
        var boxes = new Boxes();
        boxes.select(SearchSyncMode.BOTH_WAYS);
        assertEquals("viewer", boxes.terminal);
        assertTrue(boxes.sent.isEmpty());
        boxes.type("iron");
        boxes.sync.poll("iron");
        boxes.sync.poll("gold");
        assertEquals("gold", boxes.terminal);
        assertEquals(List.of("iron"), boxes.sent);
    }

    @Test
    void switchingDirectionUsesNewSourceEvenWhenItsQueryDidNotChange() {
        var boxes = new Boxes();
        boxes.select(SearchSyncMode.SEPARATE);
        boxes.type("iron");
        boxes.select(SearchSyncMode.JEI_TO_TERMINAL);
        assertEquals("viewer", boxes.terminal);
        boxes.select(SearchSyncMode.SEPARATE);
        boxes.type("gold");
        boxes.select(SearchSyncMode.TERMINAL_TO_JEI);
        assertEquals("gold", boxes.viewer);
        assertEquals(List.of("gold"), boxes.sent);
    }

    @Test
    void unavailableViewerPreservesTerminalUntilItConnects() {
        var boxes = new Boxes();
        boxes.sync.select(SearchSyncMode.JEI_TO_TERMINAL, boxes.terminal, null);
        boxes.sync.poll(null);
        assertEquals("terminal", boxes.terminal);
        boxes.sync.poll("connected");
        assertEquals("connected", boxes.terminal);
    }

    @Test
    void cycleVisitsEachDirectionOnceBeforeReturning() {
        var seen = new HashSet<SearchSyncMode>();
        var mode = SearchSyncMode.BOTH_WAYS;
        for (int i = 0; i < 4; i++) { assertTrue(seen.add(mode)); mode = mode.next(); }
        assertEquals(SearchSyncMode.BOTH_WAYS, mode);
        assertEquals(4, seen.size());
    }
}
