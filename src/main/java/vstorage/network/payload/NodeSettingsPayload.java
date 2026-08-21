package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;
import vstorage.settings.NodeSettings;

/**
 * One automation node's complete setup, in either direction (OVERVIEW §4.7).
 *
 * <p>Bidirectional under one id, like the terminal's keep list: client to server it is "store exactly this",
 * server to client it is "this is what I stored". Two ids for one record would be two things to keep in step
 * for no gain, and the record is small enough that sending it whole is simpler than any delta and cannot leave
 * a node half-configured.
 *
 * @param containerId the node menu this belongs to; the server checks the player still has it open
 * @param settings    the whole setup — filter, redstone mode, round-robin, stock amount
 */
public record NodeSettingsPayload(int containerId, NodeSettings settings) implements CustomPacketPayload {

    public static final Type<NodeSettingsPayload> TYPE = new Type<>(VanillaStorage.id("node_settings"));

    public static final StreamCodec<RegistryFriendlyByteBuf, NodeSettingsPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    NodeSettingsPayload::containerId,
                    NodeSettings.STREAM_CODEC,
                    NodeSettingsPayload::settings,
                    NodeSettingsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
