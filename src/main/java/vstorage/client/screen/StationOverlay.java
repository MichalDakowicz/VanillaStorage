package vstorage.client.screen;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import vstorage.menu.TerminalMenu;
import vstorage.network.payload.StationActionPayload;
import vstorage.network.sync.StationEntry;

/**
 * The Workstations view: every Tool Link on the network, and a click opens one (OVERVIEW §4.10).
 *
 * <p>The list replaces only the item grid. Player slots remain visible and clickable while it is open.
 *
 * <p><b>The list is asked for, never pushed.</b> Building it reads the world around each Tool Link, so it happens
 * when the view opens and not on a tick (§10). While the answer is in flight the panel says so rather than
 * drawing an empty list, because "no workstations" and "no answer yet" are different things and one of them is
 * a lie.
 *
 * <p>Rows that cannot be opened are still rows: a Tool Link that adopted nothing, and a station whose chunk is
 * not loaded, each say which they are. §4.10 asks for the second one by name, and the first is the mistake the
 * block invites — one block too far from the furnace looks exactly like a working link.
 */
final class StationOverlay {
    private static final int ROW_HEIGHT = 20;

    /** The list's own well: below the header, above the bottom margin. */
    private static final int LIST_TOP = 22;

    private static final int LIST_BOTTOM_MARGIN = 8;

    /** How long to wait for an answer before saying none came. Three seconds, as the planner does. */
    private static final int ANSWER_TIMEOUT_TICKS = 60;

    private static final int RED = 0xFFD05050;

    private final TerminalMenu menu;
    private final Font font;

    private int width() {
        return this.menu.gridColumns() * TerminalMenu.CELL;
    }

    private int height() {
        return this.menu.gridRows() * TerminalMenu.CELL;
    }

    private int left(int screenLeft) {
        return screenLeft + TerminalMenu.GRID_LEFT;
    }

    private int top(int screenTop) {
        return screenTop + TerminalMenu.GRID_TOP;
    }

    boolean contains(double mouseX, double mouseY, int screenLeft, int screenTop) {
        int x = this.left(screenLeft);
        int y = this.top(screenTop);
        return mouseX >= x && mouseX < x + this.width() && mouseY >= y && mouseY < y + this.height();
    }

    private boolean open;
    private int scrollRow;

    /** Ticks since the request went out, or −1 when an answer has landed. */
    private int waiting = -1;

    StationOverlay(TerminalMenu menu, Font font) {
        this.menu = menu;
        this.font = font;
    }

    boolean isOpen() {
        return this.open;
    }

    /**
     * Opens the view and asks for the list.
     *
     * <p>Asks every time rather than reusing the last answer: a Tool Link's station is a fact about the world,
     * and the world is exactly what has been happening while the screen was shut.
     */
    void open() {
        this.open = true;
        this.scrollRow = 0;
        this.waiting = 0;
        this.menu.applyStations(List.of());
        ClientPacketDistributor.sendToServer(
                new StationActionPayload(this.menu.containerId, StationActionPayload.Action.LIST, 0L));
    }

    void close() {
        this.open = false;
        this.waiting = -1;
    }

    void tick() {
        if (this.waiting >= 0) {
            List<StationEntry> rows = this.menu.stations();
            if (rows != null && !rows.isEmpty()) {
                this.waiting = -1;
            } else {
                this.waiting++;
            }
        }
    }

    // ---------------------------------------------------------------- drawing

    void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int left, int top) {
        graphics.nextStratum();
        int x = this.left(left);
        int y = this.top(top);
        int width = this.width();
        int height = this.height();

        VSPanel.panel(graphics, x, y, width, height);
        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.stations.title"),
                x + 8,
                y + 8,
                VSPanel.LABEL,
                false);
        graphics.text(this.font, Component.literal("x"), x + width - 16, y + 8, VSPanel.LABEL, false);

        int listTop = y + LIST_TOP;
        int listHeight = height - LIST_TOP - LIST_BOTTOM_MARGIN;
        VSPanel.inset(graphics, x + 6, listTop, width - 12, listHeight);

        List<StationEntry> rows = this.menu.stations();
        if (rows == null || rows.isEmpty()) {
            boolean timedOut = this.waiting > ANSWER_TIMEOUT_TICKS;
            graphics.centeredText(
                    this.font,
                    Component.translatable(
                            timedOut
                                    ? "gui.vstorage.stations.no_answer"
                                    : this.waiting >= 0 ? "gui.vstorage.stations.asking" : "gui.vstorage.stations.none"),
                    x + width / 2,
                    listTop + listHeight / 2 - 4,
                    timedOut ? RED : VSPanel.LABEL);
            return;
        }

        graphics.enableScissor(x + 7, listTop + 1, x + width - 7, listTop + listHeight - 1);
        int visible = Math.max(1, listHeight / ROW_HEIGHT);
        for (int slot = 0; slot < visible; slot++) {
            int index = this.scrollRow + slot;
            if (index >= rows.size()) {
                break;
            }
            int rowY = listTop + 2 + slot * ROW_HEIGHT;
            // Stripe and hover, the same three states every list in the mod draws. The hover matters on this one
            // in particular: every row is clickable and opens a station somewhere else in the world, and until
            // now nothing said which row the cursor was about to open.
            VSPanel.row(
                    graphics,
                    x + 7,
                    rowY - 1,
                    width - 14,
                    ROW_HEIGHT,
                    (index & 1) == 1,
                    this.rowAt(mouseX, mouseY, left, top) == index,
                    false);
            this.drawRow(graphics, rows.get(index), x, rowY, width);
        }
        graphics.disableScissor();

        VSPanel.scrollbar(
                graphics,
                x + width - 7 - VSPanel.SCROLLBAR_WIDTH,
                listTop + 1,
                listHeight - 2,
                rows.size(),
                visible,
                this.scrollRow);
    }

    /**
     * One row: the station's own item, its name, and where it is.
     *
     * <p>The name comes from the icon rather than from the wire (see {@link StationEntry}), so a modded
     * workstation is named by the mod that added it with nothing asked of us. A row with no station has no icon
     * to name, so it says what to do about it instead.
     */
    private void drawRow(GuiGraphicsExtractor graphics, StationEntry row, int x, int rowY, int width) {
        if (row.linked() && !row.icon().isEmpty()) {
            graphics.item(row.icon().toStack(1), x + 10, rowY);
        }

        BlockPos at = BlockPos.of(row.linked() ? row.stationPos() : row.linkPos());
        Component label;
        int colour;
        if (!row.linked()) {
            label = Component.translatable("gui.vstorage.stations.empty_link");
            colour = VSPanel.LABEL;
        } else if (!row.loaded()) {
            label = Component.translatable("gui.vstorage.stations.offline", row.icon().toStack(1).getHoverName());
            colour = VSPanel.LABEL;
        } else if (!withinReach(row, this.menu)) {
            // The client knows where it is standing, so the row that cannot be opened says so before it is
            // clicked rather than after. The server refuses the same case, and has to: this is a label, not
            // a permission.
            label = Component.translatable("gui.vstorage.stations.too_far", row.icon().toStack(1).getHoverName());
            colour = VSPanel.LABEL;
        } else {
            label = row.icon().toStack(1).getHoverName();
            colour = VSPanel.TEXT;
        }

        // Clipped, because a modded workstation's name can be long and the row's right-hand end is now a
        // scrollbar gutter rather than empty panel.
        int textWidth = width - 40 - VSPanel.SCROLLBAR_WIDTH;
        graphics.text(this.font, VSPanel.clip(this.font, label, textWidth), x + 30, rowY + 1, colour, false);
        graphics.text(
                this.font,
                Component.literal(at.getX() + ", " + at.getY() + ", " + at.getZ()),
                x + 30,
                rowY + 11,
                VSPanel.TEXT_DIM,
                false);
    }

    /**
     * The row under the mouse, or −1.
     *
     * <p>One hit test, used by both the hover highlight and the click. They were the same three lines of
     * arithmetic written once; sharing it is what stops the highlight and the click ever pointing at different
     * rows, which on a list whose rows open a screen somewhere else in the world would be the worst kind of
     * disagreement.
     */
    private int rowAt(double mouseX, double mouseY, int left, int top) {
        int x = this.left(left);
        int y = this.top(top);
        int localX = (int) mouseX - x;
        int localY = (int) mouseY - y;
        int listHeight = this.height() - LIST_TOP - LIST_BOTTOM_MARGIN;
        if (localX < 7 || localX >= this.width() - 7 || localY < LIST_TOP || localY >= LIST_TOP + listHeight) {
            return -1;
        }
        return this.scrollRow + (localY - LIST_TOP - 2) / ROW_HEIGHT;
    }

    // ------------------------------------------------------------------ input

    /** Grid clicks belong to this view; player inventory clicks remain vanilla's. */
    boolean click(double mouseX, double mouseY, int left, int top) {
        int x = this.left(left);
        int y = this.top(top);
        int localX = (int) mouseX - x;
        int localY = (int) mouseY - y;

        if (localX < 0 || localY < 0 || localX >= this.width() || localY >= this.height()) {
            return false;
        }
        if (localY < LIST_TOP) {
            if (localX >= this.width() - 20) {
                this.close();
            }
            return true;
        }

        int listHeight = this.height() - LIST_TOP - LIST_BOTTOM_MARGIN;
        if (localY >= LIST_TOP + listHeight) {
            return true;
        }

        List<StationEntry> rows = this.menu.stations();
        if (rows == null) {
            return true;
        }
        int index = this.rowAt(mouseX, mouseY, left, top);
        if (index < 0 || index >= rows.size()) {
            return true;
        }

        StationEntry row = rows.get(index);
        if (!row.linked() || !row.loaded() || !withinReach(row, this.menu)) {
            // Nothing to open, and nothing to say that the row is not already saying.
            return true;
        }

        // The server re-checks that this station really is on this network before it opens anything, so this is
        // a request rather than a decision. The overlay closes either way: what happens next is a new screen.
        vstorage.client.StationPanelView.beginStationPage();
        ClientPacketDistributor.sendToServer(new StationActionPayload(
                this.menu.containerId, StationActionPayload.Action.OPEN, row.stationPos()));
        this.close();
        return true;
    }

    /**
     * Whether the player is close enough for the station's own menu to stay open (§4.10).
     *
     * <p>Deliberately the same arithmetic the server's grant does, because the two answers being different is
     * the one way this could be worse than saying nothing: a row that reads as openable and refuses on click.
     * See {@code StationSession} for why the ceiling exists at all.
     */
    static boolean withinReach(StationEntry row, TerminalMenu menu) {
        if (menu.hasWorkArea() && !row.icon().isEmpty()
                && "minecraft".equals(net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .getKey(row.icon().toStack(1).getItem()).getNamespace())) {
            return true;
        }
        net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null) {
            return true;
        }
        BlockPos station = BlockPos.of(row.stationPos());
        double distance = Math.sqrt(new net.minecraft.world.phys.AABB(station)
                .distanceToSqr(player.getEyePosition()));
        return distance + 3.0 <= vstorage.station.StationSession.MAX_REACH;
    }

    boolean scroll(double scrollY) {
        List<StationEntry> rows = this.menu.stations();
        if (rows == null) {
            return true;
        }
        int listHeight = this.height() - LIST_TOP - LIST_BOTTOM_MARGIN;
        int visible = Math.max(1, listHeight / ROW_HEIGHT);
        int maximum = Math.max(0, rows.size() - visible);
        this.scrollRow = Math.clamp(this.scrollRow - (int) Math.signum(scrollY), 0, maximum);
        return true;
    }
}
