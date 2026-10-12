package vstorage.settings;

import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Directional search synchronization shared by both terminal views (OVERVIEW §7, §9.3).
 *
 * <p><b>A received query never echoes back.</b> Setting an EditBox invokes its responder synchronously;
 * suppressing that callback prevents a one-way incoming link from accidentally becoming two-way. Selecting
 * an incoming mode adopts the viewer immediately; selecting an outgoing mode publishes the terminal instead.
 */
public final class SearchSyncSession {
    private final Consumer<String> setTerminal;
    private final Consumer<String> setViewer;
    private SearchSyncMode mode = SearchSyncMode.SEPARATE;
    private @Nullable String lastViewerQuery;
    private boolean applyingViewer;

    public SearchSyncSession(Consumer<String> setTerminal, Consumer<String> setViewer) {
        this.setTerminal = setTerminal;
        this.setViewer = setViewer;
    }

    public SearchSyncMode mode() { return this.mode; }

    public void select(SearchSyncMode mode, String terminalQuery, @Nullable String viewerQuery) {
        this.mode = mode;
        this.lastViewerQuery = viewerQuery;
        if (mode.fromViewer() && viewerQuery != null) this.applyViewer(viewerQuery);
        else if (mode.toViewer()) this.terminalChanged(terminalQuery);
    }

    public void terminalChanged(String query) {
        if (!this.mode.toViewer() || this.applyingViewer) return;
        this.lastViewerQuery = query;
        this.setViewer.accept(query);
    }

    public void poll(@Nullable String viewerQuery) {
        if (!this.mode.fromViewer() || viewerQuery == null || viewerQuery.equals(this.lastViewerQuery)) return;
        this.lastViewerQuery = viewerQuery;
        this.applyViewer(viewerQuery);
    }

    private void applyViewer(String query) {
        this.applyingViewer = true;
        try {
            this.setTerminal.accept(query);
        } finally {
            this.applyingViewer = false;
        }
    }
}
