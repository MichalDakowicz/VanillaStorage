package vstorage.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import vstorage.block.NetworkNodeBlock;
import vstorage.cosmetic.FaceMask;
import vstorage.cosmetic.TrimColor;
import vstorage.network.PaintView;
import vstorage.network.payload.PaintActionPayload;

/**
 * Which of a block's six faces wear their role overlay (OVERVIEW §8.3).
 *
 * <p><b>The one page of the round-5 lab that was a screen the mod did not have.</b> §8.3 has described this
 * since it was written and it shipped as a gesture instead — an empty hand plus a click toggled the face you
 * clicked — because a gesture needed no screen and clicking the face you mean is fewer steps than finding it in
 * a list of six. What the gesture could never do is the two things this is for: show all six at once, and paint
 * more than one block.
 *
 * <p><b>A net of the cube, not a list of six rows.</b> Six named rows are six things to read; a net is one
 * glance. The back face is the one a net cannot show, so it gets a cell of its own under the net rather than
 * being hidden behind a rotation the player has to work out.
 *
 * <p><b>No menu, and therefore no slots.</b> Every edit is a {@link PaintActionPayload} re-checked against the
 * block and the player's reach, which is the seam that replaces the container-id check every other screen in the
 * mod uses — see that payload for why it is the same seam rather than a weaker one.
 *
 * <p><b>The mask on screen is the world's, not the screen's.</b> A toggle is applied locally and sent, and every
 * frame the screen adopts whatever the world says if that has changed underneath it — which is how a copy, an
 * undo or another player's brush shows up here without a refresh button.
 */
public class FaceScreen extends Screen {
    private static final int WIDTH = 248;

    /** One cell of the net. Wide enough for "North", which is the longest of the six labels. */
    private static final int CELL_WIDTH = 34;

    private static final int CELL_HEIGHT = 18;

    private static final int CELL_GAP = 2;

    /** The net's own left edge, and the left column's. */
    private static final int LEFT_MARGIN = 10;

    private static final int NET_WIDTH = 3 * CELL_WIDTH + 2 * CELL_GAP;

    /** The right-hand column: the three copy scopes and the undo. */
    private static final int RIGHT_LEFT = LEFT_MARGIN + NET_WIDTH + 10;

    private static final int RIGHT_WIDTH = WIDTH - RIGHT_LEFT - LEFT_MARGIN;

    /** The first row of both columns. */
    private static final int ROW_TOP = 38;

    private static final int ROW_STEP = CELL_HEIGHT + CELL_GAP;

    /** The back face, below the net with a gap that says it is not part of it. */
    private static final int BACK_TOP = ROW_TOP + 3 * ROW_STEP + 4;

    private static final int SUMMARY_TOP = BACK_TOP + CELL_HEIGHT + 6;

    private static final int BUTTONS_TOP = SUMMARY_TOP + 34;

    private static final int HEIGHT = BUTTONS_TOP + 20 + 10;

    /**
     * Where each face's cell sits in the net, as (column, row) with the back face at row 3.
     *
     * <p>Indexed by {@code Direction.get3DDataValue()} — the same number {@link FaceMask} stores bits under, so
     * there is no second ordering to keep in step. Down, up, north, south, west, east.
     */
    private static final int[][] NET_CELLS = {
        {1, 1}, // down — under the front
        {1, -1}, // up — above the front
        {1, 0}, // north — the middle of the net
        {1, 3}, // south — the back, on its own row
        {0, 0}, // west
        {2, 0}, // east
    };

    private final BlockPos pos;
    private final BlockState state;

    private int left;
    private int top;

    /** What the screen believes is showing. Adopted from the world whenever the world disagrees. */
    private int mask;

    /** The last value this screen sent, so a change made elsewhere is distinguishable from its own echo. */
    private int sentMask;

    /** Which cell the mouse is over, decided while drawing so the click test cannot disagree with the picture. */
    private int hovered = -1;

    public FaceScreen(BlockPos pos, BlockState state) {
        super(Component.translatable("gui.vstorage.faces.title", state.getBlock().getName()));
        this.pos = pos;
        this.state = state;
        this.mask = PaintView.faceMask(pos.asLong(), state);
        this.sentMask = this.mask;
    }

    @Override
    protected void init() {
        this.left = (this.width - WIDTH) / 2;
        this.top = (this.height - HEIGHT) / 2;

        this.scopeButton(0, "next", PaintActionPayload.Action.COPY_NEXT);
        this.scopeButton(1, "touching", PaintActionPayload.Action.COPY_TOUCHING);
        this.scopeButton(2, "network", PaintActionPayload.Action.COPY_NETWORK);

        Button undo = Button.builder(
                        Component.translatable("gui.vstorage.faces.undo"),
                        ignored -> this.send(PaintActionPayload.Action.UNDO, 0))
                .bounds(this.left + RIGHT_LEFT, this.top + ROW_TOP + 3 * ROW_STEP + 4, RIGHT_WIDTH, CELL_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.faces.undo_tip")))
                .build();
        this.addRenderableWidget(undo);

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.faces.strip"),
                        ignored -> this.send(PaintActionPayload.Action.STRIP, 0))
                .bounds(this.left + LEFT_MARGIN, this.top + BUTTONS_TOP, 110, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.faces.strip_tip")))
                .build());
        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.done"), ignored -> this.onClose())
                .bounds(this.left + WIDTH - LEFT_MARGIN - 70, this.top + BUTTONS_TOP, 70, 20)
                .build());
        this.addRenderableWidget(
                VSPanel.helpButton(this, this.left + WIDTH - 22, this.top + 8, "cosmetics"));
    }

    private void scopeButton(int row, String name, PaintActionPayload.Action action) {
        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.faces.copy_" + name),
                        ignored -> this.send(action, 0))
                .bounds(this.left + RIGHT_LEFT, this.top + ROW_TOP + row * ROW_STEP, RIGHT_WIDTH, CELL_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("gui.vstorage.faces.copy_" + name + "_tip")))
                .build());
    }

    // ---------------------------------------------------------------- the net

    private int cellX(int face) {
        return this.left + LEFT_MARGIN + NET_CELLS[face][0] * (CELL_WIDTH + CELL_GAP);
    }

    private int cellY(int face) {
        int row = NET_CELLS[face][1];
        // The back face is not on the net's own grid, so it does not use the net's row spacing.
        return row == 3 ? this.top + BACK_TOP : this.top + ROW_TOP + (row + 1) * ROW_STEP;
    }

    private int faceAt(double mouseX, double mouseY) {
        for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
            int x = this.cellX(face);
            int y = this.cellY(face);
            if (mouseX >= x && mouseX < x + CELL_WIDTH && mouseY >= y && mouseY < y + CELL_HEIGHT) {
                return face;
            }
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int face = this.faceAt(event.x(), event.y());
        if (face >= 0) {
            this.mask = FaceMask.toggle(this.mask, face);
            this.sentMask = this.mask;
            this.send(PaintActionPayload.Action.SET_MASK, this.mask);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void send(PaintActionPayload.Action action, int mask) {
        ClientPacketDistributor.sendToServer(new PaintActionPayload(this.pos, action, mask));
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        // The world is the truth. A copy, an undo, a strip or somebody else's brush all land here as a change
        // to the paint map, and adopting it is what stops this screen from describing a block it no longer
        // matches. Its own echo is filtered out by sentMask, so a toggle does not flicker on the round trip.
        int world = PaintView.faceMask(this.pos.asLong(), this.state);
        if (world != this.sentMask) {
            this.mask = world;
            this.sentMask = world;
        }

        VSPanel.panel(graphics, this.left, this.top, WIDTH, HEIGHT);
        graphics.text(
                this.font,
                VSPanel.clip(this.font, this.title, WIDTH - 40),
                this.left + LEFT_MARGIN,
                this.top + 10,
                VSPanel.LABEL,
                false);
        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.faces.net"),
                this.left + LEFT_MARGIN,
                this.top + 26,
                NET_WIDTH);
        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.faces.copy"),
                this.left + RIGHT_LEFT,
                this.top + 26,
                RIGHT_WIDTH);

        this.hovered = this.faceAt(mouseX, mouseY);
        for (int face = 0; face < FaceMask.FACE_COUNT; face++) {
            VSPanel.toggleTile(
                    graphics,
                    this.font,
                    Component.translatable(faceKey(face)),
                    this.cellX(face),
                    this.cellY(face),
                    CELL_WIDTH,
                    CELL_HEIGHT,
                    FaceMask.shows(this.mask, face),
                    this.hovered == face);
        }

        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.faces.count", FaceMask.count(this.mask)),
                this.left + LEFT_MARGIN,
                this.top + SUMMARY_TOP,
                VSPanel.LABEL,
                false);
        graphics.text(
                this.font,
                VSPanel.clip(this.font, this.wearing(), WIDTH - LEFT_MARGIN * 2),
                this.left + LEFT_MARGIN,
                this.top + SUMMARY_TOP + 11,
                VSPanel.TEXT_DIM,
                false);
        graphics.text(
                this.font,
                VSPanel.clip(
                        this.font,
                        Component.translatable("gui.vstorage.faces.explain"),
                        WIDTH - LEFT_MARGIN * 2),
                this.left + LEFT_MARGIN,
                this.top + SUMMARY_TOP + 22,
                VSPanel.TEXT_DIM,
                false);

        super.extractRenderState(graphics, mouseX, mouseY, partial);
    }

    /** "Facade: Oak Planks · Dye: none", which is the rest of §8 that this screen does not edit. */
    private Component wearing() {
        BlockState facade = PaintView.facade(this.pos.asLong());
        Component donor = facade == null
                ? Component.translatable("gui.vstorage.faces.none")
                : facade.getBlock().getName();
        TrimColor colour = this.state.hasProperty(NetworkNodeBlock.COLOR)
                ? this.state.getValue(NetworkNodeBlock.COLOR)
                : TrimColor.NONE;
        // Vanilla's own colour names ("color.minecraft.light_blue"), which every language already has and
        // which are the words the rest of the game uses for a dye. Sixteen keys of ours would be sixteen keys
        // to translate for no gain.
        Component dye = colour == TrimColor.NONE
                ? Component.translatable("gui.vstorage.faces.none")
                : Component.translatable("color.minecraft." + colour.getSerializedName());
        return Component.translatable("gui.vstorage.faces.wearing", donor, dye);
    }

    /** The label for a face index, which is a world direction because the mask is in world space. */
    private static String faceKey(int face) {
        return "gui.vstorage.faces.face."
                + Direction.from3DDataValue(face).getSerializedName();
    }

    /**
     * Whether this position is still worth having a screen open on.
     *
     * <p>Checked from {@link #tick} rather than trusted: a screen open on a block somebody else has just broken
     * would keep sending edits for a position that is no longer ours, and the server would keep dropping them
     * silently. Closing is the honest version of that.
     */
    @Override
    public void tick() {
        if (this.minecraft == null
                || this.minecraft.level == null
                || !(this.minecraft.level.getBlockState(this.pos).getBlock() instanceof NetworkNodeBlock)) {
            this.onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
