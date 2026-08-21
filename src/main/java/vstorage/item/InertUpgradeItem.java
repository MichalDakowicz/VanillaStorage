package vstorage.item;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * What the Backpack Terminal Upgrade is when Sophisticated is not installed (OVERVIEW §9.1).
 *
 * <p><b>The item is registered either way, and that is deliberate.</b> The alternative — registering it only when
 * Sophisticated is present — would mean the model, the language line and the creative tab entry all had to be
 * generated conditionally too, and data generation runs without Sophisticated on the classpath. An id that exists
 * in one install and not the other is also a world that cannot be opened in the other, which is a much bigger
 * cost than one inert item.
 *
 * <p>So the id is constant and only the <em>class behind it</em> changes: this one with Sophisticated absent, the
 * real upgrade with it present. What this one does is say so. The recipe carries a {@code mod_loaded} condition,
 * so it is never craftable in this state — the only way to be holding one is a creative tab or a world that used
 * to have Sophisticated installed, and both of those deserve an explanation rather than an item that silently
 * does nothing.
 */
public class InertUpgradeItem extends Item {
    private final String requiresKey;

    /**
     * @param requiresKey translation key for the "this needs a mod you do not have" line
     */
    public InertUpgradeItem(Properties properties, String requiresKey) {
        super(properties);
        this.requiresKey = requiresKey;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay display,
            Consumer<Component> lines,
            TooltipFlag flag) {
        lines.accept(Component.translatable(this.requiresKey).withStyle(ChatFormatting.RED));
    }
}
