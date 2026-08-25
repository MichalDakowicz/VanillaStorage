package vstorage.network.payload;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;

/**
 * Cut cable faces, server to client (OVERVIEW §4.16).
 *
 * <p>The client needs these for two things and neither is cosmetic: which arms a cable draws, and what its
 * collision shape is. Sent the same way facades are — everything in a chunk when the chunk starts being watched,
 * single positions as they change — because a cut is per position and belongs to the world.
 *
 * <p>An entry with an empty mask is a removal, so restoring a face and cutting one are the same message.
 *
 * @param entries positions and the six-bit set of faces cut there
 */
public record CableCutPayload(List<CableCutPayload.Entry> entries) implements CustomPacketPayload {

    /** One cable's cut faces. A mask of zero means "nothing cut here any more". */
    public record Entry(long pos, int mask) {}

    public static final Type<CableCutPayload> TYPE = new Type<>(VanillaStorage.id("cable_cuts"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CableCutPayload> STREAM_CODEC =
            StreamCodec.of(CableCutPayload::write, CableCutPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, CableCutPayload payload) {
        buffer.writeVarInt(payload.entries.size());
        for (Entry entry : payload.entries) {
            buffer.writeLong(entry.pos());
            buffer.writeByte(entry.mask());
        }
    }

    private static CableCutPayload read(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long pos = buffer.readLong();
            entries.add(new Entry(pos, buffer.readByte() & 0xFF));
        }
        return new CableCutPayload(entries);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
