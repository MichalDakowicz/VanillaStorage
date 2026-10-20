package vstorage.compat.sophisticated;

import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase;

/** Client-only, loaded through Core's guard; optional side terminal and native backpack are one occupied area. */
public final class BackpackOverlayAreas {
    private BackpackOverlayAreas() {}

    public static List<Rect2i> of(Screen screen) {
        if (!(screen instanceof StorageScreenBase<?> storage)) return List.of();
        if (storage.getUpgradeSettingsControl() == null) return List.of();
        var tab = storage.getUpgradeSettingsControl().children().stream()
                .filter(BackpackTerminalTab.class::isInstance).map(BackpackTerminalTab.class::cast)
                .filter(BackpackTerminalTab::terminalOpen).findFirst().orElse(null);
        return tab == null ? List.of() : List.of(
                new Rect2i(tab.getX(), tab.getY(), tab.getWidth(), tab.getHeight()),
                new Rect2i(storage.getLeftPos(), storage.getTopPos(), storage.getImageWidth(), storage.getImageHeight()));
    }
}
