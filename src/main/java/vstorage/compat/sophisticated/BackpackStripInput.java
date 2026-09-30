package vstorage.compat.sophisticated;

import java.util.List;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.MouseButtonEvent;
import net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase;
import org.jspecify.annotations.Nullable;

/**
 * The screen's input entry point for terminal tabs on the left (OVERVIEW §9.1).
 *
 * <p><b>Draw and dispatch have different parent bounds.</b> Core renders every tab directly, but its screen
 * first hit-tests the right-hand tab control when dispatching input. Moving one child left therefore paints
 * a working-looking panel that receives no clicks at all. This root listener reaches the same native tab
 * objects through their actual rectangles; Core still draws them and owns their open/close callbacks.
 *
 * <p>The children are looked up live. Installing or removing an upgrade rebuilds Core's tab control without
 * reinitializing the whole screen, so retaining the tabs found at Init.Post would dispatch to stale widgets.
 * ContainerEventHandler supplies the nested focus, keyboard, scroll and drag behavior rather than forwarding
 * only mouse presses and leaving the search field or scrollbar broken.
 */
final class BackpackStripInput implements ContainerEventHandler {
    private final StorageScreenBase<?> screen;
    private @Nullable GuiEventListener focused;
    private boolean dragging;

    BackpackStripInput(StorageScreenBase<?> screen) {
        this.screen = screen;
    }

    @Override
    public List<? extends GuiEventListener> children() {
        return this.screen.getUpgradeSettingsControl().children().stream()
                .filter(BackpackTerminalTab.class::isInstance).toList();
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return this.dragging || this.children().stream().anyMatch(child -> child.isMouseOver(mouseX, mouseY)
                || ((BackpackTerminalTab) child).isSearchFocused());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        this.children().forEach(child -> ((BackpackTerminalTab) child).unfocusSearchOutside(event.x(), event.y()));
        var child = this.getChildAt(event.x(), event.y());
        if (child.isEmpty() || !child.get().mouseClicked(event, doubleClick)) {
            // An unhandled click over the window may be a real crafting slot. Leave it to Core's menu path.
            return false;
        }
        this.setFocused(child.get());
        if (event.button() == 0 || event.button() == 1) {
            this.setDragging(true);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        GuiEventListener child = this.getFocused();
        this.dragging = false;
        return child != null && child.mouseReleased(event);
    }

    @Override
    public boolean isDragging() {
        return this.dragging;
    }

    @Override
    public void setDragging(boolean dragging) {
        this.dragging = dragging;
    }

    @Override
    public @Nullable GuiEventListener getFocused() {
        if (this.focused != null && !this.children().contains(this.focused)) {
            this.focused = null;
            this.dragging = false;
        }
        return this.focused;
    }

    @Override
    public void setFocused(@Nullable GuiEventListener focused) {
        this.focused = focused;
    }

    @Override
    public void setFocused(boolean focused) {
        if (!focused && this.focused != null) {
            this.focused.setFocused(false);
            this.focused = null;
            this.dragging = false;
        }
    }
}
