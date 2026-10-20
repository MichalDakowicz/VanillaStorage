package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;
import vstorage.settings.KeepList;

/**
 * The player's keep list, in both directions (OVERVIEW §7).
 *
 * <p>Client to server it is a request — "this is what I want kept" — and server to client it is the answer,
 * because the screen has to draw the lock icons and the toggles from what the server actually stored rather
 * than from what it hoped it stored. One record, one packet, both ways.
 *
 * @param containerId the terminal menu this belongs to
 * @param keepList    complete server view; client toggle edits preserve server-owned pins and slot locks
 */
public record KeepListPayload(int containerId, KeepList keepList) implements CustomPacketPayload {

    public static final Type<KeepListPayload> TYPE = new Type<>(VanillaStorage.id("keep_list"));

    public static final StreamCodec<RegistryFriendlyByteBuf, KeepListPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    KeepListPayload::containerId,
                    KeepList.STREAM_CODEC,
                    KeepListPayload::keepList,
                    KeepListPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
