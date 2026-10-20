package vstorage.wireless;

import java.util.function.Predicate;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.item.WirelessTerminalItem;

/** A real owned terminal behind an inventory/Curios hotkey; rechecked throughout the open session (§4.11). */
public record WirelessSource(WirelessLink link, boolean crafting, int inventorySlot, Predicate<Player> valid) {
    public static @Nullable WirelessSource find(Player player) {
        int selected = player.getInventory().getSelectedSlot();
        var held = inventory(player, selected);
        if (held != null) return held;
        held = inventory(player, Inventory.SLOT_OFFHAND);
        if (held != null) return held;
        for (int slot = 0; slot < 36; slot++) {
            if (slot == selected) continue;
            var source = inventory(player, slot);
            if (source != null) return source;
        }
        return ModList.get().isLoaded("curios") ? vstorage.compat.curios.CuriosTerminalSupport.find(player) : null;
    }

    private static @Nullable WirelessSource inventory(Player player, int slot) {
        ItemStack stack = player.getInventory().getItem(slot);
        if (!(stack.getItem() instanceof WirelessTerminalItem terminal)) return null;
        var link = WirelessTerminalItem.linkOf(stack);
        if (link == null) return null;
        var expected = ItemResource.of(stack);
        return new WirelessSource(link, terminal.crafting(), slot,
                owner -> expected.matches(owner.getInventory().getItem(slot)));
    }
}
