package vstorage.settings;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TabWidthsTest {
    @Test
    void sevenHubTabsFitAndRemainSelectable() {
        int[] widths = TabWidths.fit(new int[] {30, 33, 46, 52, 45, 46, 41}, 304 - 6 * 2, 24);
        assertEquals(7, widths.length);
        assertEquals(304, Arrays.stream(widths).sum() + 6 * 2);
        assertTrue(Arrays.stream(widths).allMatch(width -> width >= 24));
    }

    @Test
    void wideFontsAndTranslationsCannotPushLastTabOutsideHub() {
        for (int[] desired : new int[][] {{10, 200, 60, 1000, 250, 300, 50},
                {Integer.MAX_VALUE, 200, Integer.MAX_VALUE, 50, 60, 200, 300}}) {
            int[] widths = TabWidths.fit(desired, 292, 24);
            assertEquals(292, Arrays.stream(widths).sum());
            assertTrue(Arrays.stream(widths).allMatch(width -> width >= 24));
            assertTrue(widths[6] >= 24, "last tab must retain a clickable area");
        }
    }

    @Test
    void shortLabelsKeepNaturalWidthAndShareSpareSpace() {
        int[] desired = {30, 33, 36, 32, 35, 36, 31};
        int[] widths = TabWidths.fit(desired, 292, 24);
        for (int i = 0; i < widths.length; i++) assertTrue(widths[i] >= desired[i]);
        assertEquals(292, Arrays.stream(widths).sum());
    }
}
