package vstorage.settings;

/** The four player-visible search relationships (OVERVIEW §7, §9.3). */
public enum SearchSyncMode {
    BOTH_WAYS(true, true, "↔", "both"),
    SEPARATE(false, false, "×", "separate"),
    TERMINAL_TO_JEI(true, false, "→", "terminal_to_jei"),
    JEI_TO_TERMINAL(false, true, "←", "jei_to_terminal");

    private final boolean toViewer;
    private final boolean fromViewer;
    private final String symbol;
    private final String key;

    SearchSyncMode(boolean toViewer, boolean fromViewer, String symbol, String key) {
        this.toViewer = toViewer;
        this.fromViewer = fromViewer;
        this.symbol = symbol;
        this.key = key;
    }

    public boolean toViewer() { return this.toViewer; }
    public boolean fromViewer() { return this.fromViewer; }
    public String symbol() { return this.symbol; }
    public String translationKey() { return "gui.vstorage.search_sync." + this.key; }
    public SearchSyncMode next() { return values()[(this.ordinal() + 1) % values().length]; }
}
