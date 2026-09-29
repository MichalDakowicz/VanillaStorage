package vstorage.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.registry.VSDataComponents;
import vstorage.registry.VSTags;

/**
 * What quick deposit is not allowed to take (OVERVIEW §7).
 *
 * <p>Quick deposit is the most destructive-feeling button in the mod — one key and your inventory is gone into
 * the network — so the rule that stops it taking your pickaxe has to be something you can see and control
 * rather than a heuristic. Three toggles cover the cases everyone wants (hotbar, armour, offhand), a mark on
 * the stack covers "this particular thing stays with me", and {@code vstorage:never_deposit} lets a pack author
 * add items that must never move for reasons of their own.
 *
 * <p>Per player, on a data attachment, for the same reason the terminal layout is (§14 2.4): it is a statement
 * about how you play, not about a block. <b>The per-item half is the exception</b> — it lives on the stack as
 * {@link VSDataComponents#KEPT}, because "this one" is a fact about an item and not about a player. See that
 * component for the bug that moved it.
 *
 * @param keepHotbar  keep everything in the hotbar
 * @param keepOffhand keep whatever is in the offhand
 * @param keepArmour  keep worn armour
 * @param pins        item types pinned before the mark existed. Still honoured, so nothing a player already
 *                    protected goes into the network the day this changed; never added to any more. The pin
 *                    gesture on a stack of a pinned type removes the type and marks that one stack, so the old
 *                    pins drain away as they are touched — see {@code TerminalMenu#handle(KeepMarkPayload)}
 */
public record KeepList(boolean keepHotbar, boolean keepOffhand, boolean keepArmour, Set<Item> pins) {

    /** Hotbar, offhand and armour kept by default: those are the slots a player is actively using. */
    public static final KeepList DEFAULT = new KeepList(true, true, true, Set.of());

    public KeepList {
        pins = Set.copyOf(pins);
    }

    public static final MapCodec<KeepList> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.BOOL.optionalFieldOf("keep_hotbar", true).forGetter(KeepList::keepHotbar),
                    Codec.BOOL.optionalFieldOf("keep_offhand", true).forGetter(KeepList::keepOffhand),
                    Codec.BOOL.optionalFieldOf("keep_armour", true).forGetter(KeepList::keepArmour),
                    BuiltInRegistries.ITEM
                            .byNameCodec()
                            .listOf()
                            .optionalFieldOf("pins", List.of())
                            .xmap(LinkedHashSet::new, List::copyOf)
                            .forGetter(list -> new LinkedHashSet<>(list.pins())))
            .apply(instance, KeepList::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, KeepList> STREAM_CODEC =
            StreamCodec.of(KeepList::write, KeepList::read);

    private static void write(RegistryFriendlyByteBuf buffer, KeepList list) {
        buffer.writeBoolean(list.keepHotbar);
        buffer.writeBoolean(list.keepOffhand);
        buffer.writeBoolean(list.keepArmour);
        buffer.writeVarInt(list.pins.size());
        for (Item pin : list.pins) {
            ByteBufCodecs.registry(BuiltInRegistries.ITEM.key()).encode(buffer, pin);
        }
    }

    private static KeepList read(RegistryFriendlyByteBuf buffer) {
        boolean hotbar = buffer.readBoolean();
        boolean offhand = buffer.readBoolean();
        boolean armour = buffer.readBoolean();
        int count = buffer.readVarInt();
        Set<Item> pins = new LinkedHashSet<>(count);
        for (int i = 0; i < count; i++) {
            pins.add(ByteBufCodecs.registry(BuiltInRegistries.ITEM.key()).decode(buffer));
        }
        return new KeepList(hotbar, offhand, armour, pins);
    }

    public KeepList withHotbar(boolean keep) {
        return new KeepList(keep, this.keepOffhand, this.keepArmour, this.pins);
    }

    public KeepList withOffhand(boolean keep) {
        return new KeepList(this.keepHotbar, keep, this.keepArmour, this.pins);
    }

    public KeepList withArmour(boolean keep) {
        return new KeepList(this.keepHotbar, this.keepOffhand, keep, this.pins);
    }

    /**
     * Drops one legacy type pin.
     *
     * <p>There is no way to add one any more. This used to be {@code togglePin(Item)}, which was the bug: the
     * gesture named a stack and the list stored its type.
     */
    public KeepList withoutPin(Item item) {
        Set<Item> next = new LinkedHashSet<>(this.pins);
        next.remove(item);
        return new KeepList(this.keepHotbar, this.keepOffhand, this.keepArmour, next);
    }

    /** Whether this one stack carries the keep mark (§7). Says nothing about the toggles or the tag. */
    public static boolean marked(ItemStack stack) {
        return stack.has(VSDataComponents.KEPT.get());
    }

    /**
     * Whether one stack stays with the player.
     *
     * <p>The mark and the tag are checked here rather than at the call site so every path that deposits in bulk
     * — the terminal's quick deposit, the station panel's, the backpack strip's (§9.1) — obeys the same rule
     * without having to remember to.
     */
    public boolean keeps(ItemStack stack) {
        return !stack.isEmpty()
                && (marked(stack) || this.pins.contains(stack.getItem()) || stack.is(VSTags.Items.NEVER_DEPOSIT));
    }

    /**
     * Whether a slot of the player's inventory is kept by one of the three toggles.
     *
     * <p>Slot numbers rather than item identity, because "my hotbar" is a place: what is in it changes all day,
     * and the point of the toggle is that the place is protected. Item identity is {@link #keeps(ItemStack)}'s
     * job, and a bulk deposit has to ask both.
     *
     * <p>Here rather than in the terminal's menu because the backpack strip's quick deposit (§9.1) has to obey
     * exactly the same rule, and a second copy of "which slot numbers are armour" is a rule that would drift the
     * first time vanilla renumbered them — which it has.
     */
    public boolean keepsSlot(Inventory inventory, int slot) {
        if (this.keepHotbar && Inventory.isHotbarSlot(slot)) {
            return true;
        }
        if (this.keepOffhand && slot == Inventory.SLOT_OFFHAND) {
            return true;
        }
        if (!this.keepArmour) {
            return false;
        }
        // Vanilla's own mapping of slot number to equipment slot, rather than a hardcoded range: armour, the
        // body slot and the saddle slot all live above the main inventory and the numbers have moved before.
        EquipmentSlot equipment = Inventory.EQUIPMENT_SLOT_MAPPING.get(slot);
        return equipment != null && equipment != EquipmentSlot.MAINHAND && equipment != EquipmentSlot.OFFHAND;
    }

    public boolean keeps(ItemResource resource) {
        return resource.has(VSDataComponents.KEPT.get())
                || this.pins.contains(resource.getItem())
                || resource.is(VSTags.Items.NEVER_DEPOSIT);
    }
}
