package vstorage.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import vstorage.item.WirelessTerminalItem;
import vstorage.menu.TerminalMenu;
import vstorage.wireless.WirelessSession;

/** Optional Curios types stay outside the vanilla test's verifier path. */
final class CuriosTerminalGameTests {
    private CuriosTerminalGameTests() {}

    static void run(GameTestHelper helper) {
        var player = TerminalHotkeyGameTests.player(helper);
        try {
            var inventory = CuriosApi.getCuriosInventory(player).orElseThrow();
            // Mock players never pass the normal login hook that initializes the native equipped slots.
            inventory.reset();
            var slot = inventory.getStacksHandler("vstorage_terminal").orElse(null);
            if (slot == null || slot.getStacks().getSlots() != 1) { helper.fail("Curios terminal slot data missing"); return; }
            var stack = TerminalHotkeyGameTests.linked(helper);
            var context = new top.theillusivec4.curios.api.SlotContext("vstorage_terminal", player, 0, false, true);
            if (!CuriosApi.isStackValid(context, stack)) { helper.fail("wireless terminal rejected by Curios tag validator"); return; }
            slot.getStacks().setStackInSlot(0, stack);
            WirelessTerminalItem.openFromKey(player);
            if (!(player.containerMenu instanceof TerminalMenu menu) || !menu.hasCraftingGrid() || !menu.stillValid(player)) {
                helper.fail("equipped Curios terminal did not open full crafting GUI"); return;
            }
            WirelessTerminalItem.reopen(player);
            if (!(player.containerMenu instanceof TerminalMenu resized) || !resized.stillValid(player)) {
                helper.fail("resize lost equipped source"); return;
            }
            slot.getStacks().setStackInSlot(0, ItemStack.EMPTY);
            if (resized.stillValid(player)) { helper.fail("removed Curios terminal retained network access"); return; }
            helper.succeed();
        } finally { player.closeContainer(); WirelessSession.clear(player); }
    }
}
