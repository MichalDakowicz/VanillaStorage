package vstorage.client;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.gui.screens.Screen;

/**
 * Identifies native Tool Link screens rendered inside another menu (§4.10, §7).
 *
 * <p><b>Embedded screens never own global overlays.</b> Their initialization still fires ordinary screen
 * callbacks, but their local origin and scaled viewport are not the active menu's coordinate system. Mark
 * them before initialization so optional integrations can preserve the outer screen's state. Weak keys
 * avoid retaining obsolete station menus after switching pages or closing the terminal.
 */
public final class EmbeddedScreens {
    private static final Set<Screen> SCREENS = Collections.newSetFromMap(new WeakHashMap<>());

    private EmbeddedScreens() {}

    public static void mark(Screen screen) { SCREENS.add(screen); }

    public static boolean contains(Screen screen) { return SCREENS.contains(screen); }
}
