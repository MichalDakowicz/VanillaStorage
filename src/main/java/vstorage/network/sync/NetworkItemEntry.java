package vstorage.network.sync;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * One row of the terminal's item list, on the wire (OVERVIEW §7).
 *
 * <p>An {@link ItemResource} rather than an {@code ItemStack} because the index is keyed by one: a resource is
 * an item plus its components with no count attached, which is exactly the identity two stacks have to share to
 * be one row in the terminal. The count is a long because a large network can hold more of an item than an
 * {@code ItemStack} could ever express, and showing "2,147,483,647 cobblestone" would be a lie of a different
 * kind than the one it is trying to avoid.
 *
 * <p><b>A count of zero is a deletion.</b> Deltas and snapshots share this record, so a delta saying "zero
 * cobblestone" removes the row rather than showing an empty one. That is why the terminal never needs a
 * separate "removed" list.
 *
 * @param resource the item and its components
 * @param count    how much the network holds, including offline clusters' last-known contents (§3.3)
 * @param reserved the network's reserve for this item, shown as a dimmed sub-count (§5.3). Zero when none
 * @param offline  how much of {@code count} sits in clusters whose chunks are not loaded, so the terminal can
 *                 grey exactly that part rather than the whole row
 */
public record NetworkItemEntry(ItemResource resource, long count, int reserved, long offline) {
    public static final StreamCodec<RegistryFriendlyByteBuf, NetworkItemEntry> STREAM_CODEC =
            StreamCodec.composite(
                    ItemResource.STREAM_CODEC,
                    NetworkItemEntry::resource,
                    ByteBufCodecs.VAR_LONG,
                    NetworkItemEntry::count,
                    ByteBufCodecs.VAR_INT,
                    NetworkItemEntry::reserved,
                    ByteBufCodecs.VAR_LONG,
                    NetworkItemEntry::offline,
                    NetworkItemEntry::new);

    /** True when this entry tells the client to drop the row. */
    public boolean isRemoval() {
        return this.count <= 0;
    }

    /** How much of this item can actually be withdrawn right now. */
    public long availableNow() {
        return Math.max(0L, this.count - this.offline);
    }
}
