package vstorage.mixin.client;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vstorage.compat.sophisticated.SophisticatedSupport;

/** Covers drag helpers that invoke Core's screen instead of the vanilla game mode (OVERVIEW §9.1). */
@Pseudo
@Mixin(targets = "net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase", remap = false)
abstract class BackpackScreenQuickMoveMixin {
    @Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
    private void vstorage$routeBackpackScreenQuickMove(Slot slot, int slotIndex, int button,
            ContainerInput input, CallbackInfo callback) {
        // Mouse Tweaks invokes slotClicked virtually. Core overrides it and does its own prediction and
        // sends its own native packet, so the game-mode hook never sees this path. Cancel here before
        // either happens; otherwise a drag can still move the stack to the backpack after our System request.
        // A pseudo string target leaves Sophisticated optional and this entire mixin is client-only.
        var screen = (AbstractContainerScreen<?>) (Object) this;
        if (input == ContainerInput.QUICK_MOVE
                && SophisticatedSupport.routeClientQuickMove(screen.getMenu().containerId, slotIndex, "screen"))
            callback.cancel();
    }
}
