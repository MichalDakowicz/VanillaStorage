package vstorage.settings;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

/** Nearest visible position for an optional overlay outside occupied cards; no game or renderer dependency. */
public final class OverlayPlacement {
    private OverlayPlacement() {}
    public record Bounds(int x, int y, int width, int height) {
        public boolean overlaps(Bounds other) {
            return this.x < other.x + other.width && other.x < this.x + this.width
                    && this.y < other.y + other.height && other.y < this.y + this.height;
        }
    }

    public static Optional<Bounds> find(Bounds preferred, int screenWidth, int screenHeight, List<Bounds> occupied) {
        int maxX = screenWidth - preferred.width;
        int maxY = screenHeight - preferred.height;
        if (preferred.width <= 0 || preferred.height <= 0 || maxX < 0 || maxY < 0) return Optional.empty();
        var xs = new LinkedHashSet<Integer>();
        var ys = new LinkedHashSet<Integer>();
        xs.add(Math.clamp(preferred.x, 0, maxX)); ys.add(Math.clamp(preferred.y, 0, maxY));
        xs.add(0); xs.add(maxX); ys.add(0); ys.add(maxY);
        for (Bounds bounds : occupied) {
            xs.add(Math.clamp(bounds.x - preferred.width - 3, 0, maxX));
            xs.add(Math.clamp(bounds.x + bounds.width + 3, 0, maxX));
            ys.add(Math.clamp(bounds.y - preferred.height - 3, 0, maxY));
            ys.add(Math.clamp(bounds.y + bounds.height + 3, 0, maxY));
        }
        Bounds best = null;
        long distance = Long.MAX_VALUE;
        for (int x : xs) for (int y : ys) {
            var candidate = new Bounds(x, y, preferred.width, preferred.height);
            if (occupied.stream().anyMatch(candidate::overlaps)) continue;
            long dx = (long) x - preferred.x, dy = (long) y - preferred.y;
            long cost = dx * dx + dy * dy;
            if (cost < distance) { best = candidate; distance = cost; }
        }
        return Optional.ofNullable(best);
    }
}
