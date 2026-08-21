package vstorage.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

/**
 * Everything one automation node has been told to do (OVERVIEW §4.7).
 *
 * <p>Four fields, and each of them is one line of §4.7:
 *
 * <ul>
 *   <li><b>The filter</b> is the same {@link ItemFilter} a cluster carries, so the vocabulary a player learned
 *       in the Hub screen — items, {@code #tag}, {@code @mod} — is the vocabulary here as well. What
 *       <em>emptiness</em> means differs by role, and that difference lives on {@code NodeRole} rather than
 *       here: an Import Node with no filter takes everything, an Export Node with no filter does nothing.</li>
 *   <li><b>The redstone mode</b> (§4.7, and 3.4 of the roadmap).</li>
 *   <li><b>Round-robin</b> spreads consecutive operations across the matching resources instead of draining
 *       the first one to the bottom. Off means "always work on the first match", which is what a single-item
 *       line wants.</li>
 *   <li><b>The stock amount</b> is only read by a Stock Node, and it is on the record rather than on that one
 *       block so a Config Card can carry a complete node setup regardless of which kind wrote it.</li>
 * </ul>
 *
 * <p>Sent whole, saved whole and copied whole, exactly like {@link ClusterSettings}: an edit is one idempotent
 * message and there is no half-applied state for a closed screen to leave behind.
 */
public record NodeSettings(ItemFilter filter, RedstoneMode redstone, boolean roundRobin, int stockAmount) {
    /** The largest stock target a node will hold to. A shulker's worth of a stacking item, and no more. */
    public static final int MAX_STOCK = 1_728;

    /** What a freshly placed node does: everything its role allows, always, first match first. */
    public static final NodeSettings DEFAULT = new NodeSettings(ItemFilter.NONE, RedstoneMode.ALWAYS, false, 64);

    /**
     * {@link RedstoneMode} is Minecraft-free so its gate can be unit-tested, so its codecs live here — the same
     * split {@link ClusterSettings} makes for {@link vstorage.routing.ClusterMode}.
     */
    private static final Codec<RedstoneMode> REDSTONE_CODEC =
            Codec.STRING.xmap(RedstoneMode::byName, RedstoneMode::getSerializedName);

    public static final Codec<NodeSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    ItemFilter.CODEC.optionalFieldOf("filter", ItemFilter.NONE).forGetter(NodeSettings::filter),
                    REDSTONE_CODEC
                            .optionalFieldOf("redstone", RedstoneMode.ALWAYS)
                            .forGetter(NodeSettings::redstone),
                    Codec.BOOL.optionalFieldOf("round_robin", false).forGetter(NodeSettings::roundRobin),
                    Codec.INT.optionalFieldOf("stock_amount", 64).forGetter(NodeSettings::stockAmount))
            .apply(instance, NodeSettings::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, NodeSettings> STREAM_CODEC = StreamCodec.composite(
            ItemFilter.STREAM_CODEC,
            NodeSettings::filter,
            NeoForgeStreamCodecs.enumCodec(RedstoneMode.class),
            NodeSettings::redstone,
            ByteBufCodecs.BOOL,
            NodeSettings::roundRobin,
            ByteBufCodecs.VAR_INT,
            NodeSettings::stockAmount,
            NodeSettings::new);

    /**
     * Clamped on construction rather than on use.
     *
     * <p>The value arrives from a client packet and from a Config Card that may have been written by an older
     * version, and a node that read an unclamped number would try to hold ten million iron ingots in a chest.
     * Clamping here means every later reader can simply trust it.
     */
    public NodeSettings {
        stockAmount = Math.clamp(stockAmount, 1, MAX_STOCK);
    }

    public NodeSettings withFilter(ItemFilter filter) {
        return new NodeSettings(filter, this.redstone, this.roundRobin, this.stockAmount);
    }

    public NodeSettings withRedstone(RedstoneMode redstone) {
        return new NodeSettings(this.filter, redstone, this.roundRobin, this.stockAmount);
    }

    public NodeSettings withRoundRobin(boolean roundRobin) {
        return new NodeSettings(this.filter, this.redstone, roundRobin, this.stockAmount);
    }

    public NodeSettings withStockAmount(int stockAmount) {
        return new NodeSettings(this.filter, this.redstone, this.roundRobin, stockAmount);
    }
}
