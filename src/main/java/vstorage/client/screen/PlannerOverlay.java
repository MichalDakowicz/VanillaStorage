package vstorage.client.screen;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.crafting.PlanNode;
import vstorage.menu.TerminalMenu;
import vstorage.network.payload.CraftPlanPayload;
import vstorage.network.payload.CraftQueryPayload;
import vstorage.network.payload.CraftStartPayload;
import vstorage.network.sync.PlanEntry;

/**
 * The crafting planner, drawn over the terminal (OVERVIEW §4.6).
 *
 * <p>An overlay rather than a screen of its own, and for a concrete reason: a second screen would close the
 * terminal's menu, and with it the item list the planner's chips need in-stock counts from. The reserve
 * confirmation of §5.3 already established the pattern — while it is up, it owns the clicks.
 *
 * <p>§4.6 asks for a "clickable diagram" with colours and alternative chips. This is that as an <b>indented
 * list</b>: boxes and arrows would be four items wide in a 200-pixel panel before they started overlapping,
 * whereas indentation carries the same structure and scrolls. The three colours are §4.6's exactly — green in
 * stock, amber to be crafted, red a dead end — and a red row says what is missing and how much.
 *
 * <p><b>Nothing runs until Craft is pressed, and a reserve needs a second press.</b> Asking is free: every
 * change of amount and every chip click re-asks the server, because a plan is arithmetic and simulating it costs
 * nothing (§4.6).
 */
final class PlannerOverlay {
    private static final int WIDTH = 224;
    private static final int HEIGHT = 152;

    private static final int ROW_HEIGHT = 12;

    /** The list's own well: below the header, above the footer. */
    private static final int LIST_TOP = 24;

    private static final int LIST_BOTTOM_MARGIN = 30;

    private static final int STEP_SMALL = 8;

    private static final int STEP_LARGE = 64;

    /** Control-click, for the last one or two: a plan is often "one more than that". */
    private static final int STEP_ONE = 1;

    /** How long to wait for an answer before saying none came. Three seconds: a plan is arithmetic. */
    private static final int ANSWER_TIMEOUT_TICKS = 60;

    private static final int GREEN = 0xFF7BC46C;
    private static final int AMBER = 0xFFE0A030;
    private static final int RED = 0xFFD05050;

    private final TerminalMenu menu;
    private final Font font;

    /** The item being planned, or empty when the overlay is shut. */
    private ItemResource target = ItemResource.EMPTY;

    private int amount;
    private int scrollRow;

    /**
     * Client ticks since the last question, or {@code -1} once it has been answered.
     *
     * <p>The panel says "Working it out…" while it waits, and the third test round found out the hard way what
     * that looks like when the answer never comes: a screen that appears to be thinking for ever, with the
     * stepper as the only thing that responds. The server now answers on every path, so this should not happen
     * — but "should not" is what was believed last time, and a wait with no end is the one state a
     * request-reply panel must never be able to sit in silently.
     */
    private int waiting = -1;

    /** Whether a reserve-breaking Craft has been pressed once and is waiting for the second press (§5.3). */
    private boolean confirmArmed;

    PlannerOverlay(TerminalMenu menu, Font font) {
        this.menu = menu;
        this.font = font;
    }

    boolean isOpen() {
        return !this.target.isEmpty();
    }

    /**
     * Opens on an item and asks the server about it.
     *
     * <p><b>Starts at one, not at a stack.</b> It used to open on the item's maximum stack size, so asking
     * "can I make a diamond pickaxe" opened a plan for sixty-four of them and every row was red. One is the
     * question the player asked; the stepper is right there for the rest.
     */
    void open(ItemResource resource) {
        this.target = resource;
        this.amount = 1;
        this.scrollRow = 0;
        this.confirmArmed = false;
        this.menu.applyPlan(null);
        this.ask(ItemResource.EMPTY, PlanEntry.NO_RECIPE);
    }

    void close() {
        this.target = ItemResource.EMPTY;
        this.confirmArmed = false;
        this.menu.applyPlan(null);
    }

    /**
     * One client tick, for the wait timer only. Called from the terminal's own tick.
     *
     * <p>Deliberately not a real-time clock: ticks stop when the game is paused, which is the behaviour a
     * "no answer came back" message wants.
     */
    void tick() {
        if (this.waiting >= 0 && this.menu.plan() == null) {
            this.waiting++;
        }
    }

    /** Re-asks, optionally recording a chip click on the way (§4.6). */
    private void ask(ItemResource chooseFor, Identifier chooseRecipe) {
        this.confirmArmed = false;
        this.waiting = 0;
        ClientPacketDistributor.sendToServer(new CraftQueryPayload(
                this.menu.containerId, this.target, this.amount, chooseFor, chooseRecipe));
    }

    // ---------------------------------------------------------------- drawing

    void draw(GuiGraphicsExtractor graphics, int left, int top, int panelWidth) {
        graphics.nextStratum();
        int x = left + (panelWidth - WIDTH) / 2;
        int y = top + 20;

        VSPanel.panel(graphics, x, y, WIDTH, HEIGHT);

        CraftPlanPayload plan = this.menu.plan();
        graphics.text(
                this.font,
                Component.translatable(
                        "gui.vstorage.craft.title", this.amount, this.target.getHoverName()),
                x + 8,
                y + 8,
                VSPanel.LABEL,
                false);

        // The stepper and the close cross, top right. Same coordinates the hit test uses.
        graphics.text(this.font, Component.literal("-"), x + WIDTH - 58, y + 8, VSPanel.LABEL, false);
        graphics.text(this.font, Component.literal("+"), x + WIDTH - 46, y + 8, VSPanel.LABEL, false);
        graphics.text(this.font, Component.literal("x"), x + WIDTH - 16, y + 8, VSPanel.LABEL, false);

        int listTop = y + LIST_TOP;
        int listHeight = HEIGHT - LIST_TOP - LIST_BOTTOM_MARGIN;
        VSPanel.inset(graphics, x + 6, listTop, WIDTH - 12, listHeight);

        if (plan == null) {
            graphics.centeredText(
                    this.font,
                    Component.translatable(
                            this.waiting > ANSWER_TIMEOUT_TICKS
                                    ? "gui.vstorage.craft.no_answer"
                                    : "gui.vstorage.craft.planning"),
                    x + WIDTH / 2,
                    listTop + listHeight / 2 - 4,
                    this.waiting > ANSWER_TIMEOUT_TICKS ? RED : VSPanel.LABEL);
            return;
        }
        this.waiting = -1;

        this.drawRows(graphics, plan, x, listTop, listHeight);
        this.drawFooter(graphics, plan, x, y);
    }

    private void drawRows(
            GuiGraphicsExtractor graphics, CraftPlanPayload plan, int x, int listTop, int listHeight) {
        List<PlanEntry> rows = plan.rows();
        if (rows.isEmpty()) {
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.craft.nowhere"),
                    x + WIDTH / 2,
                    listTop + listHeight / 2 - 4,
                    VSPanel.LABEL);
            return;
        }

        graphics.enableScissor(x + 7, listTop + 1, x + WIDTH - 7, listTop + listHeight - 1);
        int visible = listHeight / ROW_HEIGHT;
        for (int slot = 0; slot < visible; slot++) {
            int index = this.scrollRow + slot;
            if (index >= rows.size()) {
                break;
            }
            PlanEntry row = rows.get(index);
            int rowY = listTop + 2 + slot * ROW_HEIGHT;
            int indent = x + 9 + row.depth() * 6;

            ItemStack icon = row.resource().toStack(1);
            graphics.item(icon, indent, rowY - 1);

            graphics.text(
                    this.font,
                    this.describe(row),
                    indent + 18,
                    rowY + 1,
                    colourOf(row.status()),
                    false);

            this.drawChips(graphics, row, x, rowY);
        }
        graphics.disableScissor();
    }

    /**
     * One row's line of text.
     *
     * <p>Amounts rather than adjectives: "12 (8 stored, 4 to craft)" is what a player checking a plan wants to
     * read, and a red row says the number it is short by because that number is the whole reason it is red.
     */
    private Component describe(PlanEntry row) {
        if (row.status() == PlanNode.Status.MISSING) {
            return Component.translatable(
                    "gui.vstorage.craft.row.missing", row.needed(), row.shortfall());
        }
        if (row.status() == PlanNode.Status.IN_STOCK) {
            return Component.translatable("gui.vstorage.craft.row.stock", row.needed());
        }
        return row.fromStock() > 0
                ? Component.translatable(
                        "gui.vstorage.craft.row.mixed", row.needed(), row.fromStock(), row.toCraft())
                : Component.translatable("gui.vstorage.craft.row.craft", row.toCraft());
    }

    /**
     * §4.6's alternative chips, at the right-hand end of their row.
     *
     * <p>The chosen one is boxed. The in-stock count under each is read from the terminal's own item list rather
     * than sent with the plan — the client already has it, and a number the server sends twice is a number that
     * can disagree with itself.
     */
    private void drawChips(GuiGraphicsExtractor graphics, PlanEntry row, int x, int rowY) {
        List<PlanEntry.Chip> chips = row.chips();
        if (chips.isEmpty()) {
            return;
        }

        int chipX = x + WIDTH - 12 - chips.size() * 12;
        for (PlanEntry.Chip chip : chips) {
            boolean chosen = chip.recipe().equals(row.recipe());
            if (chosen) {
                graphics.fill(chipX - 1, rowY - 2, chipX + 11, rowY + 10, 0x60FFFFFF);
            }
            ItemStack label = chip.label().toStack(1);
            graphics.item(label, chipX, rowY - 1);
            long held = this.menu.clientCountOf(chip.label());
            if (held <= 0) {
                // Nothing of it on the network: the chip is still clickable, but it should not look ready.
                graphics.fill(chipX, rowY - 1, chipX + 16, rowY + 15, 0x66000000);
            }
            chipX += 12;
        }
    }

    private void drawFooter(GuiGraphicsExtractor graphics, CraftPlanPayload plan, int x, int y) {
        int footerY = y + HEIGHT - 22;

        Component summary;
        if (plan.isTruncated()) {
            summary = Component.translatable("gui.vstorage.craft.too_complex");
        } else if (plan.isComplete()) {
            summary = Component.translatable(
                    "gui.vstorage.craft.summary", plan.crafts(), seconds(plan.crafts() * plan.stepTicks()));
        } else {
            summary = Component.translatable("gui.vstorage.craft.short");
        }
        graphics.text(this.font, summary, x + 8, footerY + 5, VSPanel.LABEL, false);

        boolean runnable = plan.isComplete();
        Component label;
        if (!runnable) {
            label = Component.translatable("gui.vstorage.craft.button");
        } else if (plan.needsReserveConfirmation()) {
            label = Component.translatable(
                    this.confirmArmed ? "gui.vstorage.craft.confirm" : "gui.vstorage.craft.reserve",
                    plan.reserveDip());
        } else {
            label = Component.translatable("gui.vstorage.craft.button");
        }

        int buttonX = x + WIDTH - 78;
        VSPanel.inset(graphics, buttonX, footerY, 70, 16);
        graphics.centeredText(
                this.font,
                label,
                buttonX + 35,
                footerY + 5,
                runnable ? (this.confirmArmed ? AMBER : VSPanel.TEXT) : VSPanel.TEXT_DIM);
    }

    /** How much one press of the stepper moves the amount by. */
    private static int stepSize() {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        if (minecraft.hasControlDown()) {
            return STEP_ONE;
        }
        return minecraft.hasShiftDown() ? STEP_LARGE : STEP_SMALL;
    }

    /** Whole seconds, formatted here rather than in a translation: §13 notes that {@code %.1f} does not work. */
    private static String seconds(int ticks) {
        return String.format(java.util.Locale.ROOT, "%.1f", ticks / 20.0F);
    }

    private static int colourOf(PlanNode.Status status) {
        return switch (status) {
            case IN_STOCK -> GREEN;
            case CRAFTED -> AMBER;
            case MISSING -> RED;
        };
    }

    // ------------------------------------------------------------------ input

    /** Every click while the overlay is up belongs to it. Returns true when it was consumed meaningfully. */
    boolean click(double mouseX, double mouseY, int left, int top, int panelWidth) {
        int x = left + (panelWidth - WIDTH) / 2;
        int y = top + 20;
        int localX = (int) mouseX - x;
        int localY = (int) mouseY - y;

        if (localX < 0 || localY < 0 || localX >= WIDTH || localY >= HEIGHT) {
            // Outside cancels, exactly as the reserve dialog does: a plan is a question, and clicking away
            // from a question is a fair way to withdraw it.
            this.close();
            return true;
        }

        if (localY < LIST_TOP) {
            return this.clickHeader(localX);
        }

        int listHeight = HEIGHT - LIST_TOP - LIST_BOTTOM_MARGIN;
        if (localY < LIST_TOP + listHeight) {
            return this.clickRow(localX, localY - LIST_TOP);
        }

        int footerY = HEIGHT - 22;
        if (localY >= footerY && localY < footerY + 16 && localX >= WIDTH - 78) {
            this.pressCraft();
        }
        return true;
    }

    private boolean clickHeader(int localX) {
        if (localX >= WIDTH - 20) {
            this.close();
            return true;
        }
        // Eight a click, sixty-four with shift, one with control: a plan is usually adjusted by a few,
        // occasionally by stacks, and — starting from one — sometimes by exactly one.
        int step = stepSize();
        if (localX >= WIDTH - 60 && localX < WIDTH - 48) {
            this.amount = Math.max(1, this.amount - step);
            this.ask(ItemResource.EMPTY, PlanEntry.NO_RECIPE);
        } else if (localX >= WIDTH - 48 && localX < WIDTH - 36) {
            this.amount = Math.min(9999, this.amount + step);
            this.ask(ItemResource.EMPTY, PlanEntry.NO_RECIPE);
        }
        return true;
    }

    /** A click on a row: only the chips do anything, and clicking the chosen one clears the preference. */
    private boolean clickRow(int localX, int listY) {
        CraftPlanPayload plan = this.menu.plan();
        if (plan == null) {
            return true;
        }

        int index = this.scrollRow + (listY - 2) / ROW_HEIGHT;
        if (index < 0 || index >= plan.rows().size()) {
            return true;
        }

        PlanEntry row = plan.rows().get(index);
        List<PlanEntry.Chip> chips = row.chips();
        if (chips.isEmpty()) {
            return true;
        }

        int chipsLeft = WIDTH - 12 - chips.size() * 12;
        if (localX < chipsLeft) {
            return true;
        }
        int chipIndex = (localX - chipsLeft) / 12;
        if (chipIndex >= 0 && chipIndex < chips.size()) {
            this.ask(row.resource(), chips.get(chipIndex).recipe());
        }
        return true;
    }

    /**
     * Craft, or arm the reserve confirmation.
     *
     * <p>§5.3 is explicit that a player may always break a reserve and never by accident, so a plan that dips
     * into one takes two presses: the first turns the button into the confirmation, the second sends it.
     */
    private void pressCraft() {
        CraftPlanPayload plan = this.menu.plan();
        if (plan == null || !plan.isComplete()) {
            return;
        }
        if (plan.needsReserveConfirmation() && !this.confirmArmed) {
            this.confirmArmed = true;
            return;
        }

        ClientPacketDistributor.sendToServer(new CraftStartPayload(
                this.menu.containerId, this.target, this.amount, plan.needsReserveConfirmation()));
        this.close();
    }

    boolean scroll(double scrollY) {
        CraftPlanPayload plan = this.menu.plan();
        if (plan == null) {
            return true;
        }
        int visible = (HEIGHT - LIST_TOP - LIST_BOTTOM_MARGIN) / ROW_HEIGHT;
        int max = Math.max(0, plan.rows().size() - visible);
        this.scrollRow = Math.clamp(this.scrollRow - (int) Math.signum(scrollY), 0, max);
        return true;
    }

    /** The item under the mouse, for JEI and for tooltips. Null when the mouse is not over a row's icon. */
    @Nullable ItemResource hovered(double mouseX, double mouseY, int left, int top, int panelWidth) {
        CraftPlanPayload plan = this.menu.plan();
        if (plan == null) {
            return null;
        }
        int x = left + (panelWidth - WIDTH) / 2;
        int y = top + 20;
        int localY = (int) mouseY - y - LIST_TOP;
        int listHeight = HEIGHT - LIST_TOP - LIST_BOTTOM_MARGIN;
        if (localY < 0 || localY >= listHeight) {
            return null;
        }

        int index = this.scrollRow + (localY - 2) / ROW_HEIGHT;
        if (index < 0 || index >= plan.rows().size()) {
            return null;
        }
        PlanEntry row = plan.rows().get(index);
        int indent = x + 9 + row.depth() * 6;
        return mouseX >= indent && mouseX < indent + 16 ? row.resource() : null;
    }
}
