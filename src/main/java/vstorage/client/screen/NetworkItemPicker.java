package vstorage.client.screen;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.lwjgl.glfw.GLFW;
import vstorage.menu.AbstractNetworkMenu;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.NetworkItemQueryPayload;
import vstorage.network.sync.NetworkItemEntry;

/**
 * "What does this network hold?", as a dropdown under a filter's entry box (OVERVIEW §6, §9.3).
 *
 * <p>Round 4 asked for two halves of one idea: <i>"everywhere where an item can be selected allow dragging from
 * jei and searching with a list of items in the network"</i>. {@link ItemDropTarget} is the dragging half and
 * shipped; this is the searching half, and it is the one that matters more often, because the item a filter is
 * about is usually one this network already holds rather than one a recipe viewer had to be opened to find.
 *
 * <p><b>A dropdown, not a modal.</b> The list being edited stays on screen underneath, which is the whole reason
 * not to use an overlay: choosing what to add to a filter is a decision about what is already in it. It borrows
 * the terminal's own search — {@link TerminalView#matching} — so {@code @minecraft}, {@code #logs} and
 * {@code >64} mean here exactly what they mean there.
 *
 * <p><b>A handful of rows and a count, rather than a scrollbar.</b> A scrollable dropdown inside a screen that
 * already scrolls is two wheels fighting over the same pointer, and the picker's job is not browsing — it is
 * naming one item. Six rows where the host has room for six, fewer where it does not. When the query matches
 * more than fits, the footer says how many more there are, which is the honest version of a truncated list and
 * is also the prompt to type another letter.
 *
 * <p><b>An empty list explains itself.</b> "Nothing on this network matches that" and "this block is not on a
 * network" are different sentences, and the payload carries the status precisely so the second one can be said.
 * Silence was the terminal's bug for a whole round and is not repeated here.
 *
 * <p>Counts may be a second or two stale — the answer is a snapshot, not a subscription (§10). That is safe: a
 * picker's click writes an item's <em>name</em> into a filter, and nothing about the number was load-bearing.
 */
final class NetworkItemPicker {

    /** Row height. Fourteen, so a 16-pixel item icon overlaps its neighbours by less than it reads as sharing. */
    private static final int ROW_HEIGHT = 14;

    /** The most rows any host draws, however much room it has. Past this the footer counts the rest. */
    private static final int VISIBLE_ROWS = 6;

    /** The header line: how many matched, and how to leave. */
    private static final int HEADER_HEIGHT = 11;

    /** The footer line, present only when the list was cut. */
    private static final int FOOTER_HEIGHT = 10;

    /** The well's own border. */
    private static final int PADDING = 2;

    /**
     * Frames of a {@code null} item list before the query is repeated.
     *
     * <p>The server drops a query that arrives inside its rate limit without answering (see {@code
     * AbstractNetworkMenu#handle}), which is correct — the client asked twice in a second, so an answer is
     * already on its way — but it means a picker whose one request lost that race would sit empty for ever.
     * Twenty frames is the same cooldown from the other side of it.
     */
    private static final int RETRY_FRAMES = 20;

    /** Three asks and then silence, so a picker cannot make the server sum the index on a loop. */
    private static final int MAX_RETRIES = 3;

    private final AbstractNetworkMenu menu;
    private final Font font;

    /**
     * What a clicked row does.
     *
     * <p>A consumer of the resource rather than of a typed string, for the same reason {@link ItemDropTarget}
     * takes one: the Hub's filter list, its reserve table and a node's whitelist each do something different
     * with "this item", and round-tripping through the entry box's text would put a registry id through a parser
     * that the click had already got the answer past.
     */
    private final Consumer<ItemResource> accept;

    /**
     * How many rows this host has room for, worked out once from the pixels it can give up.
     *
     * <p>Per host rather than a constant, because the three screens anchor the dropdown at three different
     * heights and the shortest of them — a node's, whose entry box sits sixteen pixels above its list — has room
     * for five rows before it would hang over the player's own inventory. Drawing six there and letting the last
     * one overlap the hotbar would be a row you can see and cannot click.
     */
    private final int rowLimit;

    private boolean open;

    /** What the host's entry box currently holds, which is what the list is filtered by. */
    private String query = "";

    private int framesWithoutAnswer;
    private int retries;

    /**
     * @param maxHeight how many pixels the host can give the dropdown before it would cover something the
     *                  player needs — its own inventory, usually. The row count follows from it.
     */
    NetworkItemPicker(AbstractNetworkMenu menu, Font font, Consumer<ItemResource> accept, int maxHeight) {
        this.menu = menu;
        this.font = font;
        this.accept = accept;
        // The footer is counted whether or not it will be drawn: a list that grows a "+ 3 more" line as you
        // delete a character would push its own last row out of the space it was measured for.
        int forRows = maxHeight - PADDING * 2 - HEADER_HEIGHT - FOOTER_HEIGHT;
        this.rowLimit = Math.clamp(forRows / ROW_HEIGHT, 1, VISIBLE_ROWS);
    }

    boolean isOpen() {
        return this.open;
    }

    /** Opens it, and asks. Asking on open rather than on construction is what keeps a closed picker free. */
    void open() {
        this.open = true;
        this.framesWithoutAnswer = 0;
        this.retries = 0;
        this.ask();
    }

    void close() {
        this.open = false;
    }

    void toggle() {
        if (this.open) {
            this.close();
        } else {
            this.open();
        }
    }

    /**
     * The query the list is filtered by — the host's own entry box, passed through on every keystroke.
     *
     * <p>Filtering happens on the client against the list already in hand, so typing costs nothing and the
     * server is asked once per opening rather than once per letter (§10).
     */
    void setQuery(String query) {
        this.query = query;
    }

    /** Esc closes the picker rather than the screen, which is the only key it wants. */
    boolean keyPressed(int key) {
        if (this.open && key == GLFW.GLFW_KEY_ESCAPE) {
            this.close();
            return true;
        }
        return false;
    }

    /** How tall the dropdown is right now, so a host can keep it inside its panel. */
    int height() {
        if (!this.open) {
            return 0;
        }
        List<NetworkItemEntry> hits = this.hits();
        int rows = Math.min(this.rowLimit, hits.size());
        return PADDING * 2 + HEADER_HEIGHT + rows * ROW_HEIGHT + (hits.size() > rows ? FOOTER_HEIGHT : 0);
    }

    /**
     * Draws the dropdown with its top-left at {@code x, y}, in screen coordinates.
     *
     * <p>Screen coordinates rather than panel-relative ones because the three hosts anchor it to three different
     * boxes, and every one of them already knows where its own box is.
     */
    void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int x, int y, int width) {
        if (!this.open) {
            return;
        }
        List<NetworkItemEntry> hits = this.hits();
        int height = this.height();
        VSPanel.inset(graphics, x, y, width, height);

        int rowsX = x + PADDING;
        int rowsWidth = width - PADDING * 2;
        graphics.text(this.font, this.headline(hits.size()), rowsX, y + PADDING + 1, VSPanel.LABEL, false);
        Component hint = Component.translatable("gui.vstorage.picker.hint");
        graphics.text(
                this.font,
                hint,
                x + width - PADDING - this.font.width(hint),
                y + PADDING + 1,
                VSPanel.TEXT_DIM,
                false);

        int rows = Math.min(this.rowLimit, hits.size());
        int top = y + PADDING + HEADER_HEIGHT;
        for (int i = 0; i < rows; i++) {
            NetworkItemEntry entry = hits.get(i);
            int rowY = top + i * ROW_HEIGHT;
            boolean hovered = mouseX >= rowsX
                    && mouseX < rowsX + rowsWidth
                    && mouseY >= rowY
                    && mouseY < rowY + ROW_HEIGHT;
            VSPanel.row(graphics, rowsX, rowY, rowsWidth, ROW_HEIGHT, i % 2 == 1, hovered, false);

            ItemStack stack = entry.resource().toStack(1);
            graphics.item(stack, rowsX + 1, rowY - 1);

            // The count is drawn first and the name is clipped to what is left, so a long name loses its tail
            // rather than running under the number it is being compared against.
            String count = VSPanel.shortCount(entry.count());
            int countWidth = this.font.width(count);
            graphics.text(
                    this.font,
                    Component.literal(count),
                    rowsX + rowsWidth - countWidth - 2,
                    rowY + 3,
                    VSPanel.TEXT,
                    false);

            // §3.3 — an offline slice is named on the row rather than in a tooltip. "The network holds 9 042 of
            // these and cannot reach 4 096 of them" is the whole reason a picker's count can look wrong, so it
            // is the one thing worth the width.
            int nameRight = rowsX + rowsWidth - countWidth - 6;
            if (entry.offline() > 0) {
                Component offline = Component.translatable(
                        "gui.vstorage.picker.offline", VSPanel.shortCount(entry.offline()));
                int offlineWidth = this.font.width(offline);
                graphics.text(this.font, offline, nameRight - offlineWidth, rowY + 3, VSPanel.WARN, false);
                nameRight -= offlineWidth + 4;
            }
            graphics.text(
                    this.font,
                    VSPanel.clip(this.font, entry.resource().getHoverName(), nameRight - (rowsX + 20)),
                    rowsX + 20,
                    rowY + 3,
                    VSPanel.TEXT,
                    false);
        }

        if (hits.size() > rows) {
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.picker.more", hits.size() - rows),
                    rowsX,
                    top + rows * ROW_HEIGHT + 1,
                    VSPanel.TEXT_DIM,
                    false);
        }
    }

    /**
     * Answers a click, or says it was not one of ours.
     *
     * <p>A click anywhere inside the dropdown is consumed even when it lands between rows: the list underneath
     * is the thing being edited, and a stray click falling through to it would delete a filter entry the player
     * was reaching past.
     */
    boolean click(double mouseX, double mouseY, int x, int y, int width) {
        if (!this.open) {
            return false;
        }
        int height = this.height();
        if (mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height) {
            return false;
        }

        List<NetworkItemEntry> hits = this.hits();
        int rows = Math.min(this.rowLimit, hits.size());
        int top = y + PADDING + HEADER_HEIGHT;
        int index = (int) ((mouseY - top) / ROW_HEIGHT);
        if (mouseY >= top && index >= 0 && index < rows) {
            this.accept.accept(hits.get(index).resource());
            // Left open on purpose. Filters are written a few items at a time, and a dropdown that shut after
            // every pick would make adding four items four openings of the same list.
        }
        return true;
    }

    /** The rows to draw: what the network holds, filtered by the host's box. */
    private List<NetworkItemEntry> hits() {
        List<NetworkItemEntry> entries = this.menu.networkItems();
        if (entries == null) {
            this.awaitAnswer();
            return List.of();
        }
        this.framesWithoutAnswer = 0;
        return TerminalView.matching(entries, this.query);
    }

    /**
     * The line above the rows: a count when there are any, and a reason when there are not.
     *
     * <p>Three distinct empty states, because they send a player to three different places: no answer yet is a
     * wait, a network that is not active is a block to go and look at, and no matches is a query to retype.
     */
    private Component headline(int matched) {
        if (this.menu.networkItems() == null) {
            return Component.translatable("gui.vstorage.picker.waiting");
        }
        if (matched > 0) {
            return Component.translatable("gui.vstorage.picker.count", matched);
        }
        NetworkStatus status = this.menu.networkItemStatus();
        return status == NetworkStatus.ACTIVE
                ? Component.translatable("gui.vstorage.picker.none")
                : Component.translatable("gui.vstorage.picker.offnetwork");
    }

    /** Counts frames with no answer, and asks again a few times before giving up. */
    private void awaitAnswer() {
        if (this.retries >= MAX_RETRIES) {
            return;
        }
        if (++this.framesWithoutAnswer >= RETRY_FRAMES) {
            this.framesWithoutAnswer = 0;
            this.retries++;
            this.ask();
        }
    }

    private void ask() {
        ClientPacketDistributor.sendToServer(new NetworkItemQueryPayload(this.menu.containerId));
    }
}
