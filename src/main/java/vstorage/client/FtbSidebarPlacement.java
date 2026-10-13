package vstorage.client;

import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import org.jspecify.annotations.Nullable;
import vstorage.client.screen.TerminalScreen;
import vstorage.settings.OverlayPlacement;

/** Only Cellar's own cards/Tool Link compositions participate; native FTB preferences remain untouched. */
public final class FtbSidebarPlacement {
    private FtbSidebarPlacement() {}

    public static @Nullable Rect2i place(int x, int y, int width, int height) {
        var minecraft = Minecraft.getInstance();
        var screen = minecraft.gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container)) return null;
        var areas = new ArrayList<Rect2i>(StationPanelView.overlayAreas(screen));
        if (screen.getClass().getName().startsWith("vstorage.")) {
            areas.add(new Rect2i(container.getLeftPos(), container.getTopPos(), container.getImageWidth(), container.getImageHeight()));
            if (screen instanceof TerminalScreen terminal) areas.addAll(terminal.sideTabOverflowAreas());
        }
        if (net.neoforged.fml.ModList.get().isLoaded("sophisticatedcore"))
            areas.addAll(vstorage.compat.sophisticated.BackpackOverlayAreas.of(screen));
        if (areas.isEmpty()) return null;
        var bounds = areas.stream().map(area -> new OverlayPlacement.Bounds(area.getX(), area.getY(), area.getWidth(), area.getHeight())).toList();
        var moved = OverlayPlacement.find(new OverlayPlacement.Bounds(x, y, width, height),
                minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight(), bounds).orElse(null);
        return moved == null ? null : new Rect2i(moved.x(), moved.y(), moved.width(), moved.height());
    }
}
