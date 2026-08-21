package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;
import vstorage.settings.ClusterSettings;

/**
 * An edit to a named Cluster Group, client to server (OVERVIEW §6, tab 5).
 *
 * <p>Like every other edit the Hub screen sends, this carries a complete settings record rather than a field
 * delta, so applying it twice is applying it once and a screen closed mid-edit leaves nothing half-written.
 *
 * @param containerId the hub menu this belongs to
 * @param name        the group's name, which is its identity
 * @param delete      true removes the group and releases its members; the settings are then ignored
 * @param settings    the template the group's members follow
 */
public record GroupEditPayload(int containerId, String name, boolean delete, ClusterSettings settings)
        implements CustomPacketPayload {

    /** Long enough for a descriptive name, short enough that a client cannot post a novel. */
    public static final int MAX_NAME_LENGTH = 32;

    public static final Type<GroupEditPayload> TYPE = new Type<>(VanillaStorage.id("group_edit"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GroupEditPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    GroupEditPayload::containerId,
                    ByteBufCodecs.stringUtf8(MAX_NAME_LENGTH),
                    GroupEditPayload::name,
                    ByteBufCodecs.BOOL,
                    GroupEditPayload::delete,
                    ClusterSettings.STREAM_CODEC,
                    GroupEditPayload::settings,
                    GroupEditPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
