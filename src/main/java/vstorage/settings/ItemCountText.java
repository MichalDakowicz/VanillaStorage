package vstorage.settings;

import java.util.Locale;

/** Compact stock labels and their pixel budget for sixteen-pixel item icons (OVERVIEW §7). */
public final class ItemCountText {
    private static final String[] UNITS = {"K", "M", "B", "T", "Q", "E"};

    private ItemCountText() {}

    public static String compact(long count) {
        if (count < 1_000) return Long.toString(count);
        double value = count / 1_000.0;
        int unit = 0;
        // Promote at the rounding boundary too: 999,999 must not become a wider and misleading "1000K".
        // E is enough for every positive long; the old B ceiling rendered billions of billions as ten digits.
        while (value >= 999.5 && unit < UNITS.length - 1) {
            value /= 1_000.0;
            unit++;
        }
        String number = value >= 100 ? Long.toString(Math.round(value)) : String.format(Locale.ROOT, "%.1f", value);
        if (number.endsWith(".0")) number = number.substring(0, number.length() - 2);
        return number + UNITS[unit];
    }

    /** Include the one-pixel text shadow; custom fonts must fit as well as vanilla digits. */
    public static float scale(int textWidth) {
        return Math.min(0.75F, 16.0F / (Math.max(0, textWidth) + 1.0F));
    }
}
