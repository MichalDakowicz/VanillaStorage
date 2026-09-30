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
public final class PlannerOverlay {
    private static final int WIDTH = 224;
    private static final int HEIGHT = 152;

    private static final int ROW_HEIGHT = 12;

    /** The list's own well: below the header, above the footer. */
    private static final int LIST_TOP = 24;

    private static final int LIST_BOTTOM_MARGIN = 30;

    /**
     * The header's right-hand controls, as one place both {@link #draw} and {@link #clickHeader} read.
     *
     * <p>They used to be literal offsets written out twice, which is how a stepper ends up drawn a few pixels
     * from where it can be clicked. All of them are measured from the right edge of the panel.
     */
    private static final int CLOSE_X = WIDTH - 20;

    private static final int PLUS_X = WIDTH - 38;

    private static final int FIELD_X = WIDTH - 76;

    private static final int FIELD_WIDTH = 36;

    private static final int MINUS_X = WIDTH - 90;

    private static final int BUTTON_WIDTH = 12;

    /**
     * The footer's two buttons, measured from the right edge like the header's controls above.
     *
     * <p>Constants for the same reason the header has them: Craft's left edge used to be the literal
     * {@code WIDTH - 78} written once in {@link #draw} and again in {@link #click}, which is exactly how a
     * button ends up drawn a few pixels from where it can be pressed.
     */
    private static final int CRAFT_WIDTH = 70;

    private static final int CRAFT_X = WIDTH - 78;

    /** Cancel sits left of Craft, with a gap, and appears only when there is something to cancel. */
    private static final int CANCEL_WIDTH = 48;

    private static final int CANCEL_X = CRAFT_X - 4 - CANCEL_WIDTH;

    /** The footer's own band: sixteen pixels, six clear of the bottom edge. */
    private static final int FOOTER_Y = HEIGHT - 22;

    private static final int FOOTER_HEIGHT = 16;

    /** Four digits, so the field cannot express more than the 9,999 the stepper is clamped to. */
    private static final int MAX_DIGITS = 4;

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
     * The amount as it is being typed, which is not always the same as {@link #amount}.
     *
     * <p>They differ for a keystroke's worth of time: a field the player has just emptied still has to draw
     * what they typed rather than snapping back to the last valid number under their caret. {@link #amount} is
     * what the server is asked about, so it is only ever a parsed, clamped value.
     */
    private String amountText = "1";

    /** Whether the amount field has the keyboard. Clicking anywhere else in the panel gives it up. */
    private boolean amountFocused;

    /** Client ticks, for the caret blink only. */
    private int ticks;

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

    public PlannerOverlay(TerminalMenu menu, Font font) {
        this.menu = menu;
        this.font = font;
    }

    public boolean isOpen() {
        return !this.target.isEmpty();
    }

    /**
     * Opens on an item and asks the server about it.
     *
     * <p><b>Starts at one, not at a stack.</b> It used to open on the item's maximum stack size, so asking
     * "can I make a diamond pickaxe" opened a plan for sixty-four of them and every row was red. One is the
     * question the player asked; the stepper is right there for the rest.
     */
    public void open(ItemResource resource) {
        this.open(resource, PlanEntry.NO_RECIPE);
    }

    /** A JEI recipe selection also pins the root recipe, just like an alternative chip click. */
    public void open(ItemResource resource, Identifier recipe) {
        this.target = resource;
        this.setAmount(1);
        this.amountFocused = false;
        this.scrollRow = 0;
        this.confirmArmed = false;
        this.menu.applyPlan(null);
        this.ask(PlanEntry.NO_RECIPE.equals(recipe) ? ItemResource.EMPTY : resource, recipe);
    }

    public void close() {
        this.target = ItemResource.EMPTY;
        this.confirmArmed = false;
        this.amountFocused = false;
        this.menu.applyPlan(null);
    }

    /**
     * One client tick, for the wait timer only. Called from the terminal's own tick.
     *
     * <p>Deliberately not a real-time clock: ticks stop when the game is paused, which is the behaviour a
     * "no answer came back" message wants.
     */
    public void tick() {
        this.ticks++;
        if (this.waiting >= 0 && this.menu.plan() == null) {
            this.waiting++;
        }
    }

    /** Re-asks, optionally recording a chip click on the way (§4.6). */
    private void ask(ItemResource chooseFor, Identifier chooseRecipe) {
        this.ask(chooseFor, chooseRecipe, false);
    }

    /**
     * Re-asks, optionally cancelling this player's running jobs first (§4.6).
     *
     * <p>Cancel goes out as a query rather than as a message of its own because the answer it wants — the same
     * panel with the running count back at zero — is the answer a query already sends. Clearing the plan makes
     * the panel say "Working it out…" for the round trip, which is the honest state: the count on the button is
     * about to change and drawing the old one would be a stale number the player just acted on.
     */
    private void ask(ItemResource chooseFor, Identifier chooseRecipe, boolean cancelJobs) {
        this.confirmArmed = false;
        this.waiting = 0;
        if (cancelJobs) {
            this.menu.applyPlan(null);
        }
        ClientPacketDistributor.sendToServer(new CraftQueryPayload(
                this.menu.containerId, this.target, this.amount, chooseFor, chooseRecipe, cancelJobs));
    }

    // ---------------------------------------------------------------- drawing

    public void draw(GuiGraphicsExtractor graphics, int left, int top, int panelWidth) {
        graphics.nextStratum();
        int x = left + (panelWidth - WIDTH) / 2;
        int y = top + 20;

        VSPanel.panel(graphics, x, y, WIDTH, HEIGHT);

        CraftPlanPayload plan = this.menu.plan();
        // The item's name only. The amount used to be in the title as well as the stepper; now that it is a
        // field you type into, a second copy of it in the header would be the one thing on screen able to
        // disagree with what is under the caret. Truncated to the space before the controls, because there is
        // no scissor up here and a long modded name would otherwise draw straight over the stepper.
        String title =
                Component.translatable("gui.vstorage.craft.title", this.target.getHoverName()).getString();
        graphics.text(
                this.font,
                Component.literal(this.font.plainSubstrByWidth(title, MINUS_X - 14)),
                x + 8,
                y + 8,
                VSPanel.LABEL,
                false);

        // The stepper, the field and the close cross, top right. Every coordinate here comes from the same
        // constants the hit test uses, so the two cannot drift apart.
        graphics.text(this.font, Component.literal("-"), x + MINUS_X + 3, y + 8, VSPanel.LABEL, false);
        this.drawAmountField(graphics, x, y);
        graphics.text(this.font, Component.literal("+"), x + PLUS_X + 3, y + 8, VSPanel.LABEL, false);
        graphics.text(this.font, Component.literal("x"), x + CLOSE_X + 4, y + 8, VSPanel.LABEL, false);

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

    /**
     * The amount, as a field you can type in.
     *
     * <p>Right-aligned, so a number being edited from the right does not walk out from under the caret as it
     * grows. The caret blinks off a tick counter rather than wall-clock time, for the same reason the wait
     * timer does: a paused game should look paused.
     */
    private void drawAmountField(GuiGraphicsExtractor graphics, int x, int y) {
        VSPanel.inset(graphics, x + FIELD_X, y + 4, FIELD_WIDTH, 14);

        int textWidth = this.font.width(this.amountText);
        graphics.text(
                this.font,
                Component.literal(this.amountText),
                x + FIELD_X + FIELD_WIDTH - 5 - textWidth,
                y + 8,
                this.amountFocused ? VSPanel.TEXT : VSPanel.LABEL,
                false);

        if (this.amountFocused && (this.ticks / 6) % 2 == 0) {
            graphics.fill(
                    x + FIELD_X + FIELD_WIDTH - 4,
                    y + 7,
                    x + FIELD_X + FIELD_WIDTH - 3,
                    y + 15,
                    VSPanel.TEXT);
        }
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

            // The alternating stripe every list in the mod has. It earns its place here more than anywhere: a
            // plan is a *tree*, drawn as indented rows of similar length, and without something to track along
            // the eye loses which line it was on halfway across.
            VSPanel.row(
                    graphics,
                    x + 7,
                    rowY - 1,
                    WIDTH - 14,
                    ROW_HEIGHT,
                    (index & 1) == 1,
                    false,
                    false);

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

        VSPanel.scrollbar(
                graphics,
                x + WIDTH - 7 - VSPanel.SCROLLBAR_WIDTH,
                listTop + 1,
                listHeight - 2,
                rows.size(),
                visible,
                this.scrollRow);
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
        int footerY = y + FOOTER_Y;

        // §4.6 — Cancel, drawn only when this player has something running on this network. A button that
        // cancels nothing would be a promise that there is a queue to manage on a network where there is not,
        // which is the same rule the Workstations and Craft buttons follow on the terminal behind this panel.
        boolean cancellable = plan.runningJobs() > 0;
        if (cancellable) {
            int cancelX = x + CANCEL_X;
            VSPanel.inset(graphics, cancelX, footerY, CANCEL_WIDTH, FOOTER_HEIGHT);
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.craft.cancel", plan.runningJobs()),
                    cancelX + CANCEL_WIDTH / 2,
                    footerY + 5,
                    AMBER);
        }

        Component summary;
        if (plan.isTruncated()) {
            summary = Component.translatable("gui.vstorage.craft.too_complex");
        } else if (plan.isComplete()) {
            summary = Component.translatable(
                    "gui.vstorage.craft.summary", plan.crafts(), seconds(plan.crafts() * plan.stepTicks()));
        } else {
            summary = Component.translatable("gui.vstorage.craft.short");
        }
        // Clipped to whatever the buttons left behind rather than drawn at full length: with Cancel present
        // there are 40 fewer pixels, and a summary that ran under it would read as one garbled word.
        int summaryRoom = (cancellable ? CANCEL_X : CRAFT_X) - 12;
        graphics.text(
                this.font,
                Component.literal(this.font.plainSubstrByWidth(summary.getString(), summaryRoom)),
                x + 8,
                footerY + 5,
                VSPanel.LABEL,
                false);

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

        int buttonX = x + CRAFT_X;
        VSPanel.inset(graphics, buttonX, footerY, CRAFT_WIDTH, FOOTER_HEIGHT);
        graphics.centeredText(
                this.font,
                label,
                buttonX + CRAFT_WIDTH / 2,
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
    public boolean click(double mouseX, double mouseY, int left, int top, int panelWidth) {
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
            this.blurAmount();
            return this.clickRow(localX, localY - LIST_TOP);
        }

        if (localY >= FOOTER_Y && localY < FOOTER_Y + FOOTER_HEIGHT) {
            // Blurring first only tidies an empty field — every keystroke has already been committed — but it
            // means a player who typed 64 and went straight for the button crafts 64.
            this.blurAmount();
            if (localX >= CRAFT_X) {
                this.pressCraft();
            } else if (localX >= CANCEL_X && this.hasRunningJobs()) {
                // Hit-tested against the same condition that draws it, so a click cannot land on a button that
                // is not there. One press, no arming — see the server handler for why.
                this.ask(ItemResource.EMPTY, PlanEntry.NO_RECIPE, true);
            }
        }
        return true;
    }

    /** Whether the last answer said this player has jobs running, i.e. whether Cancel is on screen. */
    private boolean hasRunningJobs() {
        CraftPlanPayload plan = this.menu.plan();
        return plan != null && plan.runningJobs() > 0;
    }

    private boolean clickHeader(int localX) {
        if (localX >= CLOSE_X) {
            this.close();
            return true;
        }

        // Clicking the number puts the keyboard in it; clicking anything else in the header takes it back out.
        // That is what makes the two controls usable in one stream of gestures — press +, type a number, press
        // + again — instead of the field swallowing the second press.
        if (localX >= FIELD_X && localX < FIELD_X + FIELD_WIDTH) {
            this.amountFocused = true;
            return true;
        }
        this.blurAmount();

        // Eight a click, sixty-four with shift, one with control: a plan is usually adjusted by a few,
        // occasionally by stacks, and — starting from one — sometimes by exactly one.
        int step = stepSize();
        if (localX >= MINUS_X && localX < MINUS_X + BUTTON_WIDTH) {
            this.setAmount(this.amount - step);
            this.ask(ItemResource.EMPTY, PlanEntry.NO_RECIPE);
        } else if (localX >= PLUS_X && localX < PLUS_X + BUTTON_WIDTH) {
            this.setAmount(this.amount + step);
            this.ask(ItemResource.EMPTY, PlanEntry.NO_RECIPE);
        }
        return true;
    }

    /**
     * Keyboard, while the overlay is up.
     *
     * <p>Claims a key only when the field has focus, and then claims <em>every</em> key: with a text field
     * focused, space must not quick-deposit the player's inventory (§7) and a digit must not swap their held
     * item. Escape gives the field up rather than closing the planner, so the first press is undo-ish and the
     * second one leaves — the same rule the terminal's own search box follows, and worth being consistent
     * about, because a screen where escape sometimes throws away a whole plan is a screen you stop typing in.
     *
     * @return true when the key was consumed and the screen must not act on it
     */
    public boolean keyPressed(int key) {
        if (!this.amountFocused) {
            return false;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE
                || key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
                || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            this.blurAmount();
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE && !this.amountText.isEmpty()) {
            this.amountText = this.amountText.substring(0, this.amountText.length() - 1);
            this.commitTypedAmount();
        }
        return true;
    }

    /** A typed character. Digits only: the field is a number, so nothing else is accepted rather than shown. */
    public boolean charTyped(char typed) {
        if (!this.amountFocused) {
            return false;
        }
        if (typed >= '0' && typed <= '9' && this.amountText.length() < MAX_DIGITS) {
            // A lone leading zero would sit in the field reading as a request for none, so it is replaced
            // rather than kept: typing 0 then 5 gives 5, which is what somebody typing 5 meant.
            this.amountText = this.amountText.equals("0") ? String.valueOf(typed) : this.amountText + typed;
            this.commitTypedAmount();
        }
        return true;
    }

    /**
     * Re-asks the server for the number now in the field.
     *
     * <p><b>On every keystroke, deliberately.</b> A plan is arithmetic and asking is free (§4.6), so the panel
     * below the field always describes the number above it. Asking only on enter would leave a plan on screen
     * that quietly belongs to a different amount than the one being typed, which is the worse failure: the
     * numbers in it would be wrong and there would be nothing on screen saying so. An empty field asks nothing
     * and keeps the last plan — it is a half-typed number, not a request for none.
     */
    private void commitTypedAmount() {
        if (this.amountText.isEmpty()) {
            return;
        }
        int clamped = Math.clamp(Integer.parseInt(this.amountText), 1, 9999);
        if (clamped != this.amount) {
            this.amount = clamped;
            this.ask(ItemResource.EMPTY, PlanEntry.NO_RECIPE);
        }
    }

    /** Gives up the keyboard, putting a real number back if the player left the field empty or at zero. */
    private void blurAmount() {
        this.amountFocused = false;
        if (this.amountText.isEmpty() || Integer.parseInt(this.amountText) < 1) {
            this.setAmount(this.amount);
        }
    }

    /** The one place {@link #amount} and {@link #amountText} are written, so they cannot drift apart. */
    private void setAmount(int value) {
        this.amount = Math.clamp(value, 1, 9999);
        this.amountText = Integer.toString(this.amount);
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

    public boolean scroll(double scrollY) {
        CraftPlanPayload plan = this.menu.plan();
        if (plan == null) {
            return true;
        }
        int visible = (HEIGHT - LIST_TOP - LIST_BOTTOM_MARGIN) / ROW_HEIGHT;
        int max = Math.max(0, plan.rows().size() - visible);
        this.scrollRow = Math.clamp(this.scrollRow - (int) Math.signum(scrollY), 0, max);
        return true;
    }

    /**
     * An ingredient row's icon under the mouse: what it is, and where its 16x16 cell sits on screen.
     *
     * <p>The rectangle is here because JEI needs one. Its overlay draws a highlight around whatever it thinks
     * you are pointing at, and a lookup with no area gets highlighted in the wrong place — which for a panel
     * drawn *over* the item grid means highlighting a grid cell that has nothing to do with the row you asked
     * about.
     */
    public record Hovered(ItemResource resource, int x, int y) {}

    /**
     * The item under the mouse, for JEI and for tooltips. Null when the mouse is not over a row's icon.
     *
     * <p>Round 4: "crafting in the artisian bench still isnt compatible with jei". The planner <em>is</em> the
     * bench's crafting interface (§4.6) — it is where you ask for something to be made and where its missing
     * ingredients are listed — and JEI could not see a single row of it. Pressing R over "12 iron ingots
     * missing" looked up whatever grid cell happened to be behind the panel instead, which is worse than doing
     * nothing: the wrong recipe with no sign that it was the wrong one.
     *
     * <p>This method already existed and its javadoc already claimed to be "for JEI". Nothing called it from
     * there; {@code VSJeiPlugin} only ever asked the terminal about its grid. What was missing was the
     * rectangle and one line in {@code TerminalScreen.hoveredCell}.
     */
    public @Nullable Hovered hovered(double mouseX, double mouseY, int left, int top, int panelWidth) {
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

        int offset = (localY - 2) / ROW_HEIGHT;
        int index = this.scrollRow + offset;
        if (index < 0 || index >= plan.rows().size()) {
            return null;
        }
        PlanEntry row = plan.rows().get(index);
        int indent = x + 9 + row.depth() * 6;
        if (mouseX < indent || mouseX >= indent + 16) {
            return null;
        }
        // The row's own top, recomputed from the same three constants the drawing pass uses rather than from
        // the mouse: a rectangle derived from the cursor would follow the cursor inside the row.
        return new Hovered(row.resource(), indent, y + LIST_TOP + 2 + offset * ROW_HEIGHT);
    }
}
