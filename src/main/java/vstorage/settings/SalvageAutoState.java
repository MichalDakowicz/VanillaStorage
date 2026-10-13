package vstorage.settings;

/** Authoritative reasons why a configured bench can or cannot run. */
public enum SalvageAutoState {
    SERVER_DISABLED, OFF, FILTER_REQUIRED, OFFLINE, REDSTONE, NO_ELIGIBLE, READY;

    public static SalvageAutoState choose(boolean serverAllows, boolean enabled, boolean filterReady,
            boolean online, boolean redstoneReady, int eligible) {
        if (!serverAllows) return SERVER_DISABLED;
        if (!enabled) return OFF;
        if (!filterReady) return FILTER_REQUIRED;
        if (!online) return OFFLINE;
        if (!redstoneReady) return REDSTONE;
        return eligible > 0 ? READY : NO_ELIGIBLE;
    }

    public static boolean filterReady(boolean blacklist, boolean empty) {
        return blacklist || !empty;
    }
}
