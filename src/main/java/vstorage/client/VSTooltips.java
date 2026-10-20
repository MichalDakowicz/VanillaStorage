package vstorage.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import vstorage.VanillaStorage;
import vstorage.settings.KeepList;

/**
 * "What does this do" on every block and item in the mod (OVERVIEW §11).
 *
 * <p>Discoverability is a feature here, not a nicety: this mod ships a dozen blocks whose difference is not
 * visible from their models, and a player who cannot tell a link from a trim at a glance cannot build anything.
 * So the one-line description is <b>always visible</b> rather than shift-gated — shift adds the mechanics, it
 * does not reveal the purpose.
 *
 * <p>Driven by translation keys derived from the item id ({@code tooltip.vstorage.<path>} and
 * {@code .detail}), so adding a block adds two lines to the language file and nothing to this class. An item
 * with no key gets no tooltip rather than a placeholder, which keeps a missing translation visible as a gap
 * instead of as {@code tooltip.vstorage.thing}.
 */
public final class VSTooltips {
    private VSTooltips() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener(VSTooltips::onItemTooltip);
    }

    private static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        // §7 — the hovered inventory position owns its lock; the displayed item's components stay unchanged.
        var player = Minecraft.getInstance().player;
        var screen = Minecraft.getInstance().gui.screen();
        var container = screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> inventory
                ? inventory : null;
        var hovered = container == null ? null : container.getHoveredSlot();
        KeepList keep = screen instanceof vstorage.client.screen.TerminalScreen terminal ? terminal.getMenu().keepList()
                : player != null && container != null && vstorage.compat.sophisticated.SophisticatedSupport.ownsTerminal(player,
                        container.getMenu().containerId) ? BackpackStripView.keepList() : KeepList.DEFAULT;
        boolean lockedSlot = player != null && hovered != null && hovered.container == player.getInventory()
                && keep.lockedSlots().contains(hovered.getContainerSlot())
                && ItemStack.isSameItemSameComponents(hovered.getItem(), stack);
        if (KeepList.marked(stack) || lockedSlot) {
            event.getToolTip().add(Component.translatable("tooltip.vstorage.kept").withStyle(ChatFormatting.GOLD));
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!VanillaStorage.MOD_ID.equals(id.getNamespace())) {
            return;
        }

        String base = "tooltip." + VanillaStorage.MOD_ID + "." + id.getPath();
        if (!hasTranslation(base)) {
            return;
        }

        event.getToolTip().add(Component.translatable(base).withStyle(ChatFormatting.GRAY));

        String detail = base + ".detail";
        if (!hasTranslation(detail)) {
            return;
        }
        if (Minecraft.getInstance().hasShiftDown()) {
            event.getToolTip().add(Component.translatable(detail).withStyle(ChatFormatting.DARK_GRAY));
        } else {
            event.getToolTip()
                    .add(Component.translatable("tooltip.vstorage.hold_shift")
                            .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
    }

    /**
     * Whether a language file actually defines this key.
     *
     * <p>Checked rather than assumed so that a block added before its strings are written shows nothing at all,
     * which is a gap somebody notices, instead of a raw translation key, which looks like a bug in the game.
     */
    private static boolean hasTranslation(String key) {
        return net.minecraft.locale.Language.getInstance().has(key);
    }
}
