package vstorage.network.sync;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import vstorage.settings.ClusterSettings;

/**
 * One cluster as the Hub screen sees it (OVERVIEW §6, tabs 1 and 2).
 *
 * <p>Carries both what the player set and what the cluster actually is, because the screen has to show them
 * together: a row reads "drawer bank, 4,812 items, 61/72 slots, priority 20" and the priority is a setting
 * while everything else is measured. {@code authored} is what lets the ladder distinguish "you chose 20" from
 * "this is what a drawer defaults to" (§5.5), which matters because editing anything freezes the defaults in.
 *
 * @param linkPos    the cluster's Storage Link position — its identity everywhere in the mod
 * @param settings   the effective settings: authored if there are any, otherwise the container-type defaults
 * @param authored   whether those settings came from a player rather than from a tag
 * @param items      total item count across the cluster, for the row's headline figure
 * @param usedSlots  occupied slots, for the fill bar and the Map tab's colouring
 * @param totalSlots slots in the cluster's containers, as of the last scan
 * @param containers how many containers the cluster is made of
 * @param online     whether the cluster can be reached right now. Offline rows grey out and refuse routing
 * @param typeName   a display name for the cluster's dominant container type, resolved server-side because
 *                   only the server can read the blocks
 */
public record ClusterInfo(
        long linkPos,
        ClusterSettings settings,
        boolean authored,
        long items,
        int usedSlots,
        int totalSlots,
        int containers,
        boolean online,
        Component typeName) {

    public static final StreamCodec<RegistryFriendlyByteBuf, ClusterInfo> STREAM_CODEC = StreamCodec.of(
            ClusterInfo::write, ClusterInfo::read);

    private static void write(RegistryFriendlyByteBuf buffer, ClusterInfo info) {
        buffer.writeLong(info.linkPos);
        ClusterSettings.STREAM_CODEC.encode(buffer, info.settings);
        buffer.writeBoolean(info.authored);
        buffer.writeVarLong(info.items);
        buffer.writeVarInt(info.usedSlots);
        buffer.writeVarInt(info.totalSlots);
        buffer.writeVarInt(info.containers);
        buffer.writeBoolean(info.online);
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, info.typeName);
    }

    private static ClusterInfo read(RegistryFriendlyByteBuf buffer) {
        return new ClusterInfo(
                buffer.readLong(),
                ClusterSettings.STREAM_CODEC.decode(buffer),
                buffer.readBoolean(),
                buffer.readVarLong(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readBoolean(),
                ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer));
    }

    /** 0 to 1, for the fill bar and the Map tab's green-amber-red node colouring. */
    public float fillFraction() {
        return this.totalSlots == 0 ? 0.0F : (float) this.usedSlots / this.totalSlots;
    }

    public int freeSlots() {
        return Math.max(0, this.totalSlots - this.usedSlots);
    }
}
