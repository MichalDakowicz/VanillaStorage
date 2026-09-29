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
 * <p>The tint itself is a client-side colour multiplied over the frame texture, which is why the base coat is drawn
 * near-grey: one texture set, seventeen looks, no extra art. <b>Undyed is not "the texture unchanged" but copper</b>
 * — see {@link #UNDYED_TINT}.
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

    /**
     * What an undyed block's base coat is multiplied by: copper.
     *
     * <p>The user chose copper as the mod's undyed look (chosen alongside the generated base coat). There were two ways
     * to get it, and the one that lost is worth writing down because it is the obvious one: <b>draw copper into
     * the texture</b>. Every dye is multiplied over the base coat (§8.5), and a multiply can only darken — blue over
     * copper comes out a near-black purple, lime comes out olive. So the texture stays near-grey, every dye gets a
     * clean colour, and undyed is simply one more multiply. It also makes White a real choice, pale steel, instead
     * of a dye that looked exactly like no dye.
     *
     * <p>Pitched so that the base coat's field (~#bdb9b3) lands on vanilla copper_block's middle tone. Keep
     * {@code tools/generate_texture_preview.py}'s {@code "undyed"} equal to it, or the preview sheet lies.
     */
    public static final int UNDYED_TINT = 0xFFFF9A72;

    /** The colour the base coat is multiplied by: the dye's, or {@link #UNDYED_TINT}. */
    public int tint() {
        return this.dye == null ? UNDYED_TINT : 0xFF000000 | this.dye.getTextureDiffuseColor() & 0x00FFFFFF;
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
