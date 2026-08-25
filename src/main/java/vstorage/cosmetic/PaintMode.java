package vstorage.cosmetic;

import net.minecraft.util.StringRepresentable;

/**
 * What a Paint Brush click does (OVERVIEW §8.3).
 *
 * <p><b>A mode exists because the face screen had nowhere to open from.</b> Round 4 shipped a brush whose four
 * gestures were decided entirely by the <em>other</em> hand — a block facades, a dye recolours, an empty hand
 * toggles the clicked face, sneak strips — and that was a deliberately good rule: a modifier is a thing to be
 * told and a hand is a thing to be seen. It also used every gesture the brush had. §8.3's face screen needs one
 * more, and inventing a fifth click on a block would collide with the set that shipped and was tested.
 *
 * <p>So the fifth gesture is not a click at all: <b>sneak-scroll while holding the brush</b> cycles this. It is
 * the input the mod already used for a placed block's frame material before §8.2 removed those, and the one the
 * Config Card uses for its slots (§4.12) — a gesture players of this mod have already learnt.
 *
 * <p>The mode decides <em>which</em> of the three edits a click makes; the other hand still supplies the
 * material, because a dye or a donor block is a thing you have to be holding either way. What changed for a
 * player who never touches the wheel is that the brush now refuses with a sentence where it used to guess: with
 * a dye in hand in Facade mode you are told the mode wants a block, instead of the dye being spent.
 */
public enum PaintMode implements StringRepresentable {
    /** §8.2 — a dye in the other hand recolours the block, and the wiring rule reads the new colour. */
    RECOLOUR("recolour"),

    /** §8.3 — a block in the other hand becomes the block's appearance. Sneak strips it back off. */
    FACADE("facade"),

    /** §8.3 — opens the face screen for the block clicked, which is where overlays and copy-from live. */
    FACES("faces");

    public static final com.mojang.serialization.Codec<PaintMode> CODEC =
            StringRepresentable.fromEnum(PaintMode::values);

    public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, PaintMode> STREAM_CODEC =
            net.minecraft.network.codec.ByteBufCodecs.idMapper(PaintMode::byOrdinal, PaintMode::ordinal);

    /**
     * The mode a brush that has never been scrolled is in.
     *
     * <p>Facade, because it is the gesture §8.3 is actually about and the one a player reaches for a brush to
     * do. It is also the mode in which the round-4 behaviour is unchanged: brush plus a block facades.
     */
    public static final PaintMode DEFAULT = FACADE;

    private static final PaintMode[] VALUES = values();

    private final String name;

    PaintMode(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }

    /** The label the tooltip and the actionbar use. */
    public String translationKey() {
        return "gui.vstorage.paint_mode." + this.name;
    }

    /** The next mode in a given direction, wrapping. {@code step} is the sign of the scroll. */
    public PaintMode cycle(int step) {
        return VALUES[Math.floorMod(this.ordinal() + Integer.signum(step), VALUES.length)];
    }

    /** Clamped rather than throwing: this is read from a packet and from an item written by an older build. */
    public static PaintMode byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : DEFAULT;
    }
}
