package vstorage.settings;

import com.mojang.serialization.Codec;
import java.util.List;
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
 *   <li><b>The target face</b> is which side of the container the node reaches through, which for a furnace
 *       decides <em>which slot</em> it touches. See {@link TargetFace}; it defaults to the behaviour every node
 *       had before it existed.</li>
 * </ul>
 *
 * <p>Sent whole, saved whole and copied whole, exactly like {@link ClusterSettings}: an edit is one idempotent
 * message and there is no half-applied state for a closed screen to leave behind.
 */
public record NodeSettings(
        ItemFilter filter,
        RedstoneMode redstone,
        boolean roundRobin,
        int stockAmount,
        TargetFace targetFace,
        List<Integer> stockOverrides) {
    /** The largest stock target a node will hold to. A shulker's worth of a stacking item, and no more. */
    public static final int MAX_STOCK = 1_728;

    /** In {@link #stockOverrides}, "no override — use {@link #stockAmount}". */
    public static final int USE_DEFAULT_STOCK = 0;

    /** What a freshly placed node does: everything its role allows, always, first match first. */
    public static final NodeSettings DEFAULT =
            new NodeSettings(ItemFilter.NONE, RedstoneMode.ALWAYS, false, 64, TargetFace.AUTO, List.of());

    /** The four-argument shape, for the callers that predate per-item stock and do not care about it. */
    public NodeSettings(
            ItemFilter filter, RedstoneMode redstone, boolean roundRobin, int stockAmount, TargetFace face) {
        this(filter, redstone, roundRobin, stockAmount, face, List.of());
    }

    /**
     * How much of the filter's {@code index}th item a Stock Node holds to (§4.7).
     *
     * <p><b>Per item, with one amount as the fallback.</b> §4.7 promised a single amount and that was the
     * simpler promise right up until anybody used it: "keep 64 torches and 16 diamonds here" is one Stock Node
     * in every player's head and was two in the mod. The single amount stays as the default every row starts
     * at, so nothing about the old behaviour changes for a node nobody has edited per-row.
     *
     * <p>Kept as a list parallel to {@code filter.items()} rather than as a map keyed by item, because that is
     * exactly the shape the UI edits — a row and its stepper — and because a map needs codec machinery for a
     * feature whose whole content is "the third row wants sixteen". The list self-heals: it is padded and
     * truncated to the filter's length on construction, so a filter edited by a Config Card written before this
     * existed comes back as "every row at the default" rather than as a mismatch.
     */
    public int stockFor(int index) {
        if (index < 0 || index >= this.stockOverrides.size()) {
            return this.stockAmount;
        }
        int override = this.stockOverrides.get(index);
        return override == USE_DEFAULT_STOCK ? this.stockAmount : override;
    }

    /** The same list with one row's amount changed. {@link #USE_DEFAULT_STOCK} puts a row back on the default. */
    public NodeSettings withStockFor(int index, int amount) {
        if (index < 0 || index >= this.filter.items().size()) {
            return this;
        }
        List<Integer> edited = new java.util.ArrayList<>(this.stockOverrides);
        while (edited.size() <= index) {
            edited.add(USE_DEFAULT_STOCK);
        }
        edited.set(index, amount);
        return new NodeSettings(
                this.filter, this.redstone, this.roundRobin, this.stockAmount, this.targetFace, edited);
    }

    /**
     * {@link RedstoneMode} is Minecraft-free so its gate can be unit-tested, so its codecs live here — the same
     * split {@link ClusterSettings} makes for {@link vstorage.routing.ClusterMode}.
     */
    private static final Codec<RedstoneMode> REDSTONE_CODEC =
            Codec.STRING.xmap(RedstoneMode::byName, RedstoneMode::getSerializedName);

    /** Same treatment, same reason: {@link TargetFace} is Minecraft-free, so its codec lives with the record. */
    private static final Codec<TargetFace> FACE_CODEC =
            Codec.STRING.xmap(TargetFace::byName, TargetFace::getSerializedName);

    public static final Codec<NodeSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    ItemFilter.CODEC.optionalFieldOf("filter", ItemFilter.NONE).forGetter(NodeSettings::filter),
                    REDSTONE_CODEC
                            .optionalFieldOf("redstone", RedstoneMode.ALWAYS)
                            .forGetter(NodeSettings::redstone),
                    Codec.BOOL.optionalFieldOf("round_robin", false).forGetter(NodeSettings::roundRobin),
                    Codec.INT.optionalFieldOf("stock_amount", 64).forGetter(NodeSettings::stockAmount),
                    // Optional with AUTO as the default, so a node saved before this field existed reads back as
                    // the behaviour it had — see TargetFace.AUTO.
                    FACE_CODEC
                            .optionalFieldOf("target_face", TargetFace.AUTO)
                            .forGetter(NodeSettings::targetFace),
                    // Optional and empty by default, so a node or a card saved before per-item stock existed
                    // reads back as "every row on the single amount" — which is what it did.
                    Codec.INT
                            .listOf()
                            .optionalFieldOf("stock_overrides", List.of())
                            .forGetter(NodeSettings::stockOverrides))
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
            NeoForgeStreamCodecs.enumCodec(TargetFace.class),
            NodeSettings::targetFace,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()),
            NodeSettings::stockOverrides,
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
        // Normalised to the filter's own length, and every value clamped: the list arrives from a client packet
        // and from cards written by older versions, and a row asking for ten million iron ingots would be a
        // node trying to fill a chest for ever. Zero survives clamping because it means "use the default".
        List<Integer> normalised = new java.util.ArrayList<>(filter.items().size());
        for (int index = 0; index < filter.items().size(); index++) {
            int value = index < stockOverrides.size() ? stockOverrides.get(index) : USE_DEFAULT_STOCK;
            normalised.add(value == USE_DEFAULT_STOCK ? USE_DEFAULT_STOCK : Math.clamp(value, 1, MAX_STOCK));
        }
        // Trailing defaults carry no information and would make two equal settings compare unequal, which
        // matters: the node compares its settings to decide whether anything changed.
        while (!normalised.isEmpty() && normalised.get(normalised.size() - 1) == USE_DEFAULT_STOCK) {
            normalised.remove(normalised.size() - 1);
        }
        stockOverrides = List.copyOf(normalised);
    }

    // Every one of these carries the per-item stock list across. The compact constructor then trims it to the
    // new filter's length, which is what makes removing a filter row remove its amount rather than shifting
    // every amount below it up by one.
    public NodeSettings withFilter(ItemFilter filter) {
        return new NodeSettings(
                filter, this.redstone, this.roundRobin, this.stockAmount, this.targetFace, this.stockOverrides);
    }

    public NodeSettings withRedstone(RedstoneMode redstone) {
        return new NodeSettings(
                this.filter, redstone, this.roundRobin, this.stockAmount, this.targetFace, this.stockOverrides);
    }

    public NodeSettings withRoundRobin(boolean roundRobin) {
        return new NodeSettings(
                this.filter, this.redstone, roundRobin, this.stockAmount, this.targetFace, this.stockOverrides);
    }

    public NodeSettings withStockAmount(int stockAmount) {
        return new NodeSettings(
                this.filter, this.redstone, this.roundRobin, stockAmount, this.targetFace, this.stockOverrides);
    }

    public NodeSettings withTargetFace(TargetFace targetFace) {
        return new NodeSettings(
                this.filter, this.redstone, this.roundRobin, this.stockAmount, targetFace, this.stockOverrides);
    }
}
