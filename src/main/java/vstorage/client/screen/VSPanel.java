package vstorage.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Vanilla-styled GUI chrome, drawn rather than blitted.
 *
 * <p>Every panel, slot and bar in this mod's screens is built from fills and vanilla's own {@code container/slot}
 * sprite instead of a bespoke background PNG. Two reasons, and both are about the art direction of §8 rather than
 * about saving effort:
 *
 * <ul>
 *   <li>The colours are vanilla's own GUI palette, so the screens match a chest at every GUI scale and follow a
 *       resource pack's slot sprite for free.</li>
 *   <li>A resizable terminal (§14, 2.4) cannot be a fixed-size texture. Drawing the frame means the layout is a
 *       function of its dimensions from the start rather than something that has to be re-cut later.</li>
 * </ul>
 */
public final class VSPanel {
    /** Vanilla's container background grey. */
    public static final int BACKGROUND = 0xFFC6C6C6;

    /** The light edge of a raised panel: top and left. */
    public static final int HIGHLIGHT = 0xFFFFFFFF;

    /** The dark edge of a raised panel: bottom and right. */
    public static final int SHADOW = 0xFF555555;

    /** The outer border every vanilla container screen has. */
    public static final int BORDER = 0xFF373737;

    /** The recessed grey of a sunken area — a list, a map, a text field's well. */
    public static final int INSET = 0xFF8B8B8B;

    /** Vanilla's container label colour. */
    public static final int LABEL = 0xFF404040;

    public static final int TEXT = 0xFFFFFFFF;

    public static final int TEXT_DIM = 0xFF9E9E9E;

    /** The row highlight under the mouse, matching a slot's hover white at the same alpha vanilla uses. */
    public static final int HOVER = 0x80FFFFFF;

    /** Vanilla's slot sprite, so a resource pack restyling chests restyles the terminal too. */
    public static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");

    private VSPanel() {}

    /** The outer frame of a screen: border, background, and the bevel that makes it read as raised. */
    public static void panel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, BACKGROUND);
        graphics.horizontalLine(x + 1, x + width - 3, y + 1, HIGHLIGHT);
        graphics.verticalLine(x + 1, y + 1, y + height - 3, HIGHLIGHT);
        graphics.horizontalLine(x + 2, x + width - 2, y + height - 2, SHADOW);
        graphics.verticalLine(x + width - 2, y + 2, y + height - 2, SHADOW);
    }

    /** A sunken area: the inverse bevel, for anything the player reads rather than presses. */
    public static void inset(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, INSET);
        graphics.horizontalLine(x, x + width - 1, y, SHADOW);
        graphics.verticalLine(x, y, y + height - 1, SHADOW);
        graphics.horizontalLine(x, x + width - 1, y + height - 1, HIGHLIGHT);
        graphics.verticalLine(x + width - 1, y, y + height - 1, HIGHLIGHT);
    }

    /** One 18×18 item cell, using vanilla's slot sprite. */
    public static void slot(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT, x - 1, y - 1, 18, 18);
    }

    /** A horizontal fill bar, coloured by how full it is (§6, tab 1's green-amber-red). */
    public static void bar(GuiGraphicsExtractor graphics, int x, int y, int width, int height, float fraction) {
        graphics.fill(x, y, x + width, y + height, 0xFF3A3A3A);
        int filled = Math.round(Math.clamp(fraction, 0.0F, 1.0F) * (width - 2));
        if (filled > 0) {
            graphics.fill(x + 1, y + 1, x + 1 + filled, y + height - 1, fillColour(fraction));
        }
    }

    /**
     * Green through amber to red as a container fills.
     *
     * <p>Interpolated rather than three buckets, so a bank of drawers reads as a gradient across the map and
     * "which of these is nearly full" is answerable at a glance instead of only at the thresholds.
     */
    public static int fillColour(float fraction) {
        float clamped = Math.clamp(fraction, 0.0F, 1.0F);
        int red = clamped < 0.5F ? Math.round(0x55 + (0xFF - 0x55) * (clamped * 2.0F)) : 0xFF;
        int green = clamped < 0.5F ? 0xCC : Math.round(0xCC * (1.0F - (clamped - 0.5F) * 2.0F) + 0x33);
        return 0xFF000000 | (red << 16) | (green << 8) | 0x33;
    }

    /**
     * A large count in a readable width: 1,024 stays 1,024; 12,345 becomes 12.3K.
     *
     * <p>An item cell is sixteen pixels wide, so a network holding two million cobblestone has to say so in
     * four characters or the number stops being information and becomes a smear.
     */
    public static String shortCount(long count) {
        if (count < 1_000L) {
            return Long.toString(count);
        }
        if (count < 1_000_000L) {
            return trim(count / 1_000.0) + "K";
        }
        if (count < 1_000_000_000L) {
            return trim(count / 1_000_000.0) + "M";
        }
        return trim(count / 1_000_000_000.0) + "B";
    }

    private static String trim(double value) {
        return value >= 100.0
                ? Long.toString(Math.round(value))
                : String.format(java.util.Locale.ROOT, "%.1f", value);
    }

    /** The full count with thousands separators, for tooltips where there is room for the truth. */
    public static String fullCount(long count) {
        return String.format(java.util.Locale.ROOT, "%,d", count);
    }

    /**
     * The "?" button §11 asks every screen to have.
     *
     * <p>One helper rather than four copies, so the button is the same size in the same corner everywhere and a
     * screen adding one cannot get the geometry subtly wrong. It opens the manual at the chapter the caller
     * names and comes back to the caller when closed.
     *
     * @param chapter the manual chapter this screen is about, by name (see {@code ManualScreen})
     */
    public static Button helpButton(Screen screen, int x, int y, String chapter) {
        return Button.builder(
                        Component.literal("?"),
                        ignored -> Minecraft.getInstance().setScreenAndShow(new ManualScreen(screen, chapter)))
                .bounds(x, y, 12, 12)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.help")))
                .build();
    }
}
