package vstorage.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import vstorage.routing.ClusterMode;
import vstorage.routing.ExtractStrategy;

/**
 * Everything a player can decide about one cluster (OVERVIEW §5.4).
 *
 * <p>Keyed by the cluster's <em>Storage Link position</em> wherever it is stored, never by a network id or by a
 * container: link positions survive the cluster growing, shrinking and being renumbered, which is what lets you
 * keep building against a configured chest wall without the configuration wandering off (§10).
 *
 * <p>Immutable, and edited by copy-with. The Hub screen sends whole records rather than field deltas, so a
 * half-applied edit is not a state the server can be left in.
 *
 * <p>The default is deliberately "no opinion at all": 0/0, both modes, no filter, no guard. Container-type
 * defaults (§5.5) are <em>not</em> baked in here — they are resolved from tags at query time by
 * {@link ContainerDefaults}, so a drawer mod joining {@code vstorage:priority/drawer_like} changes behaviour for
 * clusters that already exist rather than only for ones built afterwards.
 */
public record ClusterSettings(
        int insertPriority,
        int extractPriority,
        ClusterMode mode,
        ItemFilter filter,
        int capacityGuard,
        boolean sticky,
        String group,
        boolean voidOverflow,
        ExtractStrategy extractStrategy) {

    /** No opinion: what a cluster has until either a tag default or a player says otherwise. */
    public static final ClusterSettings DEFAULT = new ClusterSettings(
            0, 0, ClusterMode.BOTH, ItemFilter.NONE, 0, false, "", false, ExtractStrategy.CONSOLIDATE);

    /** No cluster group. Empty rather than null so the codec and the screen both have one representation. */
    public static final String NO_GROUP = "";

    public static final Codec<ClusterSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Codec.INT.optionalFieldOf("insert_priority", 0).forGetter(ClusterSettings::insertPriority),
                    Codec.INT.optionalFieldOf("extract_priority", 0).forGetter(ClusterSettings::extractPriority),
                    Codec.STRING
                            .xmap(ClusterSettings::modeByName, Enum::name)
                            .optionalFieldOf("mode", ClusterMode.BOTH)
                            .forGetter(ClusterSettings::mode),
                    ItemFilter.CODEC.optionalFieldOf("filter", ItemFilter.NONE).forGetter(ClusterSettings::filter),
                    Codec.INT.optionalFieldOf("capacity_guard", 0).forGetter(ClusterSettings::capacityGuard),
                    Codec.BOOL.optionalFieldOf("sticky", false).forGetter(ClusterSettings::sticky),
                    Codec.STRING.optionalFieldOf("group", NO_GROUP).forGetter(ClusterSettings::group),
                    Codec.BOOL.optionalFieldOf("void_overflow", false).forGetter(ClusterSettings::voidOverflow),
                    Codec.STRING
                            .xmap(ClusterSettings::strategyByName, Enum::name)
                            .optionalFieldOf("extract_strategy", ExtractStrategy.CONSOLIDATE)
                            .forGetter(ClusterSettings::extractStrategy))
            .apply(instance, ClusterSettings::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClusterSettings> STREAM_CODEC = StreamCodec.of(
            ClusterSettings::write, ClusterSettings::read);

    public ClusterSettings {
        // A guard larger than any container is not a refusal to work, it is a typo; clamping at zero keeps a
        // bad number from making a cluster permanently invisible to routing with no way to see why.
        capacityGuard = Math.max(0, capacityGuard);
        group = group == null ? NO_GROUP : group;
    }

    private static ClusterMode modeByName(String name) {
        for (ClusterMode mode : ClusterMode.values()) {
            if (mode.name().equals(name)) {
                return mode;
            }
        }
        return ClusterMode.BOTH;
    }

    private static ExtractStrategy strategyByName(String name) {
        for (ExtractStrategy strategy : ExtractStrategy.values()) {
            if (strategy.name().equals(name)) {
                return strategy;
            }
        }
        return ExtractStrategy.CONSOLIDATE;
    }

    private static void write(RegistryFriendlyByteBuf buffer, ClusterSettings settings) {
        buffer.writeVarInt(settings.insertPriority);
        buffer.writeVarInt(settings.extractPriority);
        NeoForgeStreamCodecs.enumCodec(ClusterMode.class).encode(buffer, settings.mode);
        ItemFilter.STREAM_CODEC.encode(buffer, settings.filter);
        buffer.writeVarInt(settings.capacityGuard);
        buffer.writeBoolean(settings.sticky);
        ByteBufCodecs.STRING_UTF8.encode(buffer, settings.group);
        buffer.writeBoolean(settings.voidOverflow);
        NeoForgeStreamCodecs.enumCodec(ExtractStrategy.class).encode(buffer, settings.extractStrategy);
    }

    private static ClusterSettings read(RegistryFriendlyByteBuf buffer) {
        return new ClusterSettings(
                buffer.readVarInt(),
                buffer.readVarInt(),
                NeoForgeStreamCodecs.enumCodec(ClusterMode.class).decode(buffer),
                ItemFilter.STREAM_CODEC.decode(buffer),
                buffer.readVarInt(),
                buffer.readBoolean(),
                ByteBufCodecs.STRING_UTF8.decode(buffer),
                buffer.readBoolean(),
                NeoForgeStreamCodecs.enumCodec(ExtractStrategy.class).decode(buffer));
    }

    /** True when nothing here differs from the default, i.e. the entry can be dropped rather than stored. */
    public boolean isDefault() {
        return this.equals(DEFAULT);
    }

    // ------------------------------------------------------------ copy-with

    public ClusterSettings withInsertPriority(int priority) {
        return new ClusterSettings(
                priority,
                this.extractPriority,
                this.mode,
                this.filter,
                this.capacityGuard,
                this.sticky,
                this.group,
                this.voidOverflow,
                this.extractStrategy);
    }

    public ClusterSettings withExtractPriority(int priority) {
        return new ClusterSettings(
                this.insertPriority,
                priority,
                this.mode,
                this.filter,
                this.capacityGuard,
                this.sticky,
                this.group,
                this.voidOverflow,
                this.extractStrategy);
    }

    public ClusterSettings withMode(ClusterMode mode) {
        return new ClusterSettings(
                this.insertPriority,
                this.extractPriority,
                mode,
                this.filter,
                this.capacityGuard,
                this.sticky,
                this.group,
                this.voidOverflow,
                this.extractStrategy);
    }

    public ClusterSettings withFilter(ItemFilter filter) {
        return new ClusterSettings(
                this.insertPriority,
                this.extractPriority,
                this.mode,
                filter,
                this.capacityGuard,
                this.sticky,
                this.group,
                this.voidOverflow,
                this.extractStrategy);
    }

    public ClusterSettings withCapacityGuard(int slots) {
        return new ClusterSettings(
                this.insertPriority,
                this.extractPriority,
                this.mode,
                this.filter,
                slots,
                this.sticky,
                this.group,
                this.voidOverflow,
                this.extractStrategy);
    }

    public ClusterSettings withSticky(boolean sticky) {
        return new ClusterSettings(
                this.insertPriority,
                this.extractPriority,
                this.mode,
                this.filter,
                this.capacityGuard,
                sticky,
                this.group,
                this.voidOverflow,
                this.extractStrategy);
    }

    public ClusterSettings withGroup(String group) {
        return new ClusterSettings(
                this.insertPriority,
                this.extractPriority,
                this.mode,
                this.filter,
                this.capacityGuard,
                this.sticky,
                group,
                this.voidOverflow,
                this.extractStrategy);
    }

    public ClusterSettings withVoidOverflow(boolean voidOverflow) {
        return new ClusterSettings(
                this.insertPriority,
                this.extractPriority,
                this.mode,
                this.filter,
                this.capacityGuard,
                this.sticky,
                this.group,
                voidOverflow,
                this.extractStrategy);
    }

    public ClusterSettings withExtractStrategy(ExtractStrategy strategy) {
        return new ClusterSettings(
                this.insertPriority,
                this.extractPriority,
                this.mode,
                this.filter,
                this.capacityGuard,
                this.sticky,
                this.group,
                this.voidOverflow,
                strategy);
    }
}
