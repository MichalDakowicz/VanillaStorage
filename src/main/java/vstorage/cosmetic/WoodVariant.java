package vstorage.cosmetic;

import com.mojang.serialization.Codec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

/**
 * The frame material of a Vanilla Storage block (OVERVIEW §8).
 *
 * <p>A variant is a <em>data component</em> on a single item rather than a separate registry entry per
 * material, which is what keeps the creative tab and the recipe book from filling up with fifteen
 * near-identical trims. Placed blocks carry the same value, and sneak-scrolling cycles it in world.
 */
public enum WoodVariant implements StringRepresentable {
    OAK("oak"),
    SPRUCE("spruce"),
    BIRCH("birch"),
    JUNGLE("jungle"),
    ACACIA("acacia"),
    DARK_OAK("dark_oak"),
    MANGROVE("mangrove"),
    CHERRY("cherry"),
    PALE_OAK("pale_oak"),
    BAMBOO("bamboo"),
    CRIMSON("crimson"),
    WARPED("warped"),
    STONE("stone"),
    DEEPSLATE("deepslate"),
    COPPER("copper");

    /** What a block gets when nothing says otherwise, and what the component omits when absent. */
    public static final WoodVariant DEFAULT = OAK;

    public static final Codec<WoodVariant> CODEC = StringRepresentable.fromEnum(WoodVariant::values);
    public static final StreamCodec<FriendlyByteBuf, WoodVariant> STREAM_CODEC =
            NeoForgeStreamCodecs.enumCodec(WoodVariant.class);

    private static final WoodVariant[] VALUES = values();

    private final String name;

    WoodVariant(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }

    /** The variant {@code steps} places along the list, wrapping in both directions. */
    public WoodVariant cycle(int steps) {
        int length = VALUES.length;
        return VALUES[(this.ordinal() + steps % length + length) % length];
    }
}
