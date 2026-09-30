package vstorage.client;

import java.util.List;
import org.jspecify.annotations.Nullable;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.StripSyncPayload;
import vstorage.network.sync.NetworkItemEntry;

/**
 * What the client knows about the network while a backpack terminal strip is open (OVERVIEW §9.1).
 *
 * <p><b>A static rather than state on a menu, for the same reason {@link StationBankView} is one:</b> the screen
 * the strip is drawn on belongs to Sophisticated, so there is no menu of ours to hang it off and no container id
 * to route by. What replaces that as the discipline is that nothing here is ever <em>believed</em> — the server
 * re-decides every action from the player's real open backpack — and that it is cleared when the screen closes,
 * so a stale list can never be shown beside a different pack.
 *
 * <p>This class names no Sophisticated type on purpose, so the payload handler that fills it can be registered
 * unconditionally alongside every other one.
 */
public final class BackpackStripView {
    private BackpackStripView() {}

    private static List<NetworkItemEntry> entries = List.of();
    private static NetworkStatus status = NetworkStatus.INERT;
    private static boolean connected;
    private static boolean canCraft;
    private static String reasonKey = "";
    private static long revision = Long.MIN_VALUE;
    private static boolean synced;
    private static vstorage.settings.KeepList keepList = vstorage.settings.KeepList.DEFAULT;

    public static vstorage.settings.KeepList keepList() {
        return keepList;
    }

    public static void applyKeepList(vstorage.settings.KeepList settings) {
        keepList = settings;
    }

    /**
     * The strip's search text, handed to the terminal when the player swaps to it.
     *
     * <p>§9.1 asks the fallback swap to preserve search state; this is the whole of that. Taken rather than read,
     * so a terminal opened for any other reason does not inherit a search the player typed elsewhere.
     */
    private static @Nullable String pendingQuery;

    public static void apply(StripSyncPayload payload) {
        connected = payload.connected();
        reasonKey = payload.reasonKey();
        status = payload.status();
        canCraft = payload.canCraft();
        if (payload.connected()) {
            entries = payload.entries();
            revision = payload.revision();
        } else {
            entries = List.of();
            revision = Long.MIN_VALUE;
        }
        synced = true;
    }

    /** Forgets everything. Called when the storage screen closes. */
    public static void clear() {
        entries = List.of();
        status = NetworkStatus.INERT;
        connected = false;
        canCraft = false;
        reasonKey = "";
        revision = Long.MIN_VALUE;
        synced = false;
        keepList = vstorage.settings.KeepList.DEFAULT;
    }

    public static List<NetworkItemEntry> entries() {
        return entries;
    }

    public static NetworkStatus status() {
        return status;
    }

    public static boolean connected() {
        return connected;
    }

    public static boolean canCraft() { return canCraft; }

    public static String reasonKey() {
        return reasonKey;
    }

    /** The version the list was built from, sent back on the next poll so an idle network answers nothing. */
    public static long revision() {
        return revision;
    }

    /** Whether the server has answered at all yet, so "reading the network" and "empty" stay distinguishable. */
    public static boolean synced() {
        return synced;
    }

    public static void carryQuery(String query) {
        pendingQuery = query.isBlank() ? null : query;
    }

    /** The carried search text, once. */
    public static @Nullable String takeCarriedQuery() {
        String query = pendingQuery;
        pendingQuery = null;
        return query;
    }
}
