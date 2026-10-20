package vstorage.compat.sophisticated;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;

/** Preserves backpack inventory and installed upgrade stacks before one manual uncraft step (OVERVIEW §4.15). */
final class BackpackSalvage {
    private BackpackSalvage() {}

    private static IStorageWrapper wrapper(ItemStack stack) {
        try {
            return (IStorageWrapper) Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper")
                    .getMethod("fromStack", ItemStack.class).invoke(null, stack);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to inspect installed backpack contents", e);
        }
    }

    static boolean hasContents(ItemStack stack) {
        var wrapper = wrapper(stack);
        if (wrapper.getContentsUuid().isEmpty()) return false;
        var inventory = wrapper.getInventoryHandler();
        for (int slot = 0; slot < inventory.size(); slot++) if (!inventory.getInternalStack(slot).isEmpty()) return true;
        var upgrades = wrapper.getUpgradeHandler();
        for (int slot = 0; slot < upgrades.size(); slot++) if (!upgrades.getStackInSlot(slot).isEmpty()) return true;
        return false;
    }

    static List<ItemStack> empty(ItemStack stack) {
        var wrapper = wrapper(stack);
        if (wrapper.getContentsUuid().isEmpty()) return List.of();
        var inventory = wrapper.getInventoryHandler();
        var upgrades = wrapper.getUpgradeHandler();
        var contents = new ArrayList<ItemStack>();
        // Internal slots include hidden/partitioned storage that an upgrade makes inaccessible to normal
        // transfers. Snapshot every stack before removing anything, then release upgrades after the cargo.
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (!inventory.getInternalStack(slot).isEmpty()) contents.add(inventory.getInternalStack(slot).copy());
        }
        for (int slot = 0; slot < upgrades.size(); slot++) {
            if (!upgrades.getStackInSlot(slot).isEmpty()) contents.add(upgrades.getStackInSlot(slot).copy());
        }
        for (int slot = 0; slot < inventory.size(); slot++) inventory.setStackInSlotInternal(slot, ItemStack.EMPTY);
        for (int slot = 0; slot < upgrades.size(); slot++) upgrades.setStackInSlot(slot, ItemStack.EMPTY);
        return List.copyOf(contents);
    }
}
