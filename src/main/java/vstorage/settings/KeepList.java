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
 * Player-owned quick-deposit protection (OVERVIEW §7).
 *
 * <p><b>Explicit locks reserve inventory positions, without changing item components.</b> A component on a
 * firework made it a different resource from the backpack refill filter, splitting one supply into two stacks.
 * Slots remain reserved through depletion and refill; moving an item away leaves the reservation in place.
 * Category toggles and old type pins share this persisted player attachment and synchronized keep-list payload.
 *
 * @param keepHotbar keep all hotbar positions
 * @param keepOffhand keep the offhand position
 * @param keepArmour keep equipped armour
 * @param pins legacy item-type pins; touching one converts it into a slot lock
 * @param lockedSlots explicit player-inventory positions, independent of their current contents
 */
public record KeepList(boolean keepHotbar, boolean keepOffhand, boolean keepArmour, Set<Item> pins,
        Set<Integer> lockedSlots) {

    /** Hotbar, offhand and armour kept by default: those are the slots a player is actively using. */
    public static final KeepList DEFAULT = new KeepList(true, true, true, Set.of());

    public KeepList(boolean keepHotbar, boolean keepOffhand, boolean keepArmour, Set<Item> pins) {
        this(keepHotbar, keepOffhand, keepArmour, pins, Set.of());
    }

    public KeepList {
        pins = Set.copyOf(pins);
        lockedSlots = lockedSlots.stream().filter(slot -> slot >= 0 && slot < 256)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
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
                            .forGetter(list -> new LinkedHashSet<>(list.pins())),
                    Codec.intRange(0, 255).listOf().optionalFieldOf("locked_slots", List.of())
                            .xmap(LinkedHashSet::new, List::copyOf)
                            .forGetter(list -> new LinkedHashSet<>(list.lockedSlots())))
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
        buffer.writeVarInt(list.lockedSlots.size());
        for (int slot : list.lockedSlots) buffer.writeVarInt(slot);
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
        int slotCount = buffer.readVarInt();
        if (slotCount < 0 || slotCount > 256) throw new io.netty.handler.codec.DecoderException("Invalid keep slot count");
        Set<Integer> slots = new LinkedHashSet<>(slotCount);
        for (int i = 0; i < slotCount; i++) slots.add(buffer.readVarInt());
        return new KeepList(hotbar, offhand, armour, pins, slots);
    }

    public KeepList withHotbar(boolean keep) {
        return new KeepList(keep, this.keepOffhand, this.keepArmour, this.pins, this.lockedSlots);
    }

    public KeepList withOffhand(boolean keep) {
        return new KeepList(this.keepHotbar, keep, this.keepArmour, this.pins, this.lockedSlots);
    }

    public KeepList withArmour(boolean keep) {
        return new KeepList(this.keepHotbar, this.keepOffhand, keep, this.pins, this.lockedSlots);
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
        return new KeepList(this.keepHotbar, this.keepOffhand, this.keepArmour, next, this.lockedSlots);
    }

    /** A place reserved for refilling supplies; no component is added to any item in it. */
    public KeepList withSlot(int slot, boolean locked) {
        Set<Integer> next = new LinkedHashSet<>(this.lockedSlots);
        if (locked) next.add(slot); else next.remove(slot);
        return new KeepList(this.keepHotbar, this.keepOffhand, this.keepArmour, this.pins, next);
    }

    public KeepList toggleSlot(int slot) {
        return this.withSlot(slot, !this.lockedSlots.contains(slot));
    }

    /** Toggle buttons must not overwrite a newer slot-lock response with an older client snapshot. */
    public KeepList withTogglesFrom(KeepList requested) {
        return new KeepList(requested.keepHotbar, requested.keepOffhand, requested.keepArmour, this.pins, this.lockedSlots);
    }

    /** Legacy component only, retained while old stacks migrate into player-owned slot locks (§7). */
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
     * Whether a player-inventory position is reserved explicitly or protected by a category toggle.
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
        if (this.lockedSlots.contains(slot)) return true;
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
