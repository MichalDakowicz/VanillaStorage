package vstorage.menu;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;
import vstorage.network.NetworkGraphData;
import vstorage.routing.NetworkRouter;

/** Preserves displaced recipe inputs: non-voiding network, then inventory, then floor (OVERVIEW §4.5, §5.6). */
public final class DisplacedInputs {
    private DisplacedInputs() {}

    public static void returnStack(Player player, @Nullable ServerLevel level, @Nullable NetworkGraphData data,
            int network, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (level != null && data != null) {
            var inserted = NetworkRouter.insert(level, data, network, ItemResource.of(stack), stack.getCount(), false, false);
            stack.shrink(inserted.moved());
        }
        if (stack.isEmpty()) return;
        // Inventory.add's boolean means some items fit, not that the whole remainder fit. Explicit counts
        // preserve a partial refusal, including Creative where Inventory.add can discard overflow (§5.6).
        try (var transaction = Transaction.openRoot()) {
            int inserted = PlayerInventoryWrapper.of(player).insert(ItemResource.of(stack), stack.getCount(), transaction);
            transaction.commit();
            stack.shrink(inserted);
        }
        // Both containers refused these already-owned items; the floor is the last remaining owner (§5.6).
        if (!stack.isEmpty()) player.drop(stack, false);
    }

    static void returnStation(Player player, ServerLevel level, NetworkGraphData data, int network,
            AbstractContainerMenu station) {
        // Only manual recipe workspaces have displaced inputs. Closing a chest must not empty it, and
        // furnace/brewing inputs stay in their world containers so leaving a page does not stop processing.
        if (!(station instanceof CraftingMenu || station instanceof ItemCombinerMenu
                || station instanceof StonecutterMenu || station instanceof GrindstoneMenu
                || station instanceof LoomMenu || station instanceof CartographyTableMenu
                || station instanceof EnchantmentMenu)) return;
        for (var slot : station.slots) {
            if (slot.container == player.getInventory() || !slot.hasItem() || !slot.mayPlace(slot.getItem())) continue;
            // Generated result slots reject placement. Taking one as a physical input would duplicate output.
            ItemStack removed = slot.remove(slot.getItem().getCount());
            slot.setChanged();
            returnStack(player, level, data, network, removed);
        }
    }
}
