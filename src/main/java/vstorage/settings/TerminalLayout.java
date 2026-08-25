package vstorage.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * How big one player likes their terminal grid (OVERVIEW §7).
 *
 * <p>Per player rather than per block, and that is the whole design: two people using the same terminal must
 * not fight over its size, and a player who set up their layout should find it again at every terminal they
 * own. It rides on a player data attachment, so it survives death, dimension changes and relogging.
 *
 * <p>The bounds are §7's: 3–12 rows by 9–16 columns. Clamped in the constructor rather than validated at the
 * call sites, so a hand-edited save or a malicious packet produces a small grid instead of a broken screen.
 *
 * @param rows    visible rows of items, before scrolling
 * @param columns items per row
 */
public record TerminalLayout(int rows, int columns) {
    public static final int MIN_ROWS = 3;
    public static final int MAX_ROWS = 12;
    public static final int MIN_COLUMNS = 9;
    public static final int MAX_COLUMNS = 16;

    /**
     * What a player who has never resized their terminal gets: nine wide, eight tall.
     *
     * <p><b>Deliberately taller than the screen vanilla guarantees.</b> Eight rows makes the panel 278 pixels
     * tall and vanilla only promises 240, so this default does not fit at every GUI scale. That is the point:
     * a terminal is a screen you read, the item you want is usually not in the first forty-five cells, and the
     * old five-row default made "scroll" the first thing every player did with every terminal. The sizes people
     * actually dragged out during the alpha were all taller than five.
     *
     * <p>What makes an over-tall default safe rather than a trap is {@link TerminalGeometry#rowsThatFit}: the
     * screen measures the window on open and asks the server for the tallest grid that fits, so a small window
     * gets a smaller terminal instead of one whose resize grip is off the bottom edge. A Crafting Terminal is
     * the same eight rows on a big window and clamps to four on a 1080p screen at the GUI scale Minecraft
     * picks for it — which is the size §4.5 was drawn at anyway.
     */
    public static final TerminalLayout DEFAULT =
            new TerminalLayout(TerminalGeometry.DEFAULT_ROWS, TerminalGeometry.DEFAULT_COLUMNS);

    public TerminalLayout {
        rows = Math.clamp(rows, MIN_ROWS, MAX_ROWS);
        columns = Math.clamp(columns, MIN_COLUMNS, MAX_COLUMNS);
    }

    /** A map codec, because a data attachment serializes into a compound rather than a bare value. */
    public static final MapCodec<TerminalLayout> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.INT.optionalFieldOf("rows", DEFAULT.rows()).forGetter(TerminalLayout::rows),
                    Codec.INT.optionalFieldOf("columns", DEFAULT.columns()).forGetter(TerminalLayout::columns))
            .apply(instance, TerminalLayout::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalLayout> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    TerminalLayout::rows,
                    ByteBufCodecs.VAR_INT,
                    TerminalLayout::columns,
                    TerminalLayout::new);
}
