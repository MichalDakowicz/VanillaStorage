package vstorage.network.payload;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import vstorage.VanillaStorage;

/**
 * Facades, server to client (OVERVIEW §8).
 *
 * <p>A facade is per position and belongs to the world, so the client has to be told about it the same way it
 * is told about blocks: everything in a chunk when the chunk starts being watched, and single positions as they
 * change. There is no request path — the client never asks, which is what keeps a wall of facaded trims from
 * costing anything to walk past.
 *
 * <p>An entry with a null state is a removal, so stripping a facade and applying one are the same message.
 *
 * @param entries the positions and their donor states, or null states for positions that no longer have one
 */
public record FacadeSyncPayload(List<FacadeSyncPayload.Entry> entries) implements CustomPacketPayload {

    /** One position's facade. A null {@code state} means "this position has none any more". */
    public record Entry(long pos, BlockState state) {}

    public static final Type<FacadeSyncPayload> TYPE = new Type<>(VanillaStorage.id("facade_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FacadeSyncPayload> STREAM_CODEC =
            StreamCodec.of(FacadeSyncPayload::write, FacadeSyncPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, FacadeSyncPayload payload) {
        buffer.writeVarInt(payload.entries.size());
        for (Entry entry : payload.entries) {
            buffer.writeLong(entry.pos());
            // Block state ids rather than the state codec: this is the same table the chunk packets use, and a
            // facade is exactly as transient as the block it sits on.
            buffer.writeVarInt(entry.state() == null ? -1 : Block.getId(entry.state()));
        }
    }

    private static FacadeSyncPayload read(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long pos = buffer.readLong();
            int id = buffer.readVarInt();
            entries.add(new Entry(pos, id < 0 ? null : Block.stateById(id)));
        }
        return new FacadeSyncPayload(entries);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
