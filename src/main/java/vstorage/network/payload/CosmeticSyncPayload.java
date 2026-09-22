package vstorage.network.payload;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.block.Block;
import vstorage.VanillaStorage;
import vstorage.cosmetic.CosmeticState;

/**
 * Paint, server to client (OVERVIEW §8).
 *
 * <p>A facade and a face mask are both per position and both belong to the world, so the client has to be told
 * about them the same way it is told about blocks: everything in a chunk when the chunk starts being watched, and
 * single positions as they change. There is no request path — the client never asks, which is what keeps a wall of
 * facaded trims from costing anything to walk past.
 *
 * <p>One packet carries both because the mesher needs both to draw one block, and because a Paint Brush click can
 * change either: two payloads would be two chunk-watch messages and two client maps for one feature.
 *
 * <p>A blank entry — no donor and no mask override — is a removal, so stripping paint and applying it are the
 * same message.
 *
 * @param entries the positions and what is painted on them
 */
public record CosmeticSyncPayload(List<CosmeticSyncPayload.Entry> entries) implements CustomPacketPayload {

    /** One position's paint. A blank {@code state} means "this position has none any more". */
    public record Entry(long pos, CosmeticState state) {}

    public static final Type<CosmeticSyncPayload> TYPE = new Type<>(VanillaStorage.id("cosmetic_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CosmeticSyncPayload> STREAM_CODEC =
            StreamCodec.of(CosmeticSyncPayload::write, CosmeticSyncPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, CosmeticSyncPayload payload) {
        buffer.writeVarInt(payload.entries.size());
        for (Entry entry : payload.entries) {
            buffer.writeLong(entry.pos());
            // Block state ids rather than the state codec: this is the same table the chunk packets use, and a
            // facade is exactly as transient as the block it sits on.
            buffer.writeVarInt(entry.state().donor() == null ? -1 : Block.getId(entry.state().donor()));
            // A byte, because the mask is six bits and NO_FACE_OVERRIDE is -1. Writing an int here would be
            // three wasted bytes per entry on the one packet that is sent per chunk watched.
            buffer.writeByte(entry.state().faceMask());
        }
    }

    private static CosmeticSyncPayload read(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long pos = buffer.readLong();
            int id = buffer.readVarInt();
            int mask = buffer.readByte();
            entries.add(new Entry(
                    pos, new CosmeticState(id < 0 ? null : Block.stateById(id), mask)));
        }
        return new CosmeticSyncPayload(entries);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
