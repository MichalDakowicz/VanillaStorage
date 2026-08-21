package vstorage.network.sync;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * One Tool Link, as the Workstations view lists it (OVERVIEW §4.10).
 *
 * <p>Both positions travel, and they answer different questions a player has: the <b>station</b> is what a click
 * opens, and the <b>link</b> is the block to go and move when a row says it has adopted nothing. A row that
 * named only the station would have nothing to say about the failure case, which is the case this list exists to
 * make visible.
 *
 * <p>The station's name is deliberately not on the wire. The icon is the station block's own item, and the
 * client can ask that item what it is called — sending a translated component as well would be two sources for
 * one fact, which is how a screen starts disagreeing with itself.
 *
 * @param linkPos    the Tool Link, packed
 * @param stationPos the workstation it adopted, packed; equal to {@code linkPos} when there is none
 * @param icon       the station block's item, or empty when there is no station
 * @param loaded     whether the row can be acted on right now, i.e. whether the chunk is loaded (§4.10)
 * @param linked     whether this Tool Link has a station at all
 */
public record StationEntry(long linkPos, long stationPos, ItemResource icon, boolean loaded, boolean linked) {

    public static final StreamCodec<RegistryFriendlyByteBuf, StationEntry> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG,
            StationEntry::linkPos,
            ByteBufCodecs.VAR_LONG,
            StationEntry::stationPos,
            ItemResource.STREAM_CODEC,
            StationEntry::icon,
            ByteBufCodecs.BOOL,
            StationEntry::loaded,
            ByteBufCodecs.BOOL,
            StationEntry::linked,
            StationEntry::new);
}
