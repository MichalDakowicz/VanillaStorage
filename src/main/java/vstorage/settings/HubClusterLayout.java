package vstorage.settings;

/** Shared drawing and hit-test bounds for the Hub's compact cluster controls. */
public final class HubClusterLayout {
    public static final int SEARCH_Y = 64;
    public static final int LIST_Y = 84;

    public enum Control { FILTER_MODE, COMPONENTS, STICKY, GUARD, VOID, STRATEGY }

    public record Bounds(int x, int y, int width, int height) {
        public boolean contains(int px, int py) {
            return px >= this.x && px < this.x + this.width && py >= this.y && py < this.y + this.height;
        }
    }

    private HubClusterLayout() {}

    public static Bounds bounds(Control control, int width) {
        int column = control.ordinal() % 2;
        return new Bounds(6 + column * width / 2, 18 + control.ordinal() / 2 * 15, width / 2 - 12, 12);
    }

    public static Control at(int x, int y, int width) {
        for (Control control : Control.values()) if (bounds(control, width).contains(x, y)) return control;
        return null;
    }
}
