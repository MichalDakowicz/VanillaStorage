package vstorage.network.sync;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import vstorage.settings.ClusterSettings;

/**
 * One named Cluster Group as the Groups tab sees it (OVERVIEW §6, tab 5).
 *
 * @param name     what the player called it, and the key clusters follow it by
 * @param settings the template every member uses — editing it moves all of them, which is the point
 * @param members  how many clusters currently follow it, so an empty group is visibly empty
 */
public record GroupInfo(String name, ClusterSettings settings, int members) {

    public static final StreamCodec<RegistryFriendlyByteBuf, GroupInfo> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8,
            GroupInfo::name,
            ClusterSettings.STREAM_CODEC,
            GroupInfo::settings,
            ByteBufCodecs.VAR_INT,
            GroupInfo::members,
            GroupInfo::new);
}
