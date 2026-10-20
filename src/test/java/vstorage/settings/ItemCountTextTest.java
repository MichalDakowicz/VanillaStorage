package vstorage.settings;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ItemCountTextTest {
    @Test
    void smallCountsStayExactAndThousandsKeepUsefulPrecision() {
        assertEquals("0", ItemCountText.compact(0));
        assertEquals("64", ItemCountText.compact(64));
        assertEquals("999", ItemCountText.compact(999));
        assertEquals("1K", ItemCountText.compact(1_000));
        assertEquals("12.3K", ItemCountText.compact(12_345));
        assertEquals("999K", ItemCountText.compact(999_499));
    }

    @Test
    void roundingPromotesUnitsInsteadOfDrawing1000K() {
        assertEquals("1M", ItemCountText.compact(999_500));
        assertEquals("1M", ItemCountText.compact(999_999));
        assertEquals("1B", ItemCountText.compact(999_999_999));
        assertEquals("1T", ItemCountText.compact(999_999_999_999L));
    }

    @Test
    void everyLongCountHasBoundedLabelIncludingAboveBillions() {
        assertEquals("1T", ItemCountText.compact(1_000_000_000_000L));
        assertEquals("1Q", ItemCountText.compact(1_000_000_000_000_000L));
        assertEquals("1E", ItemCountText.compact(1_000_000_000_000_000_000L));
        assertEquals("9.2E", ItemCountText.compact(Long.MAX_VALUE));
    }

    @Test
    void wideCustomFontsAndShadowStayInsideIcon() {
        for (int width : new int[]{0, 6, 12, 18, 27, 64, 128}) {
            float scale = ItemCountText.scale(width);
            assertTrue(scale > 0 && scale <= 0.75F);
            assertTrue((width + 1) * scale <= 16.001F);
        }
    }
}
