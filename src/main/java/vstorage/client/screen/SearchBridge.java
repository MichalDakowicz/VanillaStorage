package vstorage.client.screen;

import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * The seam between the terminal's search box and whatever recipe viewer is installed (OVERVIEW §7, §9.3).
 *
 * <p>Two-way search sync means the terminal has to talk to JEI, and JEI is a soft dependency — so the screen
 * must never name a JEI class. This holder is the indirection that makes that true: the compat plugin fills it
 * in when its runtime becomes available, and with no recipe viewer installed every call here is a null check
 * that does nothing.
 *
 * <p>Deliberately not an interface with implementations per mod. There is exactly one thing to sync — a string
 * — and a pair of function references is a smaller surface than a plugin API of our own for a feature this
 * size. EMI and REI plug in the same way when their support lands.
 */
public final class SearchBridge {
    private static @Nullable Consumer<String> push;
    private static @Nullable Supplier<String> pull;

    private SearchBridge() {}

    /** Called by a compat plugin when its runtime appears. Both may be null to disconnect. */
    public static void connect(@Nullable Consumer<String> push, @Nullable Supplier<String> pull) {
        SearchBridge.push = push;
        SearchBridge.pull = pull;
    }

    public static boolean isConnected() {
        return push != null && pull != null;
    }

    /** Sends the terminal's query to the recipe viewer. */
    public static void push(String query) {
        Consumer<String> target = push;
        if (target != null) {
            target.accept(query);
        }
    }

    /** The recipe viewer's current query, or {@code null} when nothing is connected. */
    public static @Nullable String pull() {
        Supplier<String> source = pull;
        return source == null ? null : source.get();
    }
}
