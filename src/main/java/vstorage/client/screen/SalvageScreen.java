package vstorage.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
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
import vstorage.salvage.SalvageRefusal;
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
 *
 * <p><b>Rebuilt after the fourth test round, which found four separate faults in one screenshot.</b> They are
 * worth naming because three of them were the same mistake in different clothes:
 *
 * <ul>
 *   <li>"The icons are offset a lot ... they are next to the inventory." Item icons were drawn with
 *       {@code leftPos}/{@code topPos} added inside {@code extractLabels}, which vanilla has <em>already</em>
 *       translated by. Everything drawn from that pass is now panel-relative, and {@link VSPanel} says so at the
 *       top of its class comment so the next screen does not repeat it.</li>
 *   <li>"Item names are nonexistent." There was nowhere to put one. The panes are wider and the rows taller, and
 *       a name that still does not fit is clipped by {@link VSPanel#clip} rather than dropped.</li>
 *   <li>"The candidates count overlays the salvage uncraft auto row." A header positioned by subtracting from
 *       the pane top rather than by following the tab strip. The geometry is now one top-down chain in
 *       {@link SalvageMenu}.</li>
 *   <li>"No full durability listed and they should be." They were listed — twenty rows below the visible six,
 *       because §4.14 sorts worst-first and nothing on screen said the list scrolled. Every list here now draws
 *       a scrollbar the moment it overflows.</li>
 * </ul>
 */
public class SalvageScreen extends AbstractContainerScreen<SalvageMenu> implements ItemDropTarget {
    /** The gutter a list leaves on its right for the scrollbar, whether or not one is showing. */
    private static final int GUTTER = VSPanel.SCROLLBAR_WIDTH + 3;

    /**
     * The Automation tab's filter column, as constants rather than as the same sum written in three places.
     *
     * <p>It was worked out inline in {@code drawAutomation} and now has to agree with two widgets built in
     * {@code init}, which is exactly the arrangement that puts a button a few pixels from where it is drawn.
     */
    private static final int FILTER_LEFT = SalvageMenu.PANES_LEFT + 6 + 160;

    private static final int FILTER_WIDTH = SalvageMenu.IMAGE_WIDTH - SalvageMenu.PANES_LEFT - FILTER_LEFT - 6;

    /** How far into that column the search box starts: past the whitelist/blacklist label it shares a row with. */
    private static final int AUTO_SEARCH_Y = 24;
    private static final int AUTO_FILTER_Y = 40;
    private static final int AUTO_FILTER_ROWS = 2;

    private static final int PICKER_BUTTON_WIDTH = 14;

    private static final int PICKER_DROP_GAP = 13;

    /** Where a row's text starts: past the item cell. */
    private static final int TEXT_INSET = 21;

    private @Nullable Button commitButton;
    private @Nullable Button clearButton;
    private @Nullable Button automationButton;
    private @Nullable Button redstoneButton;
    private @Nullable Button thresholdDownButton;
    private @Nullable Button thresholdUpButton;
    private @Nullable Button grindButton;
    private @Nullable Button filterModeButton;
    private @Nullable Button filterClearButton;
    private @Nullable Button refreshButton;
    private @Nullable Button claimXpButton;

    /**
     * §4.14, R4.6 — the item picker on the Automation tab, and the box that narrows it.
     *
     * <p>This tab is the one place in the mod where a filter was writable only by holding the item: the list is
     * "which tools does this bench take apart on its own", and the tools it should be taking apart are by
     * definition ones the network is holding rather than ones in your pack. The box exists because the picker
     * without one lists the network by count, which on any real network is four thousand cobblestone before the
     * first pickaxe.
     */
    private @Nullable NetworkItemPicker picker;

    private @Nullable EditBox filterEntry;

    private @Nullable Button pickerButton;

    /** Set by the first click on Salvage, cleared by anything that changes the queue (§4.14's confirmation). */
    private boolean armed;

    private int candidateScroll;
    private int queueScroll;
    private int filterScroll;

    /** The row the mouse is on, remembered by the label pass so the tooltip pass can use it (see below). */
    private int hoveredPane = -1;
    private int hoveredRow = -1;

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

        int buttonsTop = this.topPos + SalvageMenu.BUTTON_TOP;
        int contentRight = this.leftPos + SalvageMenu.IMAGE_WIDTH - SalvageMenu.PANES_LEFT;

        // Right-aligned, and wide enough for "Click again to confirm" at every language's length: the armed
        // label is the one piece of text on this screen a player must not misread, and a button that resizes
        // when it arms would move under the cursor between the two clicks it needs.
        int commitWidth = 148;
        this.commitButton = this.addRenderableWidget(Button.builder(this.commitLabel(), button -> this.commit())
                .bounds(contentRight - commitWidth, buttonsTop, commitWidth, SalvageMenu.BUTTON_HEIGHT)
                .build());
        this.clearButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.salvage.clear"),
                        button -> this.send(SalvageActionPayload.Action.QUEUE_CLEAR))
                .bounds(contentRight - commitWidth - 46, buttonsTop, 44, SalvageMenu.BUTTON_HEIGHT)
                .build());

        // The Automation tab's controls. Built once and hidden, rather than added and removed on a tab switch:
        // a widget that exists only sometimes is a widget whose bounds drift.
        int autoLeft = this.leftPos + SalvageMenu.PANES_LEFT + 6;
        int autoTop = this.topPos + SalvageMenu.LIST_TOP + 6;
        this.automationButton = this.addRenderableWidget(Button.builder(
                        this.automationLabel(), button -> this.send(SalvageActionPayload.Action.TOGGLE_AUTOMATION))
                .bounds(autoLeft, autoTop, 140, 18)
                .build());
        this.redstoneButton = this.addRenderableWidget(Button.builder(
                        this.redstoneLabel(), button -> this.send(SalvageActionPayload.Action.CYCLE_REDSTONE))
                .bounds(autoLeft, autoTop + 24, 140, 18)
                .build());
        this.thresholdDownButton = this.addRenderableWidget(Button.builder(
                        Component.literal("−"), button -> this.stepThreshold(-5))
                .bounds(autoLeft, autoTop + 48, 18, 18)
                .build());
        this.thresholdUpButton = this.addRenderableWidget(Button.builder(
                        Component.literal("+"), button -> this.stepThreshold(5))
                .bounds(autoLeft + 122, autoTop + 48, 18, 18)
                .build());

        this.grindButton = this.addRenderableWidget(Button.builder(Component.empty(),
                        button -> this.send(SalvageActionPayload.Action.TOGGLE_GRIND))
                .bounds(autoLeft, autoTop + 72, 140, 18)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.salvage.auto.grind_hint"))).build());
        this.refreshButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.salvage.auto.refresh"),
                        button -> this.send(SalvageActionPayload.Action.REFRESH_AUTOMATION))
                .bounds(autoLeft + 88, this.topPos + SalvageMenu.PANES_TOP + 1, 62, 12).build());
        this.claimXpButton = this.addRenderableWidget(Button.builder(Component.empty(),
                        button -> this.send(SalvageActionPayload.Action.CLAIM_GRINDSTONE_XP))
                .bounds(autoLeft, autoTop + 102, 140, 14).build());

        // R4.6 — the picker, on the filter column's own header row. The box shares that row with the
        // whitelist/blacklist label rather than taking a line of its own, because a line of its own would have
        // cost the filter list one of its four visible rows and this tab already scrolls at four.
        int filterLeft = this.leftPos + FILTER_LEFT;
        this.filterModeButton = this.addRenderableWidget(Button.builder(Component.empty(),
                        button -> this.send(SalvageActionPayload.Action.CYCLE_FILTER_MODE))
                .bounds(filterLeft, autoTop, FILTER_WIDTH - 42, 18)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.salvage.auto.filter_mode_hint"))).build());
        this.filterClearButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.salvage.clear"),
                        button -> this.send(SalvageActionPayload.Action.CLEAR_FILTER))
                .bounds(filterLeft + FILTER_WIDTH - 40, autoTop, 40, 18).build());
        this.filterEntry = new EditBox(
                this.font,
                filterLeft,
                autoTop + AUTO_SEARCH_Y,
                FILTER_WIDTH - PICKER_BUTTON_WIDTH - 4,
                14,
                Component.translatable("gui.vstorage.hub.filter.add"));
        this.filterEntry.setBordered(true);
        this.filterEntry.setMaxLength(64);
        this.filterEntry.setHint(Component.translatable("gui.vstorage.salvage.filter.search"));
        this.filterEntry.setResponder(text -> {
            if (this.picker != null) {
                this.picker.setQuery(text);
                if (!text.isBlank() && !this.picker.isOpen()) this.picker.toggle();
            }
        });
        this.addRenderableWidget(this.filterEntry);

        this.picker = new NetworkItemPicker(
                this.menu,
                this.font,
                resource -> ClientPacketDistributor.sendToServer(new SalvageActionPayload(
                        this.menu.containerId, SalvageActionPayload.Action.TOGGLE_FILTER, resource, 0)),
                (SalvageMenu.INVENTORY_TOP - 12) - (SalvageMenu.LIST_TOP + 6 + AUTO_SEARCH_Y + PICKER_DROP_GAP));
        this.pickerButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.picker.open"),
                        button -> {
                            this.picker.setQuery(this.filterEntry == null ? "" : this.filterEntry.getValue());
                            this.picker.toggle();
                        })
                .bounds(
                        filterLeft + FILTER_WIDTH - PICKER_BUTTON_WIDTH,
                        autoTop + AUTO_SEARCH_Y - 1,
                        PICKER_BUTTON_WIDTH,
                        14)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.picker.tooltip")))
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
        if (this.commitButton == null) {
            return;
        }
        this.commitButton.visible = !automation;
        this.commitButton.active = !this.menu.view().queue().isEmpty();
        this.commitButton.setMessage(this.commitLabel());
        this.clearButton.visible = !automation;
        this.clearButton.active = !this.menu.view().queue().isEmpty();
        this.automationButton.visible = automation;
        this.automationButton.setMessage(this.automationLabel());
        this.automationButton.active = this.menu.automationView().state()
                != vstorage.settings.SalvageAutoState.SERVER_DISABLED;
        this.redstoneButton.visible = automation;
        this.redstoneButton.setMessage(this.redstoneLabel());
        this.thresholdDownButton.visible = automation;
        this.thresholdUpButton.visible = automation;
        this.grindButton.visible = automation;
        this.grindButton.active = this.menu.settings().grind() || this.menu.automationView().progress().linked();
        this.grindButton.setMessage(Component.translatable(this.menu.settings().grind()
                ? "gui.vstorage.salvage.auto.grind_on" : "gui.vstorage.salvage.auto.grind_off"));
        this.refreshButton.visible = automation;
        this.claimXpButton.visible = automation;
        this.claimXpButton.active = this.menu.automationView().progress().linked()
                && this.menu.automationView().progress().banked() > 0;
        this.claimXpButton.setMessage(Component.translatable(this.menu.automationView().progress().linked()
                ? "gui.vstorage.salvage.auto.claim_xp" : "gui.vstorage.salvage.auto.no_grindstone",
                this.menu.automationView().progress().banked()));
        this.filterModeButton.visible = automation;
        this.filterModeButton.setMessage(Component.translatable(this.menu.settings().filter().mode() == ItemFilter.Mode.WHITELIST
                ? "gui.vstorage.salvage.auto.allow_list" : "gui.vstorage.salvage.auto.block_list",
                this.menu.settings().filter().entryCount()));
        this.filterClearButton.visible = automation;
        this.filterClearButton.active = !this.menu.settings().filter().isEmpty();
        if (this.filterEntry != null) {
            this.filterEntry.visible = automation;
            if (!automation) {
                this.filterEntry.setFocused(false);
            }
        }
        if (this.pickerButton != null) {
            this.pickerButton.visible = automation;
        }
        // A dropdown belongs to the tab whose list it edits. Left open it would hang over the candidates.
        if (!automation && this.picker != null) {
            this.picker.close();
        }
    }

    // --------------------------------------------------------------- drawing

    /**
     * The chrome. Screen space — this pass runs before vanilla's translation, so it adds the offsets itself.
     */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        super.extractBackground(graphics, mouseX, mouseY, partial);
        VSPanel.panel(graphics, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);

        if (this.menu.automationTab()) {
            VSPanel.inset(
                    graphics,
                    this.leftPos + SalvageMenu.PANES_LEFT,
                    this.topPos + SalvageMenu.LIST_TOP,
                    this.imageWidth - 2 * SalvageMenu.PANES_LEFT,
                    SalvageMenu.LIST_HEIGHT);
        } else {
            for (int pane = 0; pane < 3; pane++) {
                VSPanel.inset(
                        graphics,
                        this.leftPos + paneLeft(pane),
                        this.topPos + SalvageMenu.LIST_TOP,
                        paneWidth(pane),
                        SalvageMenu.LIST_HEIGHT);
            }
        }

        for (Slot slot : this.menu.slots) {
            VSPanel.slot(graphics, this.leftPos + slot.x, this.topPos + slot.y);
        }
    }

    /**
     * Everything that is words or items. Panel-relative — vanilla has already translated for this pass, and
     * adding {@code leftPos} here again is exactly the bug round 4 reported.
     */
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

        int localX = mouseX - this.leftPos;
        int localY = mouseY - this.topPos;
        this.hoveredPane = -1;
        this.hoveredRow = -1;

        this.drawTabs(graphics, localX, localY);
        if (this.menu.automationTab()) {
            this.drawAutomation(graphics, localX, localY);
        } else {
            this.drawCandidates(graphics, localX, localY);
            this.drawQueue(graphics, localX, localY);
            this.drawOutcome(graphics, localX, localY);
            this.drawStatusLine(graphics);
        }
    }

    private void drawTabs(GuiGraphicsExtractor graphics, int localX, int localY) {
        SalvageResolver.Mode mode = this.menu.view().mode();
        boolean automation = this.menu.automationTab();
        this.drawTab(graphics, 0, "gui.vstorage.salvage.tab.salvage",
                !automation && mode == SalvageResolver.Mode.SALVAGE, localX, localY);
        this.drawTab(graphics, 1, "gui.vstorage.salvage.tab.uncraft",
                !automation && mode == SalvageResolver.Mode.UNCRAFT, localX, localY);
        this.drawTab(graphics, 2, "gui.vstorage.salvage.tab.automation", automation, localX, localY);
    }

    private void drawTab(
            GuiGraphicsExtractor graphics, int index, String key, boolean selected, int localX, int localY) {
        int x = tabLeft(index);
        VSPanel.tab(
                graphics,
                this.font,
                Component.translatable(key),
                x,
                SalvageMenu.TAB_TOP,
                SalvageMenu.TAB_WIDTH,
                SalvageMenu.TAB_HEIGHT,
                selected,
                !selected && tabAt(localX, localY) == index);
    }

    /** The left pane: what could be scrapped, worst first (§4.14). */
    private void drawCandidates(GuiGraphicsExtractor graphics, int localX, int localY) {
        List<SalvageSyncPayload.Candidate> candidates = this.menu.view().candidates();
        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.salvage.candidates", candidates.size()),
                paneLeft(0),
                SalvageMenu.PANES_TOP + 3,
                paneWidth(0));

        if (candidates.isEmpty()) {
            this.emptyPane(graphics, 0, "gui.vstorage.salvage.candidates.empty");
            return;
        }

        int rows = Math.min(SalvageMenu.VISIBLE_ROWS, candidates.size() - this.candidateScroll);
        for (int row = 0; row < rows; row++) {
            int index = this.candidateScroll + row;
            SalvageSyncPayload.Candidate candidate = candidates.get(index);
            int y = rowTop(row);
            boolean hovered = this.markHover(0, index, localX, localY, row);
            VSPanel.row(graphics, paneLeft(0) + 1, y, paneWidth(0) - 2, SalvageMenu.ROW_HEIGHT,
                    (index & 1) == 1, hovered, false);

            int textLeft = paneLeft(0) + TEXT_INSET;
            int textWidth = paneWidth(0) - TEXT_INSET - GUTTER;
            this.item(graphics, candidate.resource(), paneLeft(0) + 3, y + 2);
            graphics.text(
                    this.font,
                    VSPanel.clip(this.font, candidate.resource().getHoverName(), textWidth),
                    textLeft,
                    y + 2,
                    VSPanel.LABEL,
                    false);
            graphics.text(
                    this.font,
                    Component.translatable(
                            candidate.fromNetwork()
                                    ? "gui.vstorage.salvage.source.network"
                                    : "gui.vstorage.salvage.source.inventory",
                            VSPanel.shortCount(candidate.count())),
                    textLeft,
                    y + 11,
                    VSPanel.TEXT_DIM,
                    false);
            VSPanel.durabilityBar(
                    graphics,
                    paneLeft(0) + paneWidth(0) - GUTTER - 28,
                    y + 12,
                    28,
                    5,
                    candidate.durabilityPercent() / 100.0F);
        }

        VSPanel.scrollbar(
                graphics,
                paneLeft(0) + paneWidth(0) - VSPanel.SCROLLBAR_WIDTH - 1,
                SalvageMenu.LIST_TOP + 1,
                SalvageMenu.LIST_HEIGHT - 2,
                candidates.size(),
                SalvageMenu.VISIBLE_ROWS,
                this.candidateScroll);
    }

    /** The middle pane: what has been picked, and the exact yield of each row (§4.14). */
    private void drawQueue(GuiGraphicsExtractor graphics, int localX, int localY) {
        List<SalvageSyncPayload.Row> queue = this.menu.view().queue();
        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.salvage.queue"),
                paneLeft(1),
                SalvageMenu.PANES_TOP + 3,
                paneWidth(1));

        if (queue.isEmpty()) {
            this.emptyPane(graphics, 1, "gui.vstorage.salvage.queue.empty");
            return;
        }

        int rows = Math.min(SalvageMenu.VISIBLE_ROWS, queue.size() - this.queueScroll);
        for (int row = 0; row < rows; row++) {
            int index = this.queueScroll + row;
            SalvageSyncPayload.Row entry = queue.get(index);
            int y = rowTop(row);
            boolean hovered = this.markHover(1, index, localX, localY, row);
            VSPanel.row(graphics, paneLeft(1) + 1, y, paneWidth(1) - 2, SalvageMenu.ROW_HEIGHT,
                    (index & 1) == 1, hovered, false);

            int textLeft = paneLeft(1) + TEXT_INSET;
            int textWidth = paneWidth(1) - TEXT_INSET - GUTTER;
            this.item(graphics, entry.resource(), paneLeft(1) + 3, y + 2);

            Component name = entry.count() > 1
                    ? Component.translatable(
                            "gui.vstorage.salvage.row.name", entry.resource().getHoverName(), entry.count())
                    : entry.resource().getHoverName();
            graphics.text(
                    this.font, VSPanel.clip(this.font, name, textWidth), textLeft, y + 2, VSPanel.LABEL, false);

            SalvageOutcome outcome = entry.outcome();
            Component second = outcome.allowed()
                    ? Component.translatable(
                            "gui.vstorage.salvage.row.yield", outcome.durabilityPercent(), summary(outcome))
                    : Component.translatable(outcome.refusal().translationKey());
            graphics.text(
                    this.font,
                    VSPanel.clip(this.font, second, textWidth),
                    textLeft,
                    y + 11,
                    // Danger, not warning, for a refusal: a queued row that will not be salvaged is a thing that
                    // is not going to happen, and amber is the colour this screen already uses for "look at
                    // this" — the offline notice, a queue summary. Two meanings on one colour is one too many.
                    outcome.allowed() ? VSPanel.GOOD : VSPanel.DANGER,
                    false);
        }

        VSPanel.scrollbar(
                graphics,
                paneLeft(1) + paneWidth(1) - VSPanel.SCROLLBAR_WIDTH - 1,
                SalvageMenu.LIST_TOP + 1,
                SalvageMenu.LIST_HEIGHT - 2,
                queue.size(),
                SalvageMenu.VISIBLE_ROWS,
                this.queueScroll);
    }

    /** The right pane: the totals, and nothing else — the warnings moved to the status line below the panes. */
    private void drawOutcome(GuiGraphicsExtractor graphics, int localX, int localY) {
        List<SalvageYield> totals = this.menu.view().totals();
        VSPanel.header(
                graphics,
                this.font,
                Component.translatable("gui.vstorage.salvage.outcome"),
                paneLeft(2),
                SalvageMenu.PANES_TOP + 3,
                paneWidth(2));

        if (totals.isEmpty()) {
            this.emptyPane(graphics, 2, "gui.vstorage.salvage.outcome.empty");
            return;
        }

        int rows = Math.min(SalvageMenu.VISIBLE_ROWS, totals.size());
        for (int row = 0; row < rows; row++) {
            SalvageYield yield = totals.get(row);
            int y = rowTop(row);
            boolean hovered = this.markHover(2, row, localX, localY, row);
            VSPanel.row(graphics, paneLeft(2) + 1, y, paneWidth(2) - 2, SalvageMenu.ROW_HEIGHT,
                    (row & 1) == 1, hovered, false);

            int textLeft = paneLeft(2) + TEXT_INSET;
            int textWidth = paneWidth(2) - TEXT_INSET - 3;
            this.item(graphics, yield.resource(), paneLeft(2) + 3, y + 2);
            graphics.text(
                    this.font,
                    Component.literal("×" + VSPanel.shortCount(yield.amount())),
                    textLeft,
                    y + 2,
                    // Blue for the lines that came back whole, so §4.14's one generous rule is visible rather
                    // than being a number a player has to work out was unscaled.
                    yield.scaled() ? VSPanel.LABEL : VSPanel.WHOLE,
                    false);
            graphics.text(
                    this.font,
                    VSPanel.clip(this.font, yield.resource().getHoverName(), textWidth),
                    textLeft,
                    y + 11,
                    VSPanel.TEXT_DIM,
                    false);
        }

        VSPanel.scrollbar(
                graphics,
                paneLeft(2) + paneWidth(2) - VSPanel.SCROLLBAR_WIDTH - 1,
                SalvageMenu.LIST_TOP + 1,
                SalvageMenu.LIST_HEIGHT - 2,
                totals.size(),
                SalvageMenu.VISIBLE_ROWS,
                0);
    }

    /**
     * One line beside the buttons, for the things that are about the whole queue rather than about a row.
     *
     * <p>The skipped-item warnings used to live in the outcome pane, stacked under the totals and cut off by
     * whichever ran out of room first. They are a summary of the queue, not a yield, and putting them where the
     * player is about to click is what makes "3 skipped: Enchanted" arrive before the button rather than after.
     */
    private void drawStatusLine(GuiGraphicsExtractor graphics) {
        List<Component> lines = new ArrayList<>(2);
        if (this.menu.view().networkOnly()) {
            lines.add(Component.translatable("gui.vstorage.salvage.offline"));
        }
        for (SalvageSyncPayload.Warning warning : this.menu.view().warnings()) {
            lines.add(Component.translatable(
                    switch (warning.refusal()) {
                        case CONTENTS_WILL_BE_EMPTIED -> "gui.vstorage.salvage.contents_warning";
                        case ENCHANTMENTS_WILL_BE_REMOVED -> "gui.vstorage.salvage.grindstone_warning";
                        default -> "gui.vstorage.salvage.skipped";
                    },
                    warning.count(),
                    Component.translatable(warning.refusal().translationKey())));
            if (lines.size() >= 2) {
                break;
            }
        }
        int width = SalvageMenu.IMAGE_WIDTH - 2 * SalvageMenu.PANES_LEFT - 200;
        for (int line = 0; line < lines.size(); line++) {
            graphics.text(
                    this.font,
                    VSPanel.clip(this.font, lines.get(line), width),
                    SalvageMenu.PANES_LEFT,
                    SalvageMenu.BUTTON_TOP + 1 + line * 9,
                    // The design lab wanted refusals moved into the Outcome pane as danger rows. Half of that
                    // is right and is done — a refusal is drawn in danger colour now, on the queue row it
                    // belongs to. The other half is a straight reversal of a fix this screen already carries:
                    // these lines used to be in the outcome pane, stacked under the totals and cut off by
                    // whichever ran out of room first. They are a summary of the queue rather than a yield, and
                    // beside the button is where the player is about to look.
                    line == 0 && this.menu.view().networkOnly() ? VSPanel.WARN : VSPanel.DANGER,
                    false);
        }
    }

    /** The Automation tab: the switches on the left, the filter it needs on the right (§4.14). */
    private void drawAutomation(GuiGraphicsExtractor graphics, int localX, int localY) {
        SalvageSettings settings = this.menu.settings();
        int left = SalvageMenu.PANES_LEFT + 6;
        int top = SalvageMenu.LIST_TOP + 6;

        VSPanel.header(
                graphics,
                this.font,
                VSPanel.clip(this.font, Component.translatable("gui.vstorage.salvage.automation.title"), 82),
                SalvageMenu.PANES_LEFT,
                SalvageMenu.PANES_TOP + 3,
                82);

        // Between the − and + buttons, which is the only place a stepper's value belongs: reading it off the end
        // of the row means checking which of the two buttons you are about to press.
        Component threshold = Component.translatable("gui.vstorage.salvage.threshold", settings.threshold());
        graphics.text(
                this.font,
                threshold,
                left + 22 + (98 - this.font.width(threshold)) / 2,
                top + 53,
                VSPanel.LABEL,
                false);

        graphics.verticalLine(
                left + 150, SalvageMenu.LIST_TOP + 4, SalvageMenu.LIST_TOP + SalvageMenu.LIST_HEIGHT - 5,
                VSPanel.RULE);

        int filterLeft = FILTER_LEFT;
        int filterWidth = FILTER_WIDTH;
        ItemFilter filter = settings.filter();
        if (filter.isEmpty()) {
            graphics.text(
                    this.font,
                    VSPanel.clip(this.font, Component.translatable(filter.mode() == ItemFilter.Mode.WHITELIST
                            ? "gui.vstorage.salvage.filter.required" : "gui.vstorage.salvage.auto.empty_block_list"), filterWidth),
                    filterLeft,
                    top + AUTO_FILTER_Y,
                    VSPanel.WARN,
                    false);
        } else {
            List<ItemResource> entries = List.copyOf(filter.items());
            int visible = AUTO_FILTER_ROWS;
            this.filterScroll = VSPanel.clampScroll(this.filterScroll, entries.size(), visible);
            int rows = Math.min(visible, entries.size() - this.filterScroll);
            for (int row = 0; row < rows; row++) {
                ItemResource entry = entries.get(this.filterScroll + row);
                int y = top + AUTO_FILTER_Y + row * 18;
                this.item(graphics, entry, filterLeft, y);
                graphics.text(
                        this.font,
                        VSPanel.clip(this.font, entry.getHoverName(), filterWidth - 20),
                        filterLeft + 20,
                        y + 4,
                        VSPanel.LABEL,
                        false);
            }
            VSPanel.scrollbar(
                    graphics,
                    filterLeft + filterWidth - VSPanel.SCROLLBAR_WIDTH,
                    top + AUTO_FILTER_Y,
                    visible * 18,
                    entries.size(),
                    visible,
                    this.filterScroll);
        }

        graphics.text(
                this.font,
                VSPanel.clip(this.font, Component.translatable("gui.vstorage.salvage.auto.remove_hint"), filterWidth),
                filterLeft,
                top + 80,
                VSPanel.TEXT_DIM,
                false);

        var auto = this.menu.automationView();
        graphics.text(this.font, VSPanel.clip(this.font, Component.translatable("gui.vstorage.salvage.auto.ready_count",
                auto.ready()), 140), left, top + 92, VSPanel.TEXT_DIM, false);
        if (!auto.next().isEmpty()) {
            this.item(graphics, auto.next(), filterLeft, top + 96);
            graphics.text(this.font, VSPanel.clip(this.font, auto.next().getHoverName(), filterWidth - 20),
                    filterLeft + 20, top + 96, VSPanel.TEXT, false);
            Component yield = Component.empty();
            for (var returned : auto.yields()) yield = yield.copy().append(Component.literal(
                    (yield.getString().isEmpty() ? "" : ", ") + returned.amount() + "× ")).append(returned.resource().getHoverName());
            graphics.text(this.font, VSPanel.clip(this.font, yield, filterWidth - 20), filterLeft + 20,
                    top + 106, VSPanel.TEXT_DIM, false);
        }
        Component status = Component.translatable("gui.vstorage.salvage.auto.state."
                + auto.state().name().toLowerCase(java.util.Locale.ROOT));
        graphics.text(this.font, VSPanel.clip(this.font, status, SalvageMenu.IMAGE_WIDTH - 16),
                SalvageMenu.PANES_LEFT, SalvageMenu.BUTTON_TOP, auto.state() == vstorage.settings.SalvageAutoState.READY
                        ? VSPanel.GOOD : VSPanel.WARN, false);
        graphics.text(this.font, VSPanel.clip(this.font, Component.translatable("gui.vstorage.salvage.auto.processed",
                auto.progress().processed(), auto.progress().last().isEmpty() ? Component.literal("—")
                        : auto.progress().last().getHoverName()), SalvageMenu.IMAGE_WIDTH - 16),
                SalvageMenu.PANES_LEFT, SalvageMenu.BUTTON_TOP + 10, VSPanel.TEXT_DIM, false);
    }

    /**
     * The sentence an empty pane shows instead of being blank.
     *
     * <p>"Looks bland" and "isnt intuitive" are the same complaint about an empty grey rectangle: it is
     * indistinguishable from a broken one. Every pane in the mod now says what would appear in it.
     */
    private void emptyPane(GuiGraphicsExtractor graphics, int pane, String key) {
        graphics.text(
                this.font,
                VSPanel.clip(this.font, Component.translatable(key), paneWidth(pane) - 8),
                paneLeft(pane) + 4,
                SalvageMenu.LIST_TOP + 6,
                VSPanel.TEXT_DIM,
                false);
    }

    /**
     * The tooltips, drawn in screen space above everything.
     *
     * <p>Set from here rather than from the label pass because {@code setTooltipForNextFrame} positions the box
     * from raw mouse coordinates, and the label pass is inside vanilla's panel translation — a tooltip requested
     * there lands one panel offset away from the cursor. Which row is hovered was worked out during drawing and
     * stashed, so this pass does no hit-testing of its own and the two cannot disagree.
     */
    @Override
    public void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractTooltip(graphics, mouseX, mouseY);
        int localX = mouseX - this.leftPos;
        int localY = mouseY - this.topPos;
        if (this.menu.automationTab() && localY >= SalvageMenu.LIST_TOP + 90
                && localY < SalvageMenu.INVENTORY_TOP - 12
                && localX >= SalvageMenu.PANES_LEFT && localX < SalvageMenu.IMAGE_WIDTH - SalvageMenu.PANES_LEFT) {
            var auto = this.menu.automationView();
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("gui.vstorage.salvage.auto.state."
                    + auto.state().name().toLowerCase(java.util.Locale.ROOT)));
            if (!auto.next().isEmpty()) {
                lines.add(Component.translatable("gui.vstorage.salvage.auto.next", auto.next().getHoverName()));
                for (var yield : auto.yields()) lines.add(Component.translatable("gui.vstorage.salvage.tooltip.yield",
                        yield.amount(), yield.resource().getHoverName()));
            }
            for (var warning : auto.skipped()) lines.add(Component.translatable("gui.vstorage.salvage.skipped",
                    warning.count(), Component.translatable(warning.refusal().translationKey())));
            if (this.menu.settings().grind()) lines.add(Component.translatable("gui.vstorage.salvage.auto.grind_hint"));
            graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
        }
        // Above everything and outside the panel translation, which is where a dropdown drawn over the filter
        // list belongs. Before the early return, because the picker is not a tooltip: it stays up whether or
        // not the mouse is over a row.
        if (this.picker != null && this.picker.isOpen()) {
            this.picker.draw(
                    graphics,
                    mouseX,
                    mouseY,
                    this.leftPos + FILTER_LEFT,
                    this.pickerTop(),
                    FILTER_WIDTH);
        }
        if (this.hoveredSlot != null || this.hoveredPane < 0) {
            return;
        }

        List<Component> lines = new ArrayList<>();
        switch (this.hoveredPane) {
            case 0 -> {
                List<SalvageSyncPayload.Candidate> candidates = this.menu.view().candidates();
                if (this.hoveredRow >= candidates.size()) {
                    return;
                }
                SalvageSyncPayload.Candidate candidate = candidates.get(this.hoveredRow);
                this.itemTooltip(lines, candidate.resource());
                lines.add(Component.translatable(
                                "gui.vstorage.salvage.tooltip.durability", candidate.durabilityPercent())
                        .withStyle(net.minecraft.ChatFormatting.GRAY));
                lines.add(Component.translatable("gui.vstorage.salvage.tooltip.add")
                        .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            }
            case 1 -> {
                List<SalvageSyncPayload.Row> queue = this.menu.view().queue();
                if (this.hoveredRow >= queue.size()) {
                    return;
                }
                SalvageSyncPayload.Row entry = queue.get(this.hoveredRow);
                this.itemTooltip(lines, entry.resource());
                SalvageOutcome outcome = entry.outcome();
                if (outcome.allowed()) {
                    for (SalvageYield yield : outcome.everything()) {
                        lines.add(Component.translatable(
                                        "gui.vstorage.salvage.tooltip.yield",
                                        yield.amount(),
                                        yield.resource().getHoverName())
                                .withStyle(
                                        yield.scaled()
                                                ? net.minecraft.ChatFormatting.GRAY
                                                : net.minecraft.ChatFormatting.AQUA));
                    }
                } else {
                    // The full sentence, because the row itself may have had to clip it. A refusal a player
                    // cannot finish reading is not the legible refusal §4.14 asked for.
                    lines.add(Component.translatable(outcome.refusal().translationKey())
                            .withStyle(net.minecraft.ChatFormatting.GOLD));
                }
                lines.add(Component.translatable(
                                outcome.refusal() == SalvageRefusal.HAS_CONTENTS
                                        ? "gui.vstorage.salvage.tooltip.empty_it"
                                        : "gui.vstorage.salvage.tooltip.remove")
                        .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            }
            case 2 -> {
                List<SalvageYield> totals = this.menu.view().totals();
                if (this.hoveredRow >= totals.size()) {
                    return;
                }
                SalvageYield yield = totals.get(this.hoveredRow);
                this.itemTooltip(lines, yield.resource());
                lines.add(Component.translatable(
                                yield.scaled()
                                        ? "gui.vstorage.salvage.tooltip.scaled"
                                        : "gui.vstorage.salvage.tooltip.whole",
                                VSPanel.fullCount(yield.amount()))
                        .withStyle(
                                yield.scaled()
                                        ? net.minecraft.ChatFormatting.GRAY
                                        : net.minecraft.ChatFormatting.AQUA));
            }
            default -> {
                return;
            }
        }

        if (!lines.isEmpty()) {
            graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
        }
    }

    /** The item's own tooltip, so a damaged or enchanted candidate reads exactly as it does in a chest. */
    private void itemTooltip(List<Component> lines, ItemResource resource) {
        ItemStack stack = resource.toStack(1);
        if (this.minecraft == null) {
            lines.add(stack.getHoverName());
            return;
        }
        lines.addAll(getTooltipFromItem(this.minecraft, stack));
    }

    /** One line of "3 iron ingot, 1 stick", short enough for a queue row. */
    private static Component summary(SalvageOutcome outcome) {
        StringBuilder text = new StringBuilder();
        for (SalvageYield yield : outcome.everything()) {
            if (!text.isEmpty()) {
                text.append(", ");
            }
            text.append(yield.amount()).append(' ').append(yield.resource().getHoverName().getString());
            if (text.length() > 40) {
                break;
            }
        }
        return Component.literal(text.toString());
    }

    /** Panel-relative, because every caller is inside the label pass. */
    private void item(GuiGraphicsExtractor graphics, ItemResource resource, int x, int y) {
        ItemStack stack = resource.toStack(1);
        if (!stack.isEmpty()) {
            graphics.item(stack, x, y);
        }
    }

    /**
     * §9.3, §4.14 — the Automation tab's filter takes a dragged item.
     *
     * <p>Only on that tab: the Salvage and Uncraft tabs have no filter to write, and a zone that lit up over a
     * queue would be promising something the screen cannot do. The action is the same TOGGLE_FILTER payload the
     * inventory click sends, so a drag and a click cannot drift apart.
     */
    @Override
    public List<Zone> itemDropZones() {
        if (!this.menu.automationTab()) {
            return List.of();
        }
        return List.of(new Zone(
                new net.minecraft.client.renderer.Rect2i(
                        this.leftPos + SalvageMenu.PANES_LEFT,
                        this.topPos + SalvageMenu.LIST_TOP,
                        SalvageMenu.IMAGE_WIDTH - 2 * SalvageMenu.PANES_LEFT,
                        SalvageMenu.LIST_HEIGHT),
                resource -> ClientPacketDistributor.sendToServer(new SalvageActionPayload(
                        this.menu.containerId,
                        SalvageActionPayload.Action.TOGGLE_FILTER,
                        resource,
                        0))));
    }

    // ---------------------------------------------------------------- geometry

    private static int tabLeft(int index) {
        return SalvageMenu.PANES_LEFT + index * (SalvageMenu.TAB_WIDTH + 2);
    }

    private static int paneLeft(int pane) {
        return SalvageMenu.PANES_LEFT + pane * (SalvageMenu.PANE_WIDTH + SalvageMenu.PANE_GAP);
    }

    private static int paneWidth(int pane) {
        return pane == 2 ? SalvageMenu.OUTCOME_WIDTH : SalvageMenu.PANE_WIDTH;
    }

    private static int rowTop(int row) {
        return SalvageMenu.LIST_TOP + 1 + row * SalvageMenu.ROW_HEIGHT;
    }

    /** Which tab is under a panel-relative point, or −1. */
    private static int tabAt(int localX, int localY) {
        if (localY < SalvageMenu.TAB_TOP || localY >= SalvageMenu.TAB_TOP + SalvageMenu.TAB_HEIGHT) {
            return -1;
        }
        for (int index = 0; index < 3; index++) {
            int left = tabLeft(index);
            if (localX >= left && localX < left + SalvageMenu.TAB_WIDTH) {
                return index;
            }
        }
        return -1;
    }

    /** Which pane a panel-relative x falls in, or −1. */
    private static int paneAt(int localX, int localY) {
        if (localY < SalvageMenu.LIST_TOP || localY >= SalvageMenu.LIST_TOP + SalvageMenu.LIST_HEIGHT) {
            return -1;
        }
        for (int pane = 0; pane < 3; pane++) {
            int left = paneLeft(pane);
            if (localX >= left && localX < left + paneWidth(pane)) {
                return pane;
            }
        }
        return -1;
    }

    /** The visible row index a panel-relative y falls on, or −1. */
    private static int visibleRowAt(int localY) {
        if (localY < SalvageMenu.LIST_TOP + 1) {
            return -1;
        }
        int row = (localY - SalvageMenu.LIST_TOP - 1) / SalvageMenu.ROW_HEIGHT;
        return row >= 0 && row < SalvageMenu.VISIBLE_ROWS ? row : -1;
    }

    /**
     * Records the hover while drawing and answers whether this row has it.
     *
     * <p>One place decides it, during the pass that already knows the row's geometry, so the highlight the
     * player sees and the tooltip they get can never be about different rows.
     */
    private boolean markHover(int pane, int index, int localX, int localY, int row) {
        if (paneAt(localX, localY) != pane || visibleRowAt(localY) != row) {
            return false;
        }
        this.hoveredPane = pane;
        this.hoveredRow = index;
        return true;
    }

    /** Where the dropdown hangs, in screen coordinates. See {@link NetworkItemPicker#draw}. */
    private int pickerTop() {
        return this.topPos + SalvageMenu.LIST_TOP + 6 + AUTO_SEARCH_Y + PICKER_DROP_GAP;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        // Escape puts the dropdown away rather than closing the bench.
        if (this.picker != null && this.picker.keyPressed(event.key())) {
            return true;
        }
        // While the box has focus the keys are its own, or "e" closes the screen mid-word. Escape is the one
        // exception, so a box you clicked into is never a box you cannot leave.
        if (this.filterEntry != null
                && this.filterEntry.isFocused()
                && event.key() != org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            this.filterEntry.keyPressed(event);
            // Letters arrive through charTyped after keyPressed; EditBox returning false must not let the
            // container's inventory/hotbar/drop shortcuts consume the physical key first.
            return true;
        }
        return super.keyPressed(event);
    }

    // ---------------------------------------------------------------- clicking

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // The dropdown owns every click inside it: the list under it is the filter being edited, and a click
        // falling through would remove an entry the player was reaching past.
        if (this.picker != null
                && this.picker.click(
                        event.x(), event.y(), this.leftPos + FILTER_LEFT, this.pickerTop(), FILTER_WIDTH)) {
            return true;
        }
        if (this.filterEntry != null
                && this.filterEntry.isFocused()
                && !this.filterEntry.isMouseOver(event.x(), event.y())) {
            this.filterEntry.setFocused(false);
        }

        int x = (int) event.x() - this.leftPos;
        int y = (int) event.y() - this.topPos;

        if (this.menu.automationTab() && x >= FILTER_LEFT && x < FILTER_LEFT + FILTER_WIDTH) {
            int row = (y - SalvageMenu.LIST_TOP - 6 - AUTO_FILTER_Y) / 18;
            int relativeY = y - SalvageMenu.LIST_TOP - 6 - AUTO_FILTER_Y;
            if (relativeY >= 0 && row < AUTO_FILTER_ROWS) {
                var items = this.menu.settings().filter().items();
                int index = this.filterScroll + row;
                if (index < items.size()) {
                    ClientPacketDistributor.sendToServer(new SalvageActionPayload(this.menu.containerId,
                            SalvageActionPayload.Action.TOGGLE_FILTER, items.get(index), 0));
                    return true;
                }
            }
        }

        int tab = tabAt(x, y);
        if (tab >= 0) {
            this.selectTab(tab);
            return true;
        }

        if (!this.menu.automationTab()) {
            int pane = paneAt(x, y);
            int row = visibleRowAt(y);
            if (pane >= 0 && row >= 0 && this.clickRow(pane, row, event.button() == 1)) {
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
    private boolean clickRow(int pane, int row, boolean rightClick) {
        if (pane == 0) {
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

        if (pane == 1) {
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
                    entry.outcome().refusal() == SalvageRefusal.HAS_CONTENTS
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
        int step = deltaY > 0 ? -1 : 1;

        if (this.menu.automationTab()) {
            if (y >= SalvageMenu.LIST_TOP && y < SalvageMenu.LIST_TOP + SalvageMenu.LIST_HEIGHT) {
                this.filterScroll = VSPanel.clampScroll(
                        this.filterScroll + step, this.menu.settings().filter().items().size(), AUTO_FILTER_ROWS);
                return true;
            }
            return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
        }

        int pane = paneAt(x, y);
        if (pane == 0) {
            this.candidateScroll = VSPanel.clampScroll(
                    this.candidateScroll + step,
                    this.menu.view().candidates().size(),
                    SalvageMenu.VISIBLE_ROWS);
            return true;
        }
        if (pane == 1) {
            this.queueScroll = VSPanel.clampScroll(
                    this.queueScroll + step, this.menu.view().queue().size(), SalvageMenu.VISIBLE_ROWS);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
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
}
