package vstorage.compat.sophisticated;

import java.lang.reflect.Proxy;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;
import vstorage.item.WirelessTerminalItem;
import vstorage.wireless.WirelessLink;
import vstorage.wireless.WirelessReach;
import vstorage.wireless.WirelessSession;
import vstorage.wireless.WirelessSource;

/** Native backpack discovery includes equipped/Curios handlers, but the key opens only our full terminal. */
final class BackpackTerminalKey {
    private BackpackTerminalKey() {}

    static boolean open(ServerPlayer player) {
        try {
            Class<?> providerType = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider");
            Class<?> callbackType = Class.forName(providerType.getName() + "$BackpackInventorySlotConsumer");
            Class<?> contextType = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContext");
            Class<?> itemType = Class.forName(contextType.getName() + "$Item");
            Class<?> menuType = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContainer");
            var wrapperMethod = contextType.getMethod("getBackpackWrapper", Player.class);
            var validMethod = contextType.getMethod("canInteractWith", Player.class);
            Object callback = Proxy.newProxyInstance(callbackType.getClassLoader(), new Class<?>[] {callbackType},
                    (proxy, method, arguments) -> {
                        if (!method.getName().equals("accept")) return null;
                        String handler = (String) arguments[1];
                        String identifier = (String) arguments[2];
                        int slot = (int) arguments[3];
                        Object context = itemType.getConstructor(String.class, String.class, int.class)
                                .newInstance(handler, identifier, slot);
                        IStorageWrapper wrapper = (IStorageWrapper) wrapperMethod.invoke(context, player);
                        var identity = wrapper.getContentsUuid();
                        WirelessLink link = link(wrapper);
                        if (identity.isEmpty() || link == null || !(boolean) validMethod.invoke(context, player)) return false;
                        var reach = WirelessReach.resolve(player.level(), link, player);
                        if (!reach.connected()) return false;
                        var returnTo = BackpackReturnTarget.captureContext(context, wrapper, menuType);
                        int protectedSlot = switch (handler) {
                            case "main" -> slot;
                            case "offhand" -> Inventory.SLOT_OFFHAND;
                            case "armor" -> EquipmentSlot.CHEST.getIndex(Inventory.INVENTORY_SIZE);
                            default -> -1;
                        };
                        var source = new WirelessSource(link, true, protectedSlot, owner -> {
                            try {
                                if (!(boolean) validMethod.invoke(context, owner)) return false;
                                var current = (IStorageWrapper) wrapperMethod.invoke(context, owner);
                                return identity.equals(current.getContentsUuid()) && link.equals(link(current));
                            } catch (ReflectiveOperationException e) { return false; }
                        });
                        WirelessTerminalItem.open(player, link, reach.tier(), true);
                        WirelessSession.grantSource(player, source, returnTo);
                        return true;
                    });
            return (boolean) providerType.getMethod("runOnBackpacks", Player.class, callbackType)
                    .invoke(providerType.getMethod("get").invoke(null), player, callback);
        } catch (ReflectiveOperationException e) {
            VanillaStorage.LOGGER.warn("Unable to discover a backpack terminal for its open key", e);
            return false;
        }
    }

    private static @Nullable WirelessLink link(IStorageWrapper storage) {
        for (var upgrade : storage.getUpgradeHandler().getSlotWrappers().values()) {
            if (upgrade instanceof BackpackTerminalUpgradeWrapper terminal && terminal.isEnabled() && terminal.link() != null)
                return terminal.link();
        }
        return null;
    }
}
