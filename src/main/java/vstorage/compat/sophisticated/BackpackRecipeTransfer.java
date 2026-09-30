package vstorage.compat.sophisticated;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.network.NetworkGraphData;
import vstorage.network.payload.RecipeTransferPayload;
import vstorage.routing.NetworkRouter;
import vstorage.wireless.WirelessReach;

/**
 * Fills Core's persistent crafting slots from grid, unlocked backpack/player slots and network (§9.1, §9.3).
 * A complete set is staged before any input is replaced. Failed sets return borrowed items; old ingredients
 * remain held until the new grid commits, then go to inventory, network or floor in that order (§5.6).
 */
public final class BackpackRecipeTransfer {
    private BackpackRecipeTransfer() {}

    public static List<Slot> sources(StorageContainerMenuBase<?> owner, BackpackTerminalContainer crafting,
            net.minecraft.world.entity.player.Player player) {
        return owner.slots.stream().filter(slot -> !crafting.getSlots().contains(slot)
                && !owner.upgradeSlots.contains(slot)
                && !(slot instanceof net.minecraft.world.inventory.ResultSlot)
                && slot.mayPickup(player)).toList();
    }

    public static void fill(ServerPlayer player, StorageContainerMenuBase<?> owner,
            BackpackTerminalContainer crafting, RecipeTransferPayload payload) {
        if (!crafting.isOpen() || !owner.stillValid(player) || payload.slots().size() != 9
                || payload.slots().stream().allMatch(ItemResource::isEmpty)) return;
        var link = crafting.getUpgradeWrapper().link();
        if (link == null) return;
        var reach = WirelessReach.resolve(player.level(), link, player);
        ServerLevel level = WirelessReach.networkLevel(player.level(), link);
        if (!reach.connected() || level == null) return;
        var data = NetworkGraphData.get(level);
        var remaining = new ArrayList<ItemStack>(9);
        for (int i = 0; i < 9; i++) remaining.add(crafting.getSlots().get(i).getItem().copy());
        var prepared = new ArrayList<ItemStack>(9);
        for (int i = 0; i < 9; i++) prepared.add(ItemStack.EMPTY);
        List<Slot> sources = sources(owner, crafting, player);
        int sets = payload.maxTransfer() ? 64 : 1;
        int completed = 0;
        for (int round = 0; round < sets; round++) {
            var taken = new ArrayList<Taken>();
            boolean complete = true;
            for (int i = 0; i < 9; i++) {
                var resource = payload.slots().get(i);
                if (resource.isEmpty()) continue;
                if (prepared.get(i).getCount() >= resource.toStack(1).getMaxStackSize()) {
                    complete = false;
                    break;
                }
                Taken one = take(player, level, data, reach.network(), resource, remaining, sources);
                if (one == null) { complete = false; break; }
                taken.add(one);
            }
            if (!complete) {
                for (var one : taken) restore(player, level, data, reach.network(), remaining, one);
                break;
            }
            for (int i = 0; i < 9; i++) {
                var resource = payload.slots().get(i);
                if (!resource.isEmpty()) prepared.set(i, resource.toStack(round + 1));
            }
            completed++;
        }
        if (completed == 0) return;
        // Switching away from an inline station returns its real inputs before committing the crafting page.
        var page = crafting.workstations(owner);
        if (page != null) page.closeStationPage(player);
        for (int i = 0; i < 9; i++) crafting.getSlots().get(i).set(prepared.get(i));
        for (var stack : remaining) returnStack(player, level, data, reach.network(), stack);
        var recipeId = net.minecraft.resources.Identifier.tryParse(payload.recipe());
        if (recipeId != null) crafting.setRecipeUsed(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.RECIPE, recipeId));
        owner.broadcastChanges();
    }

    private record Taken(ItemResource resource, int oldSlot, Slot source) {}

    private static Taken take(ServerPlayer player, ServerLevel level, NetworkGraphData data, int network,
            ItemResource resource, List<ItemStack> old, List<Slot> sources) {
        for (int i = 0; i < old.size(); i++) {
            if (resource.matches(old.get(i)) && !old.get(i).isEmpty()) {
                old.get(i).shrink(1);
                return new Taken(resource, i, null);
            }
        }
        for (var slot : sources) {
            if (!slot.getItem().isEmpty() && resource.matches(slot.getItem())) {
                var removed = slot.remove(1);
                if (removed.isEmpty()) continue;
                slot.setChanged();
                return new Taken(resource, -1, slot);
            }
        }
        return NetworkRouter.extract(level, data, network, resource, 1, player.blockPosition().asLong(), false, false)
                .moved() == 1 ? new Taken(resource, -1, null) : null;
    }

    private static void restore(ServerPlayer player, ServerLevel level, NetworkGraphData data, int network,
            List<ItemStack> old, Taken one) {
        if (one.oldSlot() >= 0) {
            ItemStack stack = old.get(one.oldSlot());
            old.set(one.oldSlot(), one.resource().toStack(stack.getCount() + 1));
        } else if (one.source() != null) {
            var slot = one.source();
            slot.set(one.resource().toStack(slot.getItem().getCount() + 1));
        } else {
            returnStack(player, level, data, network, one.resource().toStack(1));
        }
    }

    private static void returnStack(ServerPlayer player, ServerLevel level, NetworkGraphData data, int network,
            ItemStack stack) {
        if (stack.isEmpty() || player.getInventory().add(stack)) return;
        var inserted = NetworkRouter.insert(level, data, network, ItemResource.of(stack), stack.getCount(), false, false);
        stack.shrink(inserted.moved() + inserted.voided());
        // A full inventory and refusing network leave no container for this already-owned remainder (§5.6).
        if (!stack.isEmpty()) player.drop(stack, false);
    }
}
