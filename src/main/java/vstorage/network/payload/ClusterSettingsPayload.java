package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;
import vstorage.settings.ClusterSettings;

/**
 * "Set this cluster's settings to exactly this", client to server (OVERVIEW §5.4, §6 tab 2).
 *
 * <p>A whole record rather than a field delta, on purpose. The Hub screen always has the complete effective
 * settings in front of it, so sending them whole means the server can never be left in a half-applied state,
 * and a drag that reorders eight rows is eight independent, idempotent messages rather than a transaction.
 *
 * <p>It also has a consequence worth being deliberate about: because the screen was showing container-type
 * defaults (§5.5) for an untouched cluster, editing anything writes those defaults in as explicit values. That
 * is the intended behaviour — a cluster somebody has an opinion about should stop drifting when a mod joins a
 * priority tag.
 *
 * @param containerId the hub menu this belongs to; the server checks it still refers to a hub the player may use
 * @param linkPos     the cluster's Storage Link position. Verified to be on the same network as the hub
 * @param settings    the complete new settings
 */
public record ClusterSettingsPayload(int containerId, long linkPos, ClusterSettings settings)
        implements CustomPacketPayload {

    public static final Type<ClusterSettingsPayload> TYPE = new Type<>(VanillaStorage.id("cluster_settings"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClusterSettingsPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    ClusterSettingsPayload::containerId,
                    ByteBufCodecs.VAR_LONG,
                    ClusterSettingsPayload::linkPos,
                    ClusterSettings.STREAM_CODEC,
                    ClusterSettingsPayload::settings,
                    ClusterSettingsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
