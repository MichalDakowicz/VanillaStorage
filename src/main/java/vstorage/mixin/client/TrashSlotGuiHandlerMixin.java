package vstorage.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vstorage.client.EmbeddedScreens;

/** Native Tool Link children must not replace or draw the active menu's global TrashSlot (§4.10, §7). */
@Pseudo
@Mixin(targets = "net.blay09.mods.trashslot.client.TrashSlotGuiHandler", remap = false)
abstract class TrashSlotGuiHandlerMixin {
    @Inject(method = "onScreenInit", at = @At("HEAD"), cancellable = true)
    private static void vstorage$keepOuterScreen(Screen screen, CallbackInfo callback) {
        if (EmbeddedScreens.contains(screen)) callback.cancel();
    }

    @Inject(method = "onBackgroundDrawn", at = @At("HEAD"), cancellable = true)
    private static void vstorage$skipEmbeddedDraw(Screen screen, GuiGraphicsExtractor graphics, int mouseX,
            int mouseY, float delta, CallbackInfo callback) {
        if (EmbeddedScreens.contains(screen)) callback.cancel();
    }

    @Inject(method = "onMouseClick", at = @At("HEAD"), cancellable = true)
    private static void vstorage$skipEmbeddedClick(Screen screen, MouseButtonEvent event,
            CallbackInfoReturnable<Boolean> callback) {
        if (EmbeddedScreens.contains(screen)) callback.setReturnValue(false);
    }

    @Inject(method = "onMouseRelease", at = @At("HEAD"), cancellable = true)
    private static void vstorage$skipEmbeddedRelease(Screen screen, double mouseX, double mouseY, int button,
            CallbackInfoReturnable<Boolean> callback) {
        if (EmbeddedScreens.contains(screen)) callback.setReturnValue(false);
    }

    @Inject(method = "onKeyPress", at = @At("HEAD"), cancellable = true)
    private static void vstorage$skipEmbeddedKey(Screen screen, KeyEvent event, CallbackInfo callback) {
        // Forwarded child events use local slots and coordinates. Only the outer menu can toggle or delete.
        if (EmbeddedScreens.contains(screen)) callback.cancel();
    }
}
