package vstorage.client.screen;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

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
 *
 * <p><b>Every screen in the mod draws its structure from this class and nowhere else.</b> That was not true until
 * the fourth test round, and the cost of it being untrue is exactly what the round reported: the Salvage Bench
 * had its own tab strip whose highlight sat several pixels off its own label, three panes that scrolled with no
 * scrollbar to say so, and rows that drew an item icon with no name beside it. None of those were hard problems;
 * they were four screens each solving the same problem slightly differently. The rule now is that a list, a tab,
 * a row, a header or a scrollbar is one of the helpers below — if a screen needs a shape this class does not
 * have, the shape goes in here first.
 *
 * <p><b>A warning about coordinates, because it has bitten twice.</b> {@code extractBackground} runs in screen
 * space, so it must add {@code leftPos}/{@code topPos} itself. {@code extractLabels} runs inside a
 * {@code pose().translate(leftPos, topPos)} that vanilla pushes for it (see {@code AbstractContainerScreen
 * .extractContents}), so anything drawn from there must use panel-relative coordinates and must <em>not</em> add
 * the offsets again. Round 4's "the icons are offset a lot ... they are next to the inventory" was precisely
 * that: {@code leftPos} added twice, which at the default GUI position lands an item icon down in the player
 * inventory. Every helper here takes coordinates in whichever space the caller is already in and adds nothing.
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

    /**
     * The faint stripe on every other row of a list.
     *
     * <p>Black at low alpha rather than a second grey, so it works over the inset grey, over a slot sprite and
     * over a resource pack's replacement for either. Round 4's "looks bland" is mostly this: a list of fifteen
     * identical-height rows on one flat grey gives the eye nothing to track along, and one nearly-invisible
     * stripe fixes it without adding a colour to the palette.
     */
    public static final int STRIPE = 0x18000000;

    /** The hairline under a section header and between stacked controls. */
    public static final int RULE = 0xFF6E6E6E;

    /**
     * The selection colour, used as a border rather than a fill.
     *
     * <p>A muted slate blue: it has to read as "this one" against vanilla grey without becoming the brightest
     * thing on the screen, and it has to be distinguishable from {@link #GOOD} and {@link #WARN} by hue alone
     * for anyone who cannot separate them by brightness.
     */
    public static final int SELECT = 0xFF4A6E9E;

    /** The same colour as a wash, for the body of a selected row. */
    public static final int SELECT_FILL = 0x504A6E9E;

    /**
     * The face of a {@link #pressed} tile: between {@link #BACKGROUND} and {@link #INSET}.
     *
     * <p>Not {@link #INSET} itself, which is the colour of a well — a pressed tile that dark reads as a hole in the
     * card rather than as a button that has been pushed.
     */
    public static final int PRESSED = 0xFFA4A4A4;

    /** The same darkening laid over an icon, for a pressed tile whose face is an item. */
    public static final int PRESSED_WASH = 0x40000000;

    /** "This worked", "this is allowed", "this is armed". */
    public static final int GOOD = 0xFF7BC46C;

    /** "This was skipped", "this is not configured yet", "read this before pressing the button". */
    public static final int WARN = 0xFFE0A030;

    /** "This will refuse", "this is offline", "this is the destructive one". */
    public static final int DANGER = 0xFFD05A4A;

    /**
     * The colour of a number that was <em>not</em> scaled.
     *
     * <p>Lives here rather than in the Salvage screen because §4.14's one generous rule — tier and trim
     * materials come back whole — is a thing the player has to be able to see, and the same distinction turns
     * up in the crafting planner's "already in the network" rows.
     */
    public static final int WHOLE = 0xFF7BB6E0;

    /** Vanilla's slot sprite, so a resource pack restyling chests restyles the terminal too. */
    public static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");

    /** Width of a drawn scrollbar, matching vanilla's creative-tab scroller so the gesture feels familiar. */
    public static final int SCROLLBAR_WIDTH = 6;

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

    /**
     * A section header: the label, and a hairline that runs from it to the right edge of the thing it names.
     *
     * <p>The rule is what makes a screen with four regions read as four regions rather than as a wall of text —
     * and it is cheap enough that every pane can afford one. The caller passes the header's own baseline, so a
     * header always sits <em>above</em> the area it labels; §4.14's bench had its pane headers computed as
     * {@code panesTop - 10} while its tab strip ended at {@code panesTop - 4}, and the two drew on top of each
     * other. Making the caller name both numbers did not stop that; giving the header a helper that the tab
     * strip also uses, so both are laid out from one set of constants, is what stops it.
     *
     * @param width the full width of the area being labelled, so the rule knows where to stop
     */
    public static void header(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int width) {
        graphics.text(font, text, x, y, LABEL, false);
        int ruleStart = x + font.width(text) + 4;
        int ruleEnd = x + width;
        if (ruleEnd > ruleStart) {
            graphics.horizontalLine(ruleStart, ruleEnd - 1, y + 3, RULE);
        }
    }

    /**
     * One row of a list: the stripe, the hover, and the selection, in that order.
     *
     * <p>Selection is a border and a wash rather than a solid fill, because a solid fill under an item icon and
     * two lines of text makes both harder to read than they were — and because a row can be both selected and
     * hovered, and two solid fills cannot both be visible.
     */
    public static void row(
            GuiGraphicsExtractor graphics,
            int x,
            int y,
            int width,
            int height,
            boolean odd,
            boolean hovered,
            boolean selected) {
        if (odd) {
            graphics.fill(x, y, x + width, y + height, STRIPE);
        }
        if (selected) {
            graphics.fill(x, y, x + width, y + height, SELECT_FILL);
            graphics.outline(x, y, width, height, SELECT);
        }
        if (hovered) {
            graphics.fill(x, y, x + width, y + height, HOVER);
        }
    }

    /**
     * A tab in a strip, drawn so the selected one is continuous with the panel below it.
     *
     * <p>That continuity is the whole trick vanilla's creative inventory uses, and it is what makes a tab strip
     * legible without any colour: the selected tab has no bottom edge, so it reads as the front of the thing you
     * are looking at, while the others are bevelled shut. Round 4's report on the bench tab strip — "the
     * candidates count overlays the salvage uncraft auto row" — was partly a layout collision and partly that
     * the tabs were a translucent white rectangle with a label near it, which does not read as a tab at all.
     *
     * @param selected whether this is the tab whose contents are showing
     * @param hovered  whether the mouse is over it, so an unselected tab still answers the mouse
     */
    public static void tab(
            GuiGraphicsExtractor graphics,
            Font font,
            Component label,
            int x,
            int y,
            int width,
            int height,
            boolean selected,
            boolean hovered) {
        if (selected) {
            graphics.fill(x, y, x + width, y + height, BACKGROUND);
            graphics.horizontalLine(x, x + width - 1, y, BORDER);
            graphics.verticalLine(x, y + 1, y + height - 1, BORDER);
            graphics.verticalLine(x + width - 1, y + 1, y + height - 1, BORDER);
            // Deliberately no bottom line: the tab and the panel under it are one surface.
            graphics.horizontalLine(x + 1, x + width - 2, y + 1, HIGHLIGHT);
        } else {
            graphics.fill(x, y + 1, x + width, y + height, INSET);
            graphics.horizontalLine(x, x + width - 1, y + 1, BORDER);
            graphics.verticalLine(x, y + 2, y + height - 1, BORDER);
            graphics.verticalLine(x + width - 1, y + 2, y + height - 1, BORDER);
            graphics.horizontalLine(x, x + width - 1, y + height - 1, BORDER);
            if (hovered) {
                graphics.fill(x + 1, y + 2, x + width - 1, y + height - 1, HOVER);
            }
        }
        Component fitted = clip(font, label, width - 6);
        graphics.text(
                font,
                fitted,
                x + (width - font.width(fitted)) / 2,
                y + (height - 8) / 2 + (selected ? 1 : 2),
                selected ? LABEL : TEXT_DIM,
                false);
    }

    /**
     * A tile pushed in: the border, a face darker than {@link #BACKGROUND}, and the bevel turned round so the
     * shadow falls on the top and left edges (§7).
     *
     * <p>The chosen state of every tile beside the terminal's cards. It used to be a raised tile with a two-pixel
     * {@link #SELECT} stripe down its left edge, and the user's verdict was that the stripes did not match the rest
     * of the screen: nothing else in the mod marks a choice with a coloured edge on a grey button. A pressed button
     * is the one picture of "this one is on" that vanilla's own grey language already has, and it reads without
     * depending on hue.
     */
    public static void pressed(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, PRESSED);
        graphics.horizontalLine(x + 1, x + width - 2, y + 1, SHADOW);
        graphics.verticalLine(x + 1, y + 1, y + height - 2, SHADOW);
    }

    /**
     * A tab beside a card: raised when it is not the chosen one, {@link #pressed} when it is.
     *
     * <p>The terminal's workstation tabs are shortcuts to real menus, while its Crafting tab points at the
     * 3×3 already in the card. Giving both the same frame makes the shared right rail read as navigation. For a
     * tab whose face is an item icon, use the overload that takes the stack: an icon covers the whole face of an
     * 18-pixel tile, so the pressed face alone would hardly show.
     */
    public static void sideTab(
            GuiGraphicsExtractor graphics, int x, int y, int size, boolean selected, boolean hovered) {
        if (selected) {
            pressed(graphics, x, y, size, size);
        } else {
            panel(graphics, x, y, size, size);
        }
        if (hovered) {
            graphics.fill(x + 2, y + 2, x + size - 2, y + size - 2, HOVER);
        }
    }

    /**
     * A tab whose face is an item icon, with the pressed state darkening the icon as well as the tile.
     *
     * <p>The wash goes over the icon because nothing else could be seen: a sixteen-pixel icon on an eighteen-pixel
     * tile leaves exactly the one-pixel border uncovered, so a chosen crafting table on a pressed face looked the
     * same as an unchosen one. Drawing it after the item is enough to put it on top — 26.2's GUI state stacks each
     * submission above anything earlier it overlaps (API-NOTES §48).
     */
    public static void sideTab(
            GuiGraphicsExtractor graphics,
            int x,
            int y,
            int size,
            ItemStack icon,
            boolean selected,
            boolean hovered) {
        sideTab(graphics, x, y, size, selected, hovered);
        int inset = (size - 16) / 2;
        graphics.item(icon, x + inset, y + inset);
        if (selected) {
            graphics.fill(x + 1, y + 1, x + size - 1, y + size - 1, PRESSED_WASH);
        }
    }

    /**
     * A rail tile: a button drawn as a {@link #sideTab} with a short label, pressed while {@code chosen} says so.
     *
     * <p>The terminal's left-hand rail used vanilla's own button sprite, which is a different object from every
     * other tile on the screen — a rounded, lit button beside flat bevelled cards — and the user asked for the rail
     * to match the rest. A {@code Button} subclass rather than a drawn rectangle with a hit test, because it keeps
     * everything a vanilla button already does for free: the tooltip, the click sound, narration and keyboard focus.
     *
     * @param chosen whether the tile is on; {@code () -> false} for a plain action
     */
    public static Button tile(
            Component label,
            Button.OnPress onPress,
            int x,
            int y,
            int size,
            @Nullable Tooltip tooltip,
            BooleanSupplier chosen) {
        return Button.builder(label, onPress)
                .bounds(x, y, size, size)
                .tooltip(tooltip)
                .build(builder -> new Tile(builder, chosen));
    }

    /** See {@link #tile}. */
    private static final class Tile extends Button {
        private final BooleanSupplier chosen;

        private Tile(Button.Builder builder, BooleanSupplier chosen) {
            super(builder);
            this.chosen = chosen;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            boolean down = this.chosen.getAsBoolean();
            // Hovered, not hovered-or-focused: a mouse click leaves vanilla's focus on the button it clicked, so a
            // focus highlight would stay lit on the last tile pressed until something else took focus.
            sideTab(graphics, this.getX(), this.getY(), this.getWidth(), down, this.isHovered());
            Font font = Minecraft.getInstance().font;
            Component label = clip(font, this.getMessage(), this.getWidth() - 4);
            // A pressed label sits one pixel down and right, as the face it is printed on has moved.
            int shift = down ? 1 : 0;
            graphics.text(
                    font,
                    label,
                    this.getX() + (this.getWidth() - font.width(label)) / 2 + shift,
                    this.getY() + (this.getHeight() - 8) / 2 + shift,
                    this.active ? LABEL : TEXT_DIM,
                    false);
        }
    }

    /**
     * A small on/off cell with a label in it — the face screen's net of a cube (§8.3).
     *
     * <p>Drawn rather than made a vanilla {@code Button} because vanilla's button has no pressed state, and the
     * whole content of this control is which of them are on. A colour-only distinction would also be the wrong
     * answer on its own: a cell that is on is <em>raised</em> and a cell that is off is <em>sunken</em>, so it
     * reads at a glance without depending on hue.
     *
     * @param on      whether the thing this names is showing
     * @param hovered whether the mouse is over it
     */
    public static void toggleTile(
            GuiGraphicsExtractor graphics,
            Font font,
            Component label,
            int x,
            int y,
            int width,
            int height,
            boolean on,
            boolean hovered) {
        if (on) {
            panel(graphics, x, y, width, height);
        } else {
            inset(graphics, x, y, width, height);
        }
        if (hovered) {
            graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, HOVER);
        }
        Component fitted = clip(font, label, width - 4);
        graphics.text(
                font,
                fitted,
                x + (width - font.width(fitted)) / 2,
                y + (height - 8) / 2,
                on ? LABEL : TEXT_DIM,
                false);
    }

    /**
     * A vertical scrollbar for a list, drawn only when the list actually overflows.
     *
     * <p><b>Drawn only when it overflows, and that is the point of it.</b> Round 4 reported "no full durability
     * listed and they should be" against a pane that was listing them perfectly well twenty rows further down:
     * the pane scrolled, the mouse wheel worked, and nothing on screen said either of those things was true. A
     * scrollbar is not decoration here — it is the only thing that tells a player the list is longer than the
     * hole they are looking at it through.
     *
     * @param total   how many rows exist
     * @param visible how many fit
     * @param scroll  the index of the first visible row
     */
    public static void scrollbar(
            GuiGraphicsExtractor graphics, int x, int y, int height, int total, int visible, int scroll) {
        if (total <= visible || visible <= 0) {
            return;
        }
        graphics.fill(x, y, x + SCROLLBAR_WIDTH, y + height, 0xFF6E6E6E);
        graphics.verticalLine(x, y, y + height - 1, SHADOW);

        int thumb = Math.max(8, height * visible / total);
        int travel = height - thumb;
        int offset = travel * scroll / Math.max(1, total - visible);
        int top = y + Math.clamp(offset, 0, travel);

        graphics.fill(x, top, x + SCROLLBAR_WIDTH, top + thumb, BACKGROUND);
        graphics.horizontalLine(x, x + SCROLLBAR_WIDTH - 2, top, HIGHLIGHT);
        graphics.verticalLine(x, top, top + thumb - 2, HIGHLIGHT);
        graphics.horizontalLine(x + 1, x + SCROLLBAR_WIDTH - 1, top + thumb - 1, SHADOW);
        graphics.verticalLine(x + SCROLLBAR_WIDTH - 1, top + 1, top + thumb - 1, SHADOW);
    }

    /**
     * The same text, cut to fit a pixel width, with an ellipsis when it had to be cut.
     *
     * <p>Round 4's "item names are nonexistent" was a screen that had nowhere to put a name and so did not draw
     * one. Making room is a layout change; making the name survive being given not quite enough room is this,
     * and without it the fix would have been "names, which overflow into the next column".
     *
     * <p>The plain-string path is used because a truncated name never needs to keep its formatting: everything
     * this clips is either an item's hover name or a translated label, and neither is styled per-character.
     */
    public static Component clip(Font font, Component text, int maxWidth) {
        if (maxWidth <= 0) {
            return Component.empty();
        }
        String plain = text.getString();
        if (font.width(plain) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        if (font.width(ellipsis) > maxWidth) return Component.empty();
        String fitted = font.plainSubstrByWidth(plain, Math.max(0, maxWidth - font.width(ellipsis)));
        return Component.literal(fitted + ellipsis);
    }

    /** How far a list may be scrolled: never past the point where the last row sits at the bottom. */
    public static int clampScroll(int scroll, int total, int visible) {
        return Math.clamp(scroll, 0, Math.max(0, total - visible));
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
     * A durability bar, using vanilla's own hue ramp for an item's damage bar.
     *
     * <p>Not {@link #bar}, and the difference is the direction of the meaning: a container bar goes green to red
     * as it <em>fills</em>, while a durability bar goes red to green as the item gets <em>healthier</em>. Feeding
     * one to the other by inverting the fraction would draw the right colours for the wrong reason and the next
     * person to read it would flip it back.
     *
     * <p>The formula is vanilla's, {@code Mth.hsvToRgb(fraction / 3, 1, 1)}, so a bar in one of our lists is the
     * same colour as the bar under the same item's icon in a chest. That match is the whole point: §4.14's
     * candidates pane is a list of worn tools, and a player reads their condition from a colour they already
     * know rather than from one we invented.
     */
    public static void durabilityBar(
            GuiGraphicsExtractor graphics, int x, int y, int width, int height, float fraction) {
        float clamped = Math.clamp(fraction, 0.0F, 1.0F);
        graphics.fill(x, y, x + width, y + height, 0xFF3A3A3A);
        int filled = Math.round(clamped * (width - 2));
        if (filled > 0) {
            graphics.fill(
                    x + 1,
                    y + 1,
                    x + 1 + filled,
                    y + height - 1,
                    0xFF000000 | Mth.hsvToRgb(clamped / 3.0F, 1.0F, 1.0F));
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

    /** Compact stock text. Icon overlays also measure actual glyph width in {@link #countedItemDecorations}. */
    public static String shortCount(long count) {
        return vstorage.settings.ItemCountText.compact(count);
    }

    /**
     * Native durability/cooldown decorations with a measured, smaller network count (OVERVIEW §7).
     *
     * <p>Vanilla right-aligns at x+17 without constraining width. Even "12.3K" extends into its neighbour,
     * and a resource-pack font can make a shorter label wider still. Keep native decorators at their own
     * scale, suppress their count with empty text, then fit only our number plus shadow inside the icon.
     */
    public static void countedItemDecorations(GuiGraphicsExtractor graphics, Font font,
            net.minecraft.world.item.ItemStack stack, int x, int y, long count) {
        graphics.itemDecorations(font, stack, x, y, "");
        String text = shortCount(count);
        int width = font.width(text);
        float scale = vstorage.settings.ItemCountText.scale(width);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 16 - scale, y + 16 - scale);
        graphics.pose().scale(scale, scale);
        graphics.text(font, text, -width, -font.lineHeight, 0xFFFFFFFF, true);
        graphics.pose().popMatrix();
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
        return helpButton(screen, x, y, () -> chapter);
    }

    /**
     * The same, for a screen whose "relevant page" depends on what it is showing.
     *
     * <p>§11's promise is "the relevant page", and for a screen with seven tabs a fixed chapter cannot keep it.
     * The Hub's button named {@code diagnostics} — which is the <em>last</em> chapter — from all seven tabs, and
     * round 4 reported it exactly as it looked: "opens last page". The chapter is now asked for at press time.
     */
    public static Button helpButton(
            Screen screen, int x, int y, java.util.function.Supplier<String> chapter) {
        return Button.builder(
                        Component.literal("?"),
                        ignored -> Minecraft.getInstance()
                                .setScreenAndShow(new ManualScreen(screen, chapter.get())))
                .bounds(x, y, 12, 12)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.help")))
                .build();
    }

    /**
     * The same button at a slot's size, for a screen whose controls are an 18-pixel rail of tiles (§7).
     *
     * <p>A separate name rather than a size argument on {@link #helpButton}, because the twelve-pixel corner
     * button is right everywhere else and a screen should not have to decide: a corner takes the corner button,
     * a rail takes the tile. Drawn as a {@link #tile}, so it is the same object as the rest of the rail.
     */
    public static Button helpTile(Screen screen, int x, int y, String chapter) {
        return tile(
                Component.literal("?"),
                ignored -> Minecraft.getInstance().setScreenAndShow(new ManualScreen(screen, chapter)),
                x,
                y,
                18,
                Tooltip.create(Component.translatable("gui.vstorage.help")),
                () -> false);
    }
}
