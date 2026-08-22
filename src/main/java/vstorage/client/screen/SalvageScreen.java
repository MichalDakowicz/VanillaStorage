package vstorage.client.screen;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.menu.SalvageMenu;
import vstorage.network.payload.SalvageActionPayload;
import vstorage.network.payload.SalvageSyncPayload;
import vstorage.salvage.SalvageOutcome;
import vstorage.salvage.SalvageResolver;
import vstorage.salvage.SalvageYield;
import vstorage.settings.ItemFilter;
import vstorage.settings.SalvageSettings;

/**
 * The three-pane Salvage screen (OVERVIEW §4.14, §4.15).
 *
 * <p>Candidates on the left, the queue in the middle, the outcome on the right, and one button. §4.14 argues the
 * layout better than a comment can: salvaging is a decision made in its own menu, never a thing that quietly
 * happens to your gear, so the screen is built so that you cannot reach the destructive action without having
 * assembled a list and read what it will produce.
 *
 * <p><b>Two deliberate absences.</b> There is no "salvage everything" button, because §4.14 forbids one. And
 * there is no client-side yield arithmetic: every number here came from the server, which is the only side that
 * knows what a recipe costs (see {@code SalvageSyncPayload}). The screen's job is to draw an answer, not to guess
 * one and be corrected.
 *
 * <p>A fourth tab, Automation, edits the block rather than the queue. It is a tab rather than a separate screen
 * for the same reason the Crafting Terminal is not a second terminal (§4.5): it is the same block, and a second
 * screen would be this file twice for four controls.
 */
public class SalvageScreen extends AbstractContainerScreen<SalvageMenu> {
    private static final int TAB_TOP = 18;

    private static final int TAB_HEIGHT = 14;

    private static final int TAB_WIDTH = 56;

    private static final int OK_COLOUR = 0xFF7BC46C;

    private static final int WARN_COLOUR = 0xFFE0A030;

    private static final int WHOLE_COLOUR = 0xFF7BB6E0;

    /** Rows that fit in a pane, from its height. Five, and the panes scroll past that. */
    private static final int VISIBLE_ROWS = SalvageMenu.PANES_HEIGHT / SalvageMenu.ROW_HEIGHT;

    private @Nullable Button commitButton;
    private @Nullable Button clearButton;
    private @Nullable Button automationButton;
    private @Nullable Button redstoneButton;
    private @Nullable Button thresholdDownButton;
    private @Nullable Button thresholdUpButton;

    /** Set by the first click on Salvage, cleared by anything that changes the queue (§4.14's confirmation). */
    private boolean armed;

    private int candidateScroll;
    private int queueScroll;

    public SalvageScreen(SalvageMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, SalvageMenu.IMAGE_WIDTH, SalvageMenu.IMAGE_HEIGHT);
        this.inventoryLabelY = SalvageMenu.INVENTORY_TOP - 11;
        this.inventoryLabelX = (SalvageMenu.IMAGE_WIDTH - 162) / 2;
    }

    @Override
    protected void init() {
        super.init();
        // §11 — "every screen has a '?' that opens the relevant page". Top-right, clear of the title, and it
        // comes back here when closed.
        this.addRenderableWidget(VSPanel.helpButton(
                this, this.leftPos + this.imageWidth - 18, this.topPos + 5, "salvage"));

        int buttonsTop = this.topPos + SalvageMenu.PANES_TOP + SalvageMenu.PANES_HEIGHT - 16;
        int rightPane = this.leftPos + paneLeft(2);

        this.commitButton = this.addRenderableWidget(Button.builder(this.commitLabel(), button -> this.commit())
                .bounds(rightPane, buttonsTop, SalvageMenu.PANE_WIDTH - 22, 16)
                .build());
        this.clearButton = this.addRenderableWidget(Button.builder(
                        Component.literal("x"), button -> this.send(SalvageActionPayload.Action.QUEUE_CLEAR))
                .bounds(rightPane + SalvageMenu.PANE_WIDTH - 20, buttonsTop, 20, 16)
                .build());

        // The Automation tab's controls. Built once and hidden, rather than added and removed on a tab switch:
        // a widget that exists only sometimes is a widget whose bounds drift.
        this.automationButton = this.addRenderableWidget(Button.builder(
                        this.automationLabel(), button -> this.send(SalvageActionPayload.Action.TOGGLE_AUTOMATION))
                .bounds(this.leftPos + 8, this.topPos + SalvageMenu.PANES_TOP + 4, 120, 16)
                .build());
        this.redstoneButton = this.addRenderableWidget(Button.builder(
                        this.redstoneLabel(), button -> this.send(SalvageActionPayload.Action.CYCLE_REDSTONE))
                .bounds(this.leftPos + 8, this.topPos + SalvageMenu.PANES_TOP + 24, 120, 16)
                .build());
        this.thresholdDownButton = this.addRenderableWidget(Button.builder(
                        Component.literal("-"), button -> this.stepThreshold(-5))
                .bounds(this.leftPos + 8, this.topPos + SalvageMenu.PANES_TOP + 44, 16, 16)
                .build());
        this.thresholdUpButton = this.addRenderableWidget(Button.builder(
                        Component.literal("+"), button -> this.stepThreshold(5))
                .bounds(this.leftPos + 112, this.topPos + SalvageMenu.PANES_TOP + 44, 16, 16)
                .build());

        this.updateWidgets();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        this.updateWidgets();
    }

    /** Labels are state here: the server answers every edit, and a stale label is the screen disagreeing. */
    private void updateWidgets() {
        boolean automation = this.menu.automationTab();
        if (this.commitButton != null) {
            this.commitButton.visible = !automation;
            this.commitButton.active = !this.menu.view().queue().isEmpty();
            this.commitButton.setMessage(this.commitLabel());
            this.clearButton.visible = !automation;
            this.automationButton.visible = automation;
            this.automationButton.setMessage(this.automationLabel());
            this.redstoneButton.visible = automation;
            this.redstoneButton.setMessage(this.redstoneLabel());
            this.thresholdDownButton.visible = automation;
            this.thresholdUpButton.visible = automation;
        }
    }

    // --------------------------------------------------------------- drawing

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        super.extractBackground(graphics, mouseX, mouseY, partial);
        VSPanel.panel(graphics, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);

        if (this.menu.automationTab()) {
            VSPanel.inset(
                    graphics,
                    this.leftPos + 8,
                    this.topPos + SalvageMenu.PANES_TOP,
                    this.imageWidth - 16,
                    SalvageMenu.PANES_HEIGHT);
        } else {
            for (int pane = 0; pane < 3; pane++) {
                VSPanel.inset(
                        graphics,
                        this.leftPos + paneLeft(pane),
                        this.topPos + SalvageMenu.PANES_TOP,
                        SalvageMenu.PANE_WIDTH,
                        SalvageMenu.PANES_HEIGHT);
            }
        }

        for (Slot slot : this.menu.slots) {
            VSPanel.slot(graphics, this.leftPos + slot.x, this.topPos + slot.y);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.text(this.font, this.title, this.titleLabelX, this.titleLabelY, VSPanel.LABEL, false);
        graphics.text(
                this.font,
                this.playerInventoryTitle,
                this.inventoryLabelX,
                this.inventoryLabelY,
                VSPanel.LABEL,
                false);

        this.drawTabs(graphics);
        if (this.menu.automationTab()) {
            this.drawAutomation(graphics);
        } else {
            this.drawCandidates(graphics, mouseX, mouseY);
            this.drawQueue(graphics, mouseX, mouseY);
            this.drawOutcome(graphics);
        }
    }

    private void drawTabs(GuiGraphicsExtractor graphics) {
        this.tab(graphics, 0, "gui.vstorage.salvage.tab.salvage", !this.menu.automationTab()
                && this.menu.view().mode() == SalvageResolver.Mode.SALVAGE);
        this.tab(graphics, 1, "gui.vstorage.salvage.tab.uncraft", !this.menu.automationTab()
                && this.menu.view().mode() == SalvageResolver.Mode.UNCRAFT);
        this.tab(graphics, 2, "gui.vstorage.salvage.tab.automation", this.menu.automationTab());
    }

    private void tab(GuiGraphicsExtractor graphics, int index, String key, boolean selected) {
        int x = 8 + index * (TAB_WIDTH + 2);
        if (selected) {
            graphics.fill(
                    this.leftPos + x,
                    this.topPos + TAB_TOP,
                    this.leftPos + x + TAB_WIDTH,
                    this.topPos + TAB_TOP + TAB_HEIGHT,
                    0x40FFFFFF);
        }
        graphics.text(
                this.font,
                Component.translatable(key),
                x + 4,
                TAB_TOP + 3,
                selected ? VSPanel.LABEL : VSPanel.TEXT_DIM,
                false);
    }

    /** The left pane: what could be scrapped, worst first (§4.14). */
    private void drawCandidates(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<SalvageSyncPayload.Candidate> candidates = this.menu.view().candidates();
        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.salvage.candidates", candidates.size()),
                paneLeft(0),
                SalvageMenu.PANES_TOP - 10,
                VSPanel.LABEL,
                false);

        int shown = Math.min(VISIBLE_ROWS, Math.max(0, candidates.size() - this.candidateScroll));
        for (int row = 0; row < shown; row++) {
            SalvageSyncPayload.Candidate candidate = candidates.get(this.candidateScroll + row);
            int y = SalvageMenu.PANES_TOP + 2 + row * SalvageMenu.ROW_HEIGHT;
            this.item(graphics, candidate.resource(), paneLeft(0) + 2, y);
            graphics.text(
                    this.font,
                    Component.literal(VSPanel.shortCount(candidate.count())),
                    paneLeft(0) + 22,
                    y + 1,
                    VSPanel.LABEL,
                    false);
            graphics.text(
                    this.font,
                    Component.translatable(
                            candidate.fromNetwork()
                                    ? "gui.vstorage.salvage.source.network"
                                    : "gui.vstorage.salvage.source.inventory"),
                    paneLeft(0) + 22,
                    y + 10,
                    VSPanel.TEXT_DIM,
                    false);
            VSPanel.bar(graphics, paneLeft(0) + 62, y + 5, 30, 6, candidate.durabilityPercent() / 100.0F);
        }
    }

    /** The middle pane: what has been picked, and the exact yield of each row (§4.14). */
    private void drawQueue(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<SalvageSyncPayload.Row> queue = this.menu.view().queue();
        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.salvage.queue"),
                paneLeft(1),
                SalvageMenu.PANES_TOP - 10,
                VSPanel.LABEL,
                false);

        if (queue.isEmpty()) {
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.salvage.queue.empty"),
                    paneLeft(1) + 4,
                    SalvageMenu.PANES_TOP + 6,
                    VSPanel.TEXT_DIM,
                    false);
            return;
        }

        int shown = Math.min(VISIBLE_ROWS, Math.max(0, queue.size() - this.queueScroll));
        for (int row = 0; row < shown; row++) {
            SalvageSyncPayload.Row entry = queue.get(this.queueScroll + row);
            int y = SalvageMenu.PANES_TOP + 2 + row * SalvageMenu.ROW_HEIGHT;
            this.item(graphics, entry.resource(), paneLeft(1) + 2, y);
            graphics.text(
                    this.font,
                    Component.literal("x" + entry.count()),
                    paneLeft(1) + 22,
                    y + 1,
                    VSPanel.LABEL,
                    false);

            SalvageOutcome outcome = entry.outcome();
            if (outcome.allowed()) {
                graphics.text(
                        this.font,
                        Component.translatable(
                                "gui.vstorage.salvage.row.yield", outcome.durabilityPercent(), summary(outcome)),
                        paneLeft(1) + 22,
                        y + 10,
                        OK_COLOUR,
                        false);
            } else {
                graphics.text(
                        this.font,
                        Component.translatable(outcome.refusal().translationKey()),
                        paneLeft(1) + 22,
                        y + 10,
                        WARN_COLOUR,
                        false);
            }
        }
    }

    /** The right pane: totals, plain-language refusals, and the one button (§4.14). */
    private void drawOutcome(GuiGraphicsExtractor graphics) {
        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.salvage.outcome"),
                paneLeft(2),
                SalvageMenu.PANES_TOP - 10,
                VSPanel.LABEL,
                false);

        int y = SalvageMenu.PANES_TOP + 2;
        for (SalvageYield yield : this.menu.view().totals()) {
            if (y > SalvageMenu.PANES_TOP + SalvageMenu.PANES_HEIGHT - 34) {
                break;
            }
            this.item(graphics, yield.resource(), paneLeft(2) + 2, y - 1);
            graphics.text(
                    this.font,
                    Component.literal(VSPanel.shortCount(yield.amount())),
                    paneLeft(2) + 22,
                    y + 4,
                    // Blue for the lines that came back whole, so §4.14's one generous rule is visible rather
                    // than being a number a player has to work out was unscaled.
                    yield.scaled() ? VSPanel.LABEL : WHOLE_COLOUR,
                    false);
            y += SalvageMenu.ROW_HEIGHT;
        }

        for (SalvageSyncPayload.Warning warning : this.menu.view().warnings()) {
            if (y > SalvageMenu.PANES_TOP + SalvageMenu.PANES_HEIGHT - 24) {
                break;
            }
            graphics.text(
                    this.font,
                    Component.translatable(
                            "gui.vstorage.salvage.skipped",
                            warning.count(),
                            Component.translatable(warning.refusal().translationKey())),
                    paneLeft(2) + 2,
                    y,
                    WARN_COLOUR,
                    false);
            y += 10;
        }

        if (this.menu.view().networkOnly()) {
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.salvage.offline"),
                    paneLeft(2) + 2,
                    SalvageMenu.PANES_TOP + SalvageMenu.PANES_HEIGHT - 28,
                    WARN_COLOUR,
                    false);
        }
    }

    /** The Automation tab: four controls and the sentence that says whether they add up to anything (§4.14). */
    private void drawAutomation(GuiGraphicsExtractor graphics) {
        SalvageSettings settings = this.menu.settings();

        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.salvage.threshold", settings.threshold()),
                28,
                SalvageMenu.PANES_TOP + 49,
                VSPanel.LABEL,
                false);

        ItemFilter filter = settings.filter();
        graphics.text(
                this.font,
                Component.translatable(
                        filter.mode() == ItemFilter.Mode.WHITELIST
                                ? "gui.vstorage.hub.filter.whitelist"
                                : "gui.vstorage.hub.filter.blacklist"),
                140,
                SalvageMenu.PANES_TOP + 6,
                VSPanel.LABEL,
                false);

        int y = SalvageMenu.PANES_TOP + 20;
        for (ItemResource entry : filter.items()) {
            if (y > SalvageMenu.PANES_TOP + SalvageMenu.PANES_HEIGHT - 12) {
                break;
            }
            graphics.text(this.font, entry.getHoverName(), 140, y, VSPanel.LABEL, false);
            y += 10;
        }
        if (filter.isEmpty()) {
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.salvage.filter.required"),
                    140,
                    SalvageMenu.PANES_TOP + 20,
                    WARN_COLOUR,
                    false);
        }

        // The one line that matters on this tab: two switches and a filter all have to agree, and a player who
        // flipped one of them should be told which of the three is still stopping it.
        graphics.text(
                this.font,
                Component.translatable(
                        settings.armed()
                                ? "gui.vstorage.salvage.automation.armed"
                                : "gui.vstorage.salvage.automation.idle"),
                8,
                SalvageMenu.PANES_TOP + SalvageMenu.PANES_HEIGHT - 12,
                settings.armed() ? OK_COLOUR : VSPanel.TEXT_DIM,
                false);
    }

    /** One line of "3 iron ingot, 1 stick", short enough for a 74-pixel column. */
    private static Component summary(SalvageOutcome outcome) {
        StringBuilder text = new StringBuilder();
        for (SalvageYield yield : outcome.everything()) {
            if (!text.isEmpty()) {
                text.append(", ");
            }
            text.append(yield.amount()).append(' ').append(yield.resource().getHoverName().getString());
            if (text.length() > 28) {
                break;
            }
        }
        return Component.literal(text.toString());
    }

    private void item(GuiGraphicsExtractor graphics, ItemResource resource, int x, int y) {
        ItemStack stack = resource.toStack(1);
        if (!stack.isEmpty()) {
            graphics.item(stack, this.leftPos + x, this.topPos + y);
        }
    }

    // ---------------------------------------------------------------- clicking

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int x = (int) event.x() - this.leftPos;
        int y = (int) event.y() - this.topPos;

        if (y >= TAB_TOP && y < TAB_TOP + TAB_HEIGHT) {
            int tab = (x - 8) / (TAB_WIDTH + 2);
            if (x >= 8 && tab >= 0 && tab < 3) {
                this.selectTab(tab);
                return true;
            }
        }

        if (!this.menu.automationTab()
                && y >= SalvageMenu.PANES_TOP
                && y < SalvageMenu.PANES_TOP + SalvageMenu.PANES_HEIGHT) {
            int row = (y - SalvageMenu.PANES_TOP - 2) / SalvageMenu.ROW_HEIGHT;
            if (this.clickRow(x, row, event.button() == 1)) {
                return true;
            }
        }

        // A click on one of the player's own slots is how a filter entry is written, the same gesture the Node
        // screen uses (§4.7). Only on the Automation tab, where it means something.
        if (this.menu.automationTab() && this.hoveredSlot != null && this.hoveredSlot.hasItem()) {
            ClientPacketDistributor.sendToServer(new SalvageActionPayload(
                    this.menu.containerId,
                    SalvageActionPayload.Action.TOGGLE_FILTER,
                    ItemResource.of(this.hoveredSlot.getItem()),
                    0));
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    /**
     * A click in a pane.
     *
     * <p>Left pane adds, middle pane removes, right pane is read-only. Right-click multiplies by a stack, which
     * is the gesture the terminal already uses for "more of this" (§7). Every one of them disarms the Salvage
     * button: a confirmation that survived an edit to the queue would be a confirmation of something else.
     */
    private boolean clickRow(int x, int row, boolean rightClick) {
        if (row < 0 || row >= VISIBLE_ROWS) {
            return false;
        }

        if (x >= paneLeft(0) && x < paneLeft(0) + SalvageMenu.PANE_WIDTH) {
            List<SalvageSyncPayload.Candidate> candidates = this.menu.view().candidates();
            int index = this.candidateScroll + row;
            if (index >= candidates.size()) {
                return false;
            }
            this.armed = false;
            ClientPacketDistributor.sendToServer(new SalvageActionPayload(
                    this.menu.containerId,
                    SalvageActionPayload.Action.QUEUE_ADD,
                    candidates.get(index).resource(),
                    rightClick ? 64 : 1));
            return true;
        }

        if (x >= paneLeft(1) && x < paneLeft(1) + SalvageMenu.PANE_WIDTH) {
            List<SalvageSyncPayload.Row> queue = this.menu.view().queue();
            int index = this.queueScroll + row;
            if (index >= queue.size()) {
                return false;
            }
            SalvageSyncPayload.Row entry = queue.get(index);
            this.armed = false;
            // A refused row's click is the "Move contents to network" button §4.15 asks for, right there in the
            // warning. Anything else is a removal.
            SalvageActionPayload.Action action =
                    entry.outcome().refusal() == vstorage.salvage.SalvageRefusal.HAS_CONTENTS
                            ? SalvageActionPayload.Action.MOVE_CONTENTS
                            : SalvageActionPayload.Action.QUEUE_REMOVE;
            ClientPacketDistributor.sendToServer(new SalvageActionPayload(
                    this.menu.containerId, action, entry.resource(), rightClick ? 64 : 1));
            return true;
        }

        return false;
    }

    private void selectTab(int tab) {
        this.armed = false;
        this.candidateScroll = 0;
        this.queueScroll = 0;
        this.menu.setAutomationTab(tab == 2);
        this.send(switch (tab) {
            case 1 -> SalvageActionPayload.Action.MODE_UNCRAFT;
            case 2 -> SalvageActionPayload.Action.MODE_AUTOMATION;
            default -> SalvageActionPayload.Action.MODE_SALVAGE;
        });
        this.updateWidgets();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        int x = (int) mouseX - this.leftPos;
        int y = (int) mouseY - this.topPos;
        if (!this.menu.automationTab()
                && y >= SalvageMenu.PANES_TOP
                && y < SalvageMenu.PANES_TOP + SalvageMenu.PANES_HEIGHT) {
            int step = deltaY > 0 ? -1 : 1;
            if (x < paneLeft(1)) {
                this.candidateScroll = clampScroll(
                        this.candidateScroll + step, this.menu.view().candidates().size());
                return true;
            }
            if (x < paneLeft(2)) {
                this.queueScroll = clampScroll(this.queueScroll + step, this.menu.view().queue().size());
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    private static int clampScroll(int scroll, int size) {
        return Math.clamp(scroll, 0, Math.max(0, size - VISIBLE_ROWS));
    }

    /**
     * §4.14's "one Salvage button, one confirmation".
     *
     * <p>Two clicks on the same button rather than a modal: a dialog would be a second window over a screen whose
     * whole point is that you can see what is about to happen. The first click changes the label to say what will
     * be consumed, and any edit to the queue takes the arming away again.
     */
    private void commit() {
        if (!this.armed) {
            this.armed = true;
            this.updateWidgets();
            return;
        }
        this.armed = false;
        this.send(SalvageActionPayload.Action.COMMIT);
    }

    private Component commitLabel() {
        if (this.armed) {
            return Component.translatable("gui.vstorage.salvage.confirm");
        }
        return Component.translatable(
                this.menu.view().mode() == SalvageResolver.Mode.UNCRAFT
                        ? "gui.vstorage.salvage.uncraft"
                        : "gui.vstorage.salvage.salvage");
    }

    private Component automationLabel() {
        return Component.translatable(
                this.menu.settings().enabled()
                        ? "gui.vstorage.salvage.automation.on"
                        : "gui.vstorage.salvage.automation.off");
    }

    private Component redstoneLabel() {
        return Component.translatable(
                "gui.vstorage.node.redstone." + this.menu.settings().redstone().getSerializedName());
    }

    private void stepThreshold(int delta) {
        int next = Math.clamp(this.menu.settings().threshold() + delta, 1, SalvageSettings.MAX_THRESHOLD);
        ClientPacketDistributor.sendToServer(new SalvageActionPayload(
                this.menu.containerId, SalvageActionPayload.Action.SET_THRESHOLD, ItemResource.EMPTY, next));
    }

    private void send(SalvageActionPayload.Action action) {
        ClientPacketDistributor.sendToServer(SalvageActionPayload.of(this.menu.containerId, action));
    }

    private static int paneLeft(int pane) {
        return SalvageMenu.PANES_LEFT + pane * (SalvageMenu.PANE_WIDTH + SalvageMenu.PANE_GAP);
    }
}
