package vstorage.cosmetic;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import org.jspecify.annotations.Nullable;

/**
 * A dye applied to a network block, plus the undyed state (OVERVIEW §8, §3.2).
 *
 * <p>Sixteen dyes and {@code NONE}, as one blockstate property. {@code NONE} is not white: it is "nobody has
 * said", and that distinction is what makes {@code colorSegregation} safe to turn on in an existing world —
 * an undyed trim connects to everything, so switching the toggle on does not silently cut a base in half
 * (§13, Q4). You segregate by dyeing the runs you want separated, not by dyeing everything else.
 *
 * <p>The tint itself is a client-side colour multiplied over the frame texture, which is why the sprites are
 * greyscale-friendly flat panels: one texture set, sixteen colours, no extra art.
 */
public enum TrimColor implements StringRepresentable {
    NONE("none", null),
    WHITE("white", DyeColor.WHITE),
    ORANGE("orange", DyeColor.ORANGE),
    MAGENTA("magenta", DyeColor.MAGENTA),
    LIGHT_BLUE("light_blue", DyeColor.LIGHT_BLUE),
    YELLOW("yellow", DyeColor.YELLOW),
    LIME("lime", DyeColor.LIME),
    PINK("pink", DyeColor.PINK),
    GRAY("gray", DyeColor.GRAY),
    LIGHT_GRAY("light_gray", DyeColor.LIGHT_GRAY),
    CYAN("cyan", DyeColor.CYAN),
    PURPLE("purple", DyeColor.PURPLE),
    BLUE("blue", DyeColor.BLUE),
    BROWN("brown", DyeColor.BROWN),
    GREEN("green", DyeColor.GREEN),
    RED("red", DyeColor.RED),
    BLACK("black", DyeColor.BLACK);

    public static final com.mojang.serialization.Codec<TrimColor> CODEC =
            StringRepresentable.fromEnum(TrimColor::values);

    private static final TrimColor[] VALUES = values();

    private final String name;
    private final @Nullable DyeColor dye;

    TrimColor(String name, @Nullable DyeColor dye) {
        this.name = name;
        this.dye = dye;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }

    public @Nullable DyeColor dye() {
        return this.dye;
    }

    /** The colour the frame texture is multiplied by. Undyed is white, i.e. the texture unchanged. */
    public int tint() {
        return this.dye == null ? 0xFFFFFFFF : 0xFF000000 | this.dye.getTextureDiffuseColor() & 0x00FFFFFF;
    }

    public static TrimColor of(DyeColor dye) {
        return VALUES[dye.ordinal() + 1];
    }

    /**
     * Whether two blocks may connect under {@code colorSegregation} (§3.2).
     *
     * <p>Undyed connects to anything, which is what makes the toggle non-destructive; two dyed blocks connect
     * only if they match. The rule is symmetric on purpose — connectivity that depended on which block was
     * placed first would be impossible to reason about while building.
     */
    public boolean connectsTo(TrimColor other) {
        return this == NONE || other == NONE || this == other;
    }

    public static TrimColor byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : NONE;
    }
}
