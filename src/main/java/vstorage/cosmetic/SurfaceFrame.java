package vstorage.cosmetic;

import java.util.ArrayList;
import java.util.List;

/**
 * Constant-scale copper field and two-pixel frames around a coplanar half-grid region (§8.7).
 *
 * <p><b>One source texel always covers one model pixel.</b> Old partial faces squeezed a complete 16px
 * sprite into 8px. Here a cut edge samples the existing frame's edge strip while the field keeps its native
 * scale. Connected cells, including cells in a neighbouring full block, contribute to the same silhouette.
 * Whole full faces retain the inexpensive one/four-quad connected-tile path. Irregular silhouettes use
 * greedy rectangles over affine texture samples, never overlapping per-element boxes or coplanar overlays.
 */
public final class SurfaceFrame {
    public static final int CENTER = bit(0, 0) | bit(1, 0) | bit(0, 1) | bit(1, 1);
    private SurfaceFrame() {}

    public record Patch(int x0, int y0, int x1, int y1, int tile, int u0, int v0) {
        public int u1() { return this.u0 + this.x1 - this.x0; }
        public int v1() { return this.v0 + this.y1 - this.y0; }
    }

    private record Sample(int tile, int du, int dv) {}

    public static int bit(int u, int v) { return 1 << (u + 1 + 4 * (v + 1)); }

    public static boolean inside(int mask, int x, int y) {
        int u = Math.floorDiv(x, 8), v = Math.floorDiv(y, 8);
        return u >= -1 && u <= 2 && v >= -1 && v <= 2 && (mask & bit(u, v)) != 0;
    }

    /**
     * Keep inward folds unframed without drawing the solid continuation that hides the seam (§8.7).
     * The separate masks matter on both faces of a stair fold: the backing continues through the lower
     * tread into the upper step, while the riser continues down into the lower step. Sampling that backing
     * first preserves the existing edge-strip UVs; clipping before sampling would put the old border back.
     */
    public static List<Patch> mesh(int mask, int frameMask) {
        if ((mask & ~frameMask) != 0) throw new IllegalArgumentException("Visible cells need solid backing");
        if (mask == frameMask) return mesh(mask);
        if ((mask & CENTER) == 0) return List.of();
        Sample[] pixels = new Sample[256];
        for (Patch patch : mesh(frameMask)) {
            var sample = new Sample(patch.tile(), patch.u0() - patch.x0(), patch.v0() - patch.y0());
            for (int y = patch.y0(); y < patch.y1(); y++) for (int x = patch.x0(); x < patch.x1(); x++) {
                if (inside(mask, x, y)) pixels[x + 16 * y] = sample;
            }
        }
        return rectangles(pixels);
    }

    public static List<Patch> mesh(int mask) {
        if ((mask & CENTER) == 0) return List.of();
        var full = fullFace(mask);
        if (full != null) return full;
        var rectangle = isolatedRectangle(mask);
        if (rectangle != null) return rectangle;
        Sample[] pixels = new Sample[256];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            if (inside(mask, x, y)) pixels[x + 16 * y] = sample(mask, x, y);
        }
        return rectangles(pixels);
    }

    private static List<Patch> rectangles(Sample[] pixels) {
        var result = new ArrayList<Patch>();
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            Sample sample = pixels[x + 16 * y];
            if (sample == null) continue;
            int width = 1;
            while (x + width < 16 && sample.equals(pixels[x + width + 16 * y])) width++;
            int height = 1;
            rows: while (y + height < 16) {
                for (int i = 0; i < width; i++) if (!sample.equals(pixels[x + i + 16 * (y + height)])) break rows;
                height++;
            }
            result.add(new Patch(x, y, x + width, y + height, sample.tile(), x + sample.du(), y + sample.dv()));
            for (int j = 0; j < height; j++) for (int i = 0; i < width; i++) pixels[x + i + 16 * (y + j)] = null;
        }
        return List.copyOf(result);
    }

    private static List<Patch> fullFace(int mask) {
        if ((mask & CENTER) != CENTER) return null;
        int[] pairs = {bit(-1, 0) | bit(-1, 1), bit(2, 0) | bit(2, 1),
                bit(0, -1) | bit(1, -1), bit(0, 2) | bit(1, 2)};
        int ring = 0;
        for (int i = 0; i < pairs.length; i++) {
            int side = mask & pairs[i];
            if (side != 0 && side != pairs[i]) return null;
            if (side != 0) ring |= 1 << i;
        }
        int[] corners = {bit(-1, -1), bit(2, -1), bit(-1, 2), bit(2, 2)};
        for (int i = 0; i < corners.length; i++) if ((mask & corners[i]) != 0) ring |= 1 << (4 + i);
        int whole = BaseCoatTile.wholeFaceTile(ring);
        if (whole >= 0) return List.of(new Patch(0, 0, 16, 16, whole, 0, 0));
        var result = new ArrayList<Patch>(4);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) {
            result.add(new Patch(x * 8, y * 8, x * 8 + 8, y * 8 + 8,
                    BaseCoatTile.quadrantTile(ring, x != 0, y != 0), x * 8, y * 8));
        }
        return List.copyOf(result);
    }

    private static List<Patch> isolatedRectangle(int mask) {
        if ((mask & ~CENTER) != 0) return null;
        int x0 = 16, y0 = 16, x1 = 0, y1 = 0;
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) if ((mask & bit(x, y)) != 0) {
            x0 = Math.min(x0, x * 8); y0 = Math.min(y0, y * 8);
            x1 = Math.max(x1, x * 8 + 8); y1 = Math.max(y1, y * 8 + 8);
        }
        if (Integer.bitCount(mask) * 64 != (x1 - x0) * (y1 - y0)) return null;
        // A full-width slab side needs only three strips. The middle column tile keeps its side borders;
        // whole framed top/bottom strips already contain both corners. Avoid nine quads on this common face.
        if (x1 - x0 == 16) return List.of(
                new Patch(x0, y0, x1, y0 + 2, BaseCoatTile.ISOLATED, 0, 0),
                new Patch(x0, y0 + 2, x1, y1 - 2, BaseCoatTile.COLUMN, 0, y0 + 2),
                new Patch(x0, y1 - 2, x1, y1, BaseCoatTile.ISOLATED, 0, 14));
        if (y1 - y0 == 16) return List.of(
                new Patch(x0, y0, x0 + 2, y1, BaseCoatTile.ISOLATED, 0, 0),
                new Patch(x0 + 2, y0, x1 - 2, y1, BaseCoatTile.ROW, x0 + 2, 0),
                new Patch(x1 - 2, y0, x1, y1, BaseCoatTile.ISOLATED, 14, 0));
        int[] xs = {x0, x0 + 2, x1 - 2, x1}, ys = {y0, y0 + 2, y1 - 2, y1};
        var result = new ArrayList<Patch>(9);
        for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) {
            int tile = x == 1 ? (y == 1 ? BaseCoatTile.INTERIOR : BaseCoatTile.ROW)
                    : y == 1 ? BaseCoatTile.COLUMN : BaseCoatTile.ISOLATED;
            int u = x == 0 ? 0 : x == 2 ? 14 : xs[x];
            int v = y == 0 ? 0 : y == 2 ? 14 : ys[y];
            result.add(new Patch(xs[x], ys[y], xs[x + 1], ys[y + 1], tile, u, v));
        }
        return List.copyOf(result);
    }

    private static Sample sample(int mask, int x, int y) {
        for (int distance = 1; distance <= 2; distance++) {
            int axes = 0, diagonals = 0;
            for (int dy = -distance; dy <= distance; dy++) for (int dx = -distance; dx <= distance; dx++) {
                if (Math.max(Math.abs(dx), Math.abs(dy)) != distance || inside(mask, x + dx, y + dy)) continue;
                int sx = Integer.signum(dx), sy = Integer.signum(dy);
                if (Math.abs(dx) > Math.abs(dy)) axes |= sx < 0 ? 1 : 2;
                else if (Math.abs(dy) > Math.abs(dx)) axes |= sy < 0 ? 4 : 8;
                else diagonals |= (sx < 0 ? 1 : 2) | (sy < 0 ? 4 : 8);
            }
            int normal = axes != 0 ? axes : diagonals;
            if (normal == 0) continue;
            int u = (normal & 1) != 0 ? distance - 1 : (normal & 2) != 0 ? 16 - distance : x;
            int v = (normal & 4) != 0 ? distance - 1 : (normal & 8) != 0 ? 16 - distance : y;
            int tile = (normal & 3) == 0 ? BaseCoatTile.ROW : (normal & 12) == 0 ? BaseCoatTile.COLUMN
                    : axes != 0 ? BaseCoatTile.ISOLATED : BaseCoatTile.CORNER;
            return new Sample(tile, u - x, v - y);
        }
        return new Sample(BaseCoatTile.INTERIOR, 0, 0);
    }
}
