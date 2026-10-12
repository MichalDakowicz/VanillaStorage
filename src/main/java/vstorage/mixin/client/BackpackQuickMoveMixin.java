package vstorage.mixin.client;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vstorage.compat.sophisticated.SophisticatedSupport;

/** Inventory Essentials drag emits native quick-moves without a mouse press (OVERVIEW §9.1). */
@Mixin(MultiPlayerGameMode.class)
abstract class BackpackQuickMoveMixin {
    @Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
    private void vstorage$routeBackpackQuickMove(int containerId, int slot, int button,
            ContainerInput input, Player player, CallbackInfo callback) {
        // Intercept before native prediction and its packet. Cancel only a validated player-slot System
        // request; Backpack mode, generated outputs, other menus and ordinary pickup/drag remain native.
        if (input == ContainerInput.QUICK_MOVE
                && SophisticatedSupport.routeClientQuickMove(containerId, slot, "game_mode"))
            callback.cancel();
    }
}
