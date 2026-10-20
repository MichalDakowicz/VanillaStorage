package vstorage.settings;

/** Fits label-sized tabs to a fixed strip while keeping every tab selectable. */
public final class TabWidths {
    private TabWidths() {}

    /** Available width excludes gaps. Desired widths include label padding. */
    public static int[] fit(int[] desired, int available, int minimumWidth) {
        int[] result = new int[desired.length];
        if (desired.length == 0 || available <= 0) return result;
        int minimum = Math.min(Math.max(0, minimumWidth), available / desired.length);
        long flex = 0;
        for (int width : desired) flex += Math.max(0, width - minimum);
        int remaining = available - minimum * desired.length;
        if (flex <= remaining) {
            int spare = remaining - (int) flex;
            for (int i = 0; i < result.length; i++) {
                result[i] = Math.max(minimum, desired[i]) + spare / result.length
                        + (i < spare % result.length ? 1 : 0);
            }
        } else {
            for (int i = 0; i < result.length; i++) {
                int weight = Math.max(0, desired[i] - minimum);
                int extra = flex == 0 ? 0 : (int) ((long) remaining * weight / flex);
                result[i] = minimum + extra;
                remaining -= extra;
                flex -= weight;
            }
        }
        return result;
    }
}
