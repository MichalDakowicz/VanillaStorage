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
 * <p>Four fields, and the shape of them is an argument: automation is off at the block as well as off in the
 * config, it cannot run without a filter, and the threshold is a number the player sets rather than a number the
 * mod assumes. §4.14 calls the whole automation path "optional and paranoid"; this record is where the paranoia
 * is written down.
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
 */
public record SalvageSettings(ItemFilter filter, RedstoneMode redstone, boolean enabled, int threshold) {
    /** The widest a threshold may be set. 100 means "any damaged item", which is still not "any item". */
    public static final int MAX_THRESHOLD = 100;

    /**
     * What a freshly placed bench does: nothing.
     *
     * <p>Off, with no filter, which are two independent reasons it will not act. §4.14 asks for automation to be
     * a deliberate choice, and a default that needed only one switch flipped would not be one.
     */
    public static final SalvageSettings DEFAULT =
            new SalvageSettings(ItemFilter.NONE, RedstoneMode.ALWAYS, false, 10);

    private static final Codec<RedstoneMode> REDSTONE_CODEC =
            Codec.STRING.xmap(RedstoneMode::byName, RedstoneMode::getSerializedName);

    public static final Codec<SalvageSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    ItemFilter.CODEC.optionalFieldOf("filter", ItemFilter.NONE).forGetter(SalvageSettings::filter),
                    REDSTONE_CODEC
                            .optionalFieldOf("redstone", RedstoneMode.ALWAYS)
                            .forGetter(SalvageSettings::redstone),
                    Codec.BOOL.optionalFieldOf("enabled", false).forGetter(SalvageSettings::enabled),
                    Codec.INT.optionalFieldOf("threshold", 10).forGetter(SalvageSettings::threshold))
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
            SalvageSettings::new);

    /** Clamped on construction, because the value arrives from a client packet and from older saves. */
    public SalvageSettings {
        threshold = Math.clamp(threshold, 1, MAX_THRESHOLD);
    }

    /**
     * Whether this bench would act at all, ignoring redstone and the world.
     *
     * <p>The empty-filter rule lives here rather than at the call site so that the screen and the tick pass are
     * reading the same sentence: §4.14's "requires a filter — an empty filter salvages nothing, ever" is one
     * method, not two agreeing conditions.
     */
    public boolean armed() {
        return this.enabled && !this.filter.isEmpty();
    }

    public SalvageSettings withFilter(ItemFilter filter) {
        return new SalvageSettings(filter, this.redstone, this.enabled, this.threshold);
    }

    public SalvageSettings withRedstone(RedstoneMode redstone) {
        return new SalvageSettings(this.filter, redstone, this.enabled, this.threshold);
    }

    public SalvageSettings withEnabled(boolean enabled) {
        return new SalvageSettings(this.filter, this.redstone, enabled, this.threshold);
    }

    public SalvageSettings withThreshold(int threshold) {
        return new SalvageSettings(this.filter, this.redstone, this.enabled, threshold);
    }
}
