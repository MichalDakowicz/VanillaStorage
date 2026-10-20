package vstorage.mixin.client;

import net.blay09.mods.trashslot.api.layout.TrashSlotContainerContext;
import net.blay09.mods.trashslot.client.ContainerSettings;
import net.blay09.mods.trashslot.client.TrashSlotGuiHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vstorage.compat.trashslot.TrashSlotSupport;

/** Refresh native anchor coordinates before TrashSlot uses them for drawing and hit testing (§7). */
@Pseudo
@Mixin(targets = "net.blay09.mods.trashslot.client.gui.TrashSlotComponent", remap = false)
abstract class TrashSlotComponentMixin {
    @Shadow @Final private TrashSlotContainerContext context;
    @Shadow @Final private ContainerSettings settings;
    @Shadow private boolean isDragging;

    @Inject(method = "update", at = @At("HEAD"))
    private void vstorage$refreshInventoryAnchor(int mouseX, int mouseY, CallbackInfo callback) {
        if (!this.isDragging && !TrashSlotGuiHandler.isLeftMouseDown())
            TrashSlotSupport.refreshSnap(this.context, this.settings);
    }
}
