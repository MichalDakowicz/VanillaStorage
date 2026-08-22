package vstorage.client.screen;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The Storage Manual's screen (OVERVIEW §11).
 *
 * <p>Fourteen chapters, each a title and as many pages of prose as it needs, drawn on the same panel the rest of
 * the mod uses. It is deliberately plain: the manual exists so that a player who has just crafted a Storage Chip
 * can find out what a link is, and a book that needed its own navigation tutorial would be missing the point.
 *
 * <p>Every line is a translation key. A pack that wants to rewrite the manual — or translate it — needs no
 * code, and a chapter added here is one entry in this list plus two lines of language file.
 */
public class ManualScreen extends Screen {
    private static final int WIDTH = 260;
    private static final int HEIGHT = 200;

    /** The chapters, in the order §11 lists them. */
    private static final List<String> CHAPTERS = List.of(
            "quick_start",
            "clusters",
            "priority",
            "reserves",
            "keep_list",
            "filters",
            "groups",
            "monitors",
            "racks",
            // Phase 3's two: what the nodes do, and how the planner reads (§4.6, §4.7). Placed after the blocks
            // they automate rather than at the end, because a player reading the manual straight through meets
            // the chests first and then the machinery that fills them.
            "automation",
            "crafting",
            // §4.14, §4.15 — after crafting, because salvaging only makes sense once you know what a thing cost.
            "salvage",
            "cosmetics",
            "diagnostics");

    /** Text lines that fit between the title and the button row. */
    private static final int BODY_TOP = 30;

    private static final int BODY_BOTTOM = HEIGHT - 30;

    private static final int LINE_HEIGHT = 10;

    private static final int LINES_PER_PAGE = (BODY_BOTTOM - BODY_TOP) / LINE_HEIGHT;

    private int chapter;

    /** Which page within the chapter. A long chapter is several pages, not one that runs off the panel. */
    private int page;

    private int left;
    private int top;

    /** What was open before, so a "?" can hand the player back to the screen they asked from. */
    private final @org.jspecify.annotations.Nullable Screen parent;

    public ManualScreen() {
        this(null, null);
    }

    /**
     * Opens at a named chapter, on the way back to {@code parent} (§11).
     *
     * <p>§11 promises that "every screen has a '?' that opens the relevant page", which needs two things this
     * constructor is: a chapter by name rather than by index, so a screen naming a chapter cannot silently point
     * at the wrong one when the list is reordered, and a way back, because a help page you have to close and
     * then re-open the Hub from is a help page nobody presses twice.
     *
     * @param chapter the chapter's own name, as {@link #CHAPTERS} spells it. Unknown names open at the start,
     *                which is the right failure: the book still works
     */
    public ManualScreen(@org.jspecify.annotations.Nullable Screen parent, @org.jspecify.annotations.Nullable String chapter) {
        super(Component.translatable("gui.vstorage.manual.title"));
        this.parent = parent;
        this.chapter = Math.max(0, CHAPTERS.indexOf(chapter));
    }

    /**
     * Closing goes back to what asked, when something did.
     *
     * <p>Deliberately not a "back" button: escape is the gesture a player already uses to leave a screen, and
     * the manual opened from an item has nothing to go back to, so one code path covers both.
     */
    @Override
    public void onClose() {
        if (this.parent != null) {
            net.minecraft.client.Minecraft.getInstance().setScreenAndShow(this.parent);
            return;
        }
        super.onClose();
    }

    @Override
    protected void init() {
        this.left = (this.width - WIDTH) / 2;
        this.top = (this.height - HEIGHT) / 2;

        this.addRenderableWidget(Button.builder(
                        Component.literal("<"), button -> this.turn(-1))
                .bounds(this.left + 8, this.top + HEIGHT - 26, 20, 18)
                .build());
        this.addRenderableWidget(Button.builder(
                        Component.literal(">"), button -> this.turn(1))
                .bounds(this.left + WIDTH - 28, this.top + HEIGHT - 26, 20, 18)
                .build());
    }

    /**
     * Turns one page, rolling over into the next or previous chapter.
     *
     * <p><b>Chapters are paginated rather than clipped.</b> The body used to be drawn from a fixed y with no
     * limit, so the two Phase 3 chapters — which are the longest — ran through the page counter, through the
     * buttons and off the bottom of the panel. AM2 reported it as "they overflow". Turning now steps through
     * pages first and chapters second, which is what a book does.
     */
    private void turn(int direction) {
        int pages = this.pageCount(this.chapter);
        int next = this.page + direction;
        if (next >= 0 && next < pages) {
            this.page = next;
            return;
        }
        this.chapter = Math.floorMod(this.chapter + direction, CHAPTERS.size());
        // Backwards into a chapter means its last page, not its first.
        this.page = direction < 0 ? this.pageCount(this.chapter) - 1 : 0;
    }

    /** How many pages one chapter's body needs. Always at least one, so an empty chapter still turns. */
    private int pageCount(int chapter) {
        return Math.max(1, (this.bodyOf(chapter).size() + LINES_PER_PAGE - 1) / LINES_PER_PAGE);
    }

    private List<FormattedCharSequence> bodyOf(int chapter) {
        return this.font.split(
                Component.translatable("gui.vstorage.manual." + CHAPTERS.get(chapter) + ".body"), WIDTH - 24);
    }

    /** How many pages the whole manual is, for the counter at the bottom. */
    private int totalPages() {
        int total = 0;
        for (int chapter = 0; chapter < CHAPTERS.size(); chapter++) {
            total += this.pageCount(chapter);
        }
        return total;
    }

    /** Which page of the whole manual is showing, one-based. */
    private int currentPage() {
        int before = 0;
        for (int chapter = 0; chapter < this.chapter; chapter++) {
            before += this.pageCount(chapter);
        }
        return before + this.page + 1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        // The dimmed level behind the page is Screen's own background pass; this only adds the panel and the
        // text, in front of it.
        VSPanel.panel(graphics, this.left, this.top, WIDTH, HEIGHT);
        super.extractRenderState(graphics, mouseX, mouseY, partial);

        String key = "gui.vstorage.manual." + CHAPTERS.get(this.chapter);
        graphics.text(
                this.font,
                Component.translatable(key),
                this.left + 12,
                this.top + 12,
                VSPanel.LABEL,
                false);

        // Wrapped rather than hand-broken, so a translation with longer words still fits the page; then cut
        // into pages, so a long chapter cannot draw over the buttons.
        List<FormattedCharSequence> lines = this.bodyOf(this.chapter);
        int first = this.page * LINES_PER_PAGE;
        int last = Math.min(lines.size(), first + LINES_PER_PAGE);
        int y = this.top + BODY_TOP;
        for (int line = first; line < last; line++) {
            graphics.text(this.font, lines.get(line), this.left + 12, y, VSPanel.LABEL, false);
            y += LINE_HEIGHT;
        }

        graphics.centeredText(
                this.font,
                Component.translatable(
                        "gui.vstorage.manual.page", this.currentPage(), this.totalPages()),
                this.left + WIDTH / 2,
                this.top + HEIGHT - 22,
                VSPanel.LABEL);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
