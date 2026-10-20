package vstorage.compat.curios;

import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import vstorage.item.WirelessTerminalItem;
import vstorage.wireless.WirelessSource;

/** Loaded only with Curios; the grant keeps checking the same active equipped slot, never cosmetic storage. */
public final class CuriosTerminalSupport {
    private CuriosTerminalSupport() {}

    public static @Nullable WirelessSource find(Player player) {
        var inventory = CuriosApi.getCuriosInventory(player).orElse(null);
        if (inventory == null) return null;
        for (var entry : inventory.getCurios().entrySet()) {
            var handler = entry.getValue();
            var stacks = handler.getStacks();
            for (int index = 0; index < stacks.getSlots(); index++) {
                if (!handler.getActiveStates().get(index)) continue;
                var stack = stacks.getStackInSlot(index);
                if (!(stack.getItem() instanceof WirelessTerminalItem terminal)) continue;
                var link = WirelessTerminalItem.linkOf(stack);
                if (link == null) continue;
                var expected = ItemResource.of(stack);
                String identifier = entry.getKey();
                int slot = index;
                return new WirelessSource(link, terminal.crafting(), -1, owner ->
                        CuriosApi.getCuriosInventory(owner).flatMap(current -> current.getStacksHandler(identifier))
                                .filter(current -> slot < current.getStacks().getSlots()
                                        && current.getActiveStates().get(slot)
                                        && expected.matches(current.getStacks().getStackInSlot(slot))).isPresent());
            }
        }
        return null;
    }
}
