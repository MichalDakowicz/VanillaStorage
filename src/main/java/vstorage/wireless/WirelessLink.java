package vstorage.wireless;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * Which network a Wireless Terminal is linked to (OVERVIEW §4.11, §4.12).
 *
 * <p><b>A hub position, not a network id.</b> Network ids are connected-component ids and renumber whenever
 * wiring changes (§3.3), so an item carrying one would point at a different network after any building work — and
 * unlike a menu, an item cannot re-resolve on every use unless it has something stable to re-resolve <em>from</em>.
 * A hub is that stable thing: exactly one per network by rule, placed deliberately, and the block a player would
 * name if you asked them which network they meant.
 *
 * <p>The dimension travels with it because §4.11's top tier crosses dimensions and the two tiers below it do not.
 * A terminal linked in the Overworld and carried to the Nether has to be able to say <em>why</em> it stopped
 * working, which needs the dimension it was linked in, not just a position.
 *
 * @param hub the hub the link names, with its dimension
 */
public record WirelessLink(GlobalPos hub) {
    public static final Codec<WirelessLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    GlobalPos.CODEC.fieldOf("hub").forGetter(WirelessLink::hub))
            .apply(instance, WirelessLink::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, WirelessLink> STREAM_CODEC = StreamCodec.composite(
            GlobalPos.STREAM_CODEC, WirelessLink::hub, WirelessLink::new);

    public static WirelessLink of(ResourceKey<Level> dimension, BlockPos hub) {
        return new WirelessLink(new GlobalPos(dimension, hub));
    }

    public BlockPos pos() {
        return this.hub.pos();
    }

    public ResourceKey<Level> dimension() {
        return this.hub.dimension();
    }
}
