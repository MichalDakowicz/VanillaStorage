package vstorage.item;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.AutomationNodeBlockEntity;
import vstorage.registry.VSDataComponents;
import vstorage.settings.CardSlots;
import vstorage.settings.NodeSettings;

/**
 * Config Card — four automation-node setups, in your hand (OVERVIEW §4.7, roadmap 3.5).
 *
 * <p>The whole of it is a data component holding a {@link CardSlots}, whose entries are the same
 * {@link NodeSettings} a node stores. Copying a setup is therefore an assignment rather than a translation, and
 * a card written by one kind of node is readable by another. The selected entry is the one the ordinary card
 * gesture reads and writes; sneak-scroll changes it without needing to open this screen.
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

    /**
     * The card's four slots, including the selected one.
     *
     * <p>{@link VSDataComponents#NODE_SETTINGS} is deliberately read as slot zero when the newer component is
     * absent. Cards live in chests and shulker boxes for months; changing the saved shape must not turn every
     * existing template blank merely because a player has not clicked it since updating.
     */
    public static CardSlots slotsOn(ItemStack stack) {
        CardSlots slots = stack.get(VSDataComponents.CARD_SLOTS.get());
        if (slots != null) {
            return slots;
        }
        NodeSettings legacy = stack.get(VSDataComponents.NODE_SETTINGS.get());
        return legacy == null ? CardSlots.EMPTY : CardSlots.ofLegacy(legacy);
    }

    /** The setup in this card's selected slot, or {@code null} when it is blank. */
    public static @Nullable NodeSettings storedOn(ItemStack stack) {
        return slotsOn(stack).active();
    }

    /**
     * Makes one of the card's stable slots active.
     *
     * <p>The bounds check is here, at the common-data seam, rather than trusting either the screen or the
     * scroll handler. Both are clients, and neither gets to turn a malformed packet into an out-of-range list
     * access. The old component is removed only after the new one is written, so an interrupted save has a
     * readable form on either side of the migration.
     */
    public static boolean select(ItemStack card, int selected) {
        if (selected < 0 || selected >= CardSlots.SLOTS) {
            return false;
        }
        CardSlots slots = slotsOn(card).withSelected(selected);
        card.set(VSDataComponents.CARD_SLOTS.get(), slots);
        card.remove(VSDataComponents.NODE_SETTINGS.get());
        return true;
    }

    /** The item-use half of the slot chooser; the client opens its screen from {@code VSClientInput}. */
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        // The screen is client-only, but the interaction must succeed on both sides so using the card in the air
        // cannot leak through to a block or use an offhand item. StorageManualItem follows this same split.
        return InteractionResult.SUCCESS;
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
        CardSlots slots = slotsOn(card);
        NodeSettings stored = slots.active();
        if (read || stored == null) {
            card.set(VSDataComponents.CARD_SLOTS.get(), slots.withActive(current.get()));
            card.remove(VSDataComponents.NODE_SETTINGS.get());
            player.sendSystemMessage(Component.translatable("hint.vstorage.config_card_read"), true);
            return;
        }

        apply.accept(stored);
        player.sendSystemMessage(Component.translatable("hint.vstorage.config_card_written"), true);
    }
}
