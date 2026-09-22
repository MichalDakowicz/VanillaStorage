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
    private static final int WIDTH = 320;
    private static final int HEIGHT = 200;

    /**
     * The chapter list down the left — the change round 5 made to this screen.
     *
     * <p>A manual you page through with no index is a manual you read once. Every other question a player brings
     * to it is "where is the bit about groups", and the answer was fourteen presses of a button. The list is the
     * thing a manual needs and the one thing paging cannot give you.
     *
     * <p>Eleven-pixel rows rather than eighteen, so all fourteen chapters fit without the list itself having to
     * scroll. A list with a scrollbar inside a book would be two things to navigate instead of one.
     */
    private static final int LIST_WIDTH = 104;

    private static final int LIST_ROW_HEIGHT = 11;

    /** Where the page's own text starts, past the list. */
    private static final int PAGE_LEFT = LIST_WIDTH + 16;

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

    /** How wide the page's text is wrapped: the panel, less the list and both margins. */
    private static final int PAGE_WIDTH = WIDTH - PAGE_LEFT - 12;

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
     * @param chapter the chapter's own name, as {@link #CHAPTERS} spells it, or {@code null} for the start.
     *                Unknown names open at the start too, which is the right failure: the book still works
     */
    public ManualScreen(@org.jspecify.annotations.Nullable Screen parent, @org.jspecify.annotations.Nullable String chapter) {
        super(Component.translatable("gui.vstorage.manual.title"));
        this.parent = parent;
        // The null check is load-bearing, and its absence is why the book crashed the game instead of opening.
        // CHAPTERS is a List.of, and an immutable list does not answer indexOf(null) with -1 the way an ArrayList
        // does -- it throws NullPointerException, because List.of forbids null elements and so refuses to be
        // asked about one at all. The "unknown chapter falls back to the first" promise above therefore held for
        // a misspelled name and failed for no name at all, which is precisely the case the no-argument
        // constructor takes: the manual opened from the item in hand passes null, so every right-click on the
        // item threw before the screen could be shown.
        //
        // Checking the argument here beats the two alternatives. Making CHAPTERS an ArrayList would buy the -1
        // and give up immutability, which is worth more than the one method whose null handling differs; making
        // the no-argument constructor pass CHAPTERS.getFirst() would fix this caller and leave the next one --
        // any screen whose help chapter is computed and comes back null -- to rediscover the same crash.
        this.chapter = chapter == null ? 0 : Math.max(0, CHAPTERS.indexOf(chapter));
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

        // The turn buttons stay: a chapter is still several pages, and the list chooses the chapter rather
        // than replacing the act of reading through one.
        this.addRenderableWidget(Button.builder(
                        Component.literal("<"), button -> this.turn(-1))
                .bounds(this.left + PAGE_LEFT, this.top + HEIGHT - 26, 20, 18)
                .build());
        this.addRenderableWidget(Button.builder(
                        Component.literal(">"), button -> this.turn(1))
                .bounds(this.left + WIDTH - 28, this.top + HEIGHT - 26, 20, 18)
                .build());
    }

    /** Which chapter row a screen position falls on, or -1. */
    private int chapterAt(double mouseX, double mouseY) {
        int x = (int) mouseX - this.left - 8;
        int y = (int) mouseY - this.top - BODY_TOP;
        if (x < 0 || x >= LIST_WIDTH || y < 0) {
            return -1;
        }
        int index = y / LIST_ROW_HEIGHT;
        return index < CHAPTERS.size() ? index : -1;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        int chapter = this.chapterAt(event.x(), event.y());
        if (chapter >= 0) {
            this.chapter = chapter;
            this.page = 0;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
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
                Component.translatable("gui.vstorage.manual." + CHAPTERS.get(chapter) + ".body"), PAGE_WIDTH);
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
        VSPanel.inset(
                graphics,
                this.left + 6,
                this.top + BODY_TOP - 2,
                LIST_WIDTH + 4,
                CHAPTERS.size() * LIST_ROW_HEIGHT + 4);
        super.extractRenderState(graphics, mouseX, mouseY, partial);

        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.manual.contents"),
                this.left + 8,
                this.top + 12,
                LIST_WIDTH);

        String key = "gui.vstorage.manual." + CHAPTERS.get(this.chapter);
        graphics.text(
                this.font,
                VSPanel.clip(this.font, Component.translatable(key), PAGE_WIDTH),
                this.left + PAGE_LEFT,
                this.top + 12,
                VSPanel.LABEL,
                false);

        // The index. Selection is the row's own wash rather than a colour on the text, so the chapter you are
        // reading is findable at a glance rather than by comparing fourteen shades of grey.
        int hovered = this.chapterAt(mouseX, mouseY);
        for (int index = 0; index < CHAPTERS.size(); index++) {
            int rowY = this.top + BODY_TOP + index * LIST_ROW_HEIGHT;
            VSPanel.row(
                    graphics,
                    this.left + 8,
                    rowY - 1,
                    LIST_WIDTH,
                    LIST_ROW_HEIGHT,
                    false,
                    index == hovered,
                    index == this.chapter);
            graphics.text(
                    this.font,
                    VSPanel.clip(
                            this.font,
                            Component.translatable("gui.vstorage.manual." + CHAPTERS.get(index)),
                            LIST_WIDTH - 6),
                    this.left + 11,
                    rowY + 1,
                    index == this.chapter ? VSPanel.TEXT : VSPanel.LABEL,
                    false);
        }

        // Wrapped rather than hand-broken, so a translation with longer words still fits the page; then cut
        // into pages, so a long chapter cannot draw over the buttons.
        List<FormattedCharSequence> lines = this.bodyOf(this.chapter);
        int first = this.page * LINES_PER_PAGE;
        int last = Math.min(lines.size(), first + LINES_PER_PAGE);
        int y = this.top + BODY_TOP;
        for (int line = first; line < last; line++) {
            graphics.text(this.font, lines.get(line), this.left + PAGE_LEFT, y, VSPanel.LABEL, false);
            y += LINE_HEIGHT;
        }

        graphics.centeredText(
                this.font,
                Component.translatable(
                        "gui.vstorage.manual.page", this.currentPage(), this.totalPages()),
                this.left + PAGE_LEFT + PAGE_WIDTH / 2,
                this.top + HEIGHT - 22,
                VSPanel.LABEL);

        // §11 — where you came in. A manual opened from a screen closes back to it, and saying which screen is
        // what makes the '?' feel like a footnote rather than like leaving.
        if (this.parent != null) {
            graphics.text(
                    this.font,
                    VSPanel.clip(
                            this.font,
                            Component.translatable("gui.vstorage.manual.from", this.parent.getTitle()),
                            LIST_WIDTH + 4),
                    this.left + 8,
                    this.top + HEIGHT - 20,
                    VSPanel.TEXT_DIM,
                    false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
