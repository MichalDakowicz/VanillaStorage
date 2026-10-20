package vstorage.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vstorage.client.FtbSidebarPlacement;

/** FTB's whole sidebar moves together: render origin, native hitbox and recipe-viewer exclusion (§9.3). */
@Pseudo
@Mixin(targets = "dev.ftb.mods.ftblibrary.sidebar.SidebarGroupGuiButton", remap = false)
abstract class FtbSidebarMixin {
    @Shadow int xRenderStart;
    @Shadow int yRenderStart;
    @Shadow public static Rect2i lastDrawnArea;
    @Shadow private void updateWidgetSize() {}

    @Inject(method = "extractContents", at = @At("HEAD"))
    private void vstorage$refreshSidebarPosition(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
            float partialTicks, CallbackInfo callback) {
        // FTB's initial constructor precedes the screen becoming current. Refresh native corner placement at
        // render time as well; Tool Link pane placement can change after the server's first station packet.
        this.updateWidgetSize();
    }

    @Inject(method = "updateWidgetSize", at = @At("TAIL"))
    private void vstorage$avoidToolPanels(CallbackInfo callback) {
        var widget = (AbstractWidget) (Object) this;
        var placed = FtbSidebarPlacement.place(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
        if (placed == null) return;
        this.xRenderStart += placed.getX() - widget.getX();
        this.yRenderStart += placed.getY() - widget.getY();
        widget.setX(placed.getX());
        widget.setY(placed.getY());
        lastDrawnArea = placed;
    }
}
