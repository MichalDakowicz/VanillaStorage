package vstorage.item;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.AutomationNodeBlockEntity;
import vstorage.registry.VSDataComponents;
import vstorage.settings.NodeSettings;

/**
 * Config Card — one automation node's setup, in your hand (OVERVIEW §4.7, roadmap 3.5).
 *
 * <p>The whole of it is a data component holding a {@link NodeSettings}, which is why there is so little code
 * here: the record the card carries is the same record a node stores, so copying a setup is an assignment
 * rather than a translation, and a card written by one kind of node is readable by another.
 *
 * <p><b>Two gestures, and the destructive one is behind sneak.</b> Right-clicking a node with a blank card
 * reads that node; right-clicking with a written card writes it. Sneak-right-click always reads, which is how
 * you re-point a card you have already used — otherwise a card would overwrite the very node you wanted to copy
 * and there would be no way to get back. Reading never consumes and never overwrites the world; writing changes
 * one block that the player is looking at.
 */
public class ConfigCardItem extends Item {
    public ConfigCardItem(Properties properties) {
        super(properties);
    }

    /** The setup this card carries, or {@code null} for a blank one. */
    public static @Nullable NodeSettings storedOn(ItemStack stack) {
        return stack.get(VSDataComponents.NODE_SETTINGS.get());
    }

    /**
     * Reads or writes, and says which on the actionbar.
     *
     * <p>Telling the player is not decoration: the two gestures differ by one modifier key and act on state
     * that is invisible until a screen is opened, so a card that silently did the other thing would be
     * indistinguishable from a card that did nothing.
     *
     * @param read force the read direction, whatever the card currently holds
     */
    public static void exchange(
            ItemStack card, AutomationNodeBlockEntity node, ServerPlayer player, boolean read) {
        exchange(card, node::settings, node::setSettings, player, read);
    }

    /**
     * The same two gestures against anything that has a {@link NodeSettings} to read and write.
     *
     * <p>Split out for the Tool Link (§4.10), which has a filter and no block entity: its feed list lives in the
     * level's saved data, so it can offer a getter and a setter but not itself. Keeping the gesture — and
     * especially the two messages, which are the only feedback either direction gives — in one place is what
     * stops the second caller quietly behaving differently from the first.
     */
    public static void exchange(
            ItemStack card,
            java.util.function.Supplier<NodeSettings> current,
            java.util.function.Consumer<NodeSettings> apply,
            ServerPlayer player,
            boolean read) {
        NodeSettings stored = storedOn(card);
        if (read || stored == null) {
            card.set(VSDataComponents.NODE_SETTINGS.get(), current.get());
            player.sendSystemMessage(Component.translatable("hint.vstorage.config_card_read"), true);
            return;
        }

        apply.accept(stored);
        player.sendSystemMessage(Component.translatable("hint.vstorage.config_card_written"), true);
    }
}
