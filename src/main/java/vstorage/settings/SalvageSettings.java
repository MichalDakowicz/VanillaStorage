package vstorage.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

/**
 * One Salvage Bench's automation setup (OVERVIEW §4.14).
 *
 * <p>Automation stays off at each bench until the player enables it. An allow list needs entries; an explicit
 * block list can accept all eligible damaged gear. Grinding enchantments is a separate opt-in, and the
 * per-bench threshold must be the one execution actually uses (§4.14).
 *
 * <p><b>Enabled here is not enough.</b> {@code salvageBench.automation} in the server config gates it as well,
 * and the config wins — turning it on at a block a server has forbidden does nothing. Two switches rather than
 * one because they answer different questions: the admin's is "may anyone do this at all", the player's is "is
 * this particular bench doing it right now".
 *
 * <p>Sent whole, saved whole and clamped on construction, exactly like {@link NodeSettings}. It deliberately does
 * <em>not</em> reuse that record: a node's stock amount and round-robin mean nothing here, and a Config Card
 * carrying a node's setup into a bench would be a card that appeared to work and did not.
 *
 * @param filter    what the bench may scrap. An empty filter scraps nothing, ever (§4.14)
 * @param redstone  when it may act, from the same four modes the nodes use
 * @param enabled   the per-block on/off switch
 * @param threshold the durability percentage below which an item is fair game
 * @param grind whether eligible enchanted loot may first use a linked native grindstone
 */
public record SalvageSettings(ItemFilter filter, RedstoneMode redstone, boolean enabled, int threshold, boolean grind) {
    /** The widest a threshold may be set. 100 means "any damaged item", which is still not "any item". */
    public static final int MAX_THRESHOLD = 100;

    /**
     * What a freshly placed bench does: nothing.
     *
     * <p>Off, with no filter, which are two independent reasons it will not act. §4.14 asks for automation to be
     * a deliberate choice: the bench starts off with an empty allow list and grinding disabled.
     */
    public static final SalvageSettings DEFAULT =
            new SalvageSettings(ItemFilter.NONE, RedstoneMode.ALWAYS, false, 10);

    public SalvageSettings(ItemFilter filter, RedstoneMode redstone, boolean enabled, int threshold) {
        this(filter, redstone, enabled, threshold, false);
    }

    private static final Codec<RedstoneMode> REDSTONE_CODEC =
            Codec.STRING.xmap(RedstoneMode::byName, RedstoneMode::getSerializedName);

    public static final Codec<SalvageSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    ItemFilter.CODEC.optionalFieldOf("filter", ItemFilter.NONE).forGetter(SalvageSettings::filter),
                    REDSTONE_CODEC
                            .optionalFieldOf("redstone", RedstoneMode.ALWAYS)
                            .forGetter(SalvageSettings::redstone),
                    Codec.BOOL.optionalFieldOf("enabled", false).forGetter(SalvageSettings::enabled),
                    Codec.INT.optionalFieldOf("threshold", 10).forGetter(SalvageSettings::threshold),
                    Codec.BOOL.optionalFieldOf("grind", false).forGetter(SalvageSettings::grind))
            .apply(instance, SalvageSettings::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, SalvageSettings> STREAM_CODEC = StreamCodec.composite(
            ItemFilter.STREAM_CODEC,
            SalvageSettings::filter,
            NeoForgeStreamCodecs.enumCodec(RedstoneMode.class),
            SalvageSettings::redstone,
            ByteBufCodecs.BOOL,
            SalvageSettings::enabled,
            ByteBufCodecs.VAR_INT,
            SalvageSettings::threshold,
            ByteBufCodecs.BOOL,
            SalvageSettings::grind,
            SalvageSettings::new);

    /** Clamped on construction, because the value arrives from a client packet and from older saves. */
    public SalvageSettings {
        threshold = Math.clamp(threshold, 1, MAX_THRESHOLD);
    }

    /**
     * Whether this bench would act at all, ignoring redstone and the world.
     *
     * <p>The empty-filter rule lives here rather than at the call site so that the screen and the tick pass are
     * reading the same sentence: an empty allow list refuses, while a deliberately selected empty block list
     * accepts eligible damaged gear. Hard refusals remain in the resolver whichever mode is chosen.
     */
    public boolean armed() {
        return this.enabled && SalvageAutoState.filterReady(this.filter.mode() == ItemFilter.Mode.BLACKLIST,
                this.filter.isEmpty());
    }

    public SalvageSettings withFilter(ItemFilter filter) {
        return new SalvageSettings(filter, this.redstone, this.enabled, this.threshold, this.grind);
    }

    public SalvageSettings withRedstone(RedstoneMode redstone) {
        return new SalvageSettings(this.filter, redstone, this.enabled, this.threshold, this.grind);
    }

    public SalvageSettings withEnabled(boolean enabled) {
        return new SalvageSettings(this.filter, this.redstone, enabled, this.threshold, this.grind);
    }

    public SalvageSettings withThreshold(int threshold) {
        return new SalvageSettings(this.filter, this.redstone, this.enabled, threshold, this.grind);
    }

    public SalvageSettings withGrind(boolean grind) {
        return new SalvageSettings(this.filter, this.redstone, this.enabled, this.threshold, grind);
    }
}
