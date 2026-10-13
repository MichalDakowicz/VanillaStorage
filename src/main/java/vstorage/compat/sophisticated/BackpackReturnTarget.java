package vstorage.compat.sophisticated;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.function.Predicate;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.common.gui.SophisticatedMenuProvider;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;

/**
 * Reopens the specific backpack that granted the full terminal (OVERVIEW §9.1).
 *
 * <p><b>The context and identity come from the server's real menu.</b> A generic "open first backpack" action
 * can select a different pack, and a saved slot can later contain a replacement. Re-resolve the native context
 * and check its contents UUID before opening. Reflection keeps Backpacks optional: Core is the compile API,
 * while the native context and constructor are verified against Backpacks' official source and real game test.
 */
final class BackpackReturnTarget {
    private BackpackReturnTarget() {}

    static @Nullable Predicate<ServerPlayer> capture(StorageContainerMenuBase<?> menu) {
        if (!menu.getClass().getName().equals("net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContainer")) return null;
        var identity = menu.getStorageWrapper().getContentsUuid();
        if (identity.isEmpty()) return null;
        try {
            return captureContext(menu.getClass().getMethod("getBackpackContext").invoke(menu),
                    menu.getStorageWrapper(), menu.getClass());
        } catch (ReflectiveOperationException e) {
            VanillaStorage.LOGGER.warn("Unable to capture the terminal's backpack context", e);
            return null;
        }
    }

    static @Nullable Predicate<ServerPlayer> captureContext(Object context, IStorageWrapper storage, Class<?> menuType) {
        var identity = storage.getContentsUuid();
        if (identity.isEmpty()) return null;
        try {
            Class<?> contextType = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContext");
            Method wrapper = contextType.getMethod("getBackpackWrapper", Player.class);
            Method valid = contextType.getMethod("canInteractWith", Player.class);
            Method title = contextType.getMethod("getDisplayName", Player.class);
            Method buffer = contextBuffer(contextType);
            Constructor<?> constructor = menuType.getConstructor(int.class, Player.class, contextType);
            return player -> {
                try {
                    if (!(boolean) valid.invoke(context, player)
                            || !identity.equals(((IStorageWrapper) wrapper.invoke(context, player)).getContentsUuid())) return false;
                    var provider = new SophisticatedMenuProvider((id, inventory, viewer) -> {
                        try {
                            return (AbstractContainerMenu) constructor.newInstance(id, viewer, context);
                        } catch (ReflectiveOperationException e) {
                            throw new IllegalStateException("Unable to reopen backpack context", e);
                        }
                    }, (Component) title.invoke(context, player), false);
                    return player.openMenu(provider, data -> {
                        try {
                            if (buffer.getParameterCount() == 2) buffer.invoke(context, data, player);
                            else buffer.invoke(context, data);
                        } catch (ReflectiveOperationException e) {
                            throw new IllegalStateException("Unable to send backpack context", e);
                        }
                    }).isPresent();
                } catch (ReflectiveOperationException e) {
                    VanillaStorage.LOGGER.warn("Unable to return to the terminal's backpack", e);
                    return false;
                }
            };
        } catch (ReflectiveOperationException e) {
            VanillaStorage.LOGGER.warn("Unable to capture the terminal's backpack context", e);
            return null;
        }
    }

    private static Method contextBuffer(Class<?> contextType) throws NoSuchMethodException {
        // Recent Backpacks adds the Player parameter for linked-storage snapshots; the user's installed
        // 26.2-3.25.92.2105 build still exposes only the original one-argument context writer.
        try {
            return contextType.getMethod("toBuffer", FriendlyByteBuf.class, Player.class);
        } catch (NoSuchMethodException olderBuild) {
            return contextType.getMethod("toBuffer", FriendlyByteBuf.class);
        }
    }
}
