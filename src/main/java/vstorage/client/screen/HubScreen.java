package vstorage.client.screen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.ChatFormatting;
import net.minecraft.util.Mth;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import vstorage.menu.HubMenu;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.PackedPos;
import vstorage.network.payload.ClusterSettingsPayload;
import vstorage.network.payload.FlowQueryPayload;
import vstorage.network.payload.GroupEditPayload;
import vstorage.network.payload.FlowResultPayload;
import vstorage.network.payload.SetReservePayload;
import vstorage.network.sync.ClusterInfo;
import vstorage.network.sync.FlowEntry;
import vstorage.network.sync.GroupInfo;
import vstorage.network.sync.NetworkDiagnostics;
import vstorage.network.sync.NetworkItemEntry;
import vstorage.routing.ClusterMode;
import vstorage.routing.ExtractStrategy;
import vstorage.settings.ClusterSettings;
import vstorage.settings.ItemFilter;
import vstorage.settings.HubClusterLayout;

/**
 * The Hub screen (OVERVIEW §6) — the mod's one configuration surface.
 *
 * <p>All six tabs of §6 are here: the Map, Flow, the Priority ladder, Reserves, Groups and Diagnostics.
 *
 * <p>The three tabs live in one class because they share the frame, the selection and the send-an-edit path,
 * and splitting them would mean passing all three back and forth. Each has its own section below.
 */
public class HubScreen extends AbstractContainerScreen<HubMenu> implements ItemDropTarget {
    /**
     * The band at the top of the Groups tab that names the cluster "Assign by type" will read.
     *
     * <p>That verb has always acted on whichever cluster was last clicked on the Map or the Priority ladder, and
     * the Groups tab showed no sign of which one that was — so pressing it was a guess. Naming it here, with the
     * picker's arrows beside it, is the other half of round 4's "no need to open the priotiy tab to select a
     * cluster": the tab both says what it will do and lets you change it.
     */
    private static final int GROUP_HEADER = 18;

    /** The band at the top of the Reserves tab that the add-by-search box occupies. */
    private static final int RESERVE_HEADER = 18;

    /** The tab strip's height. Its bottom edge is CONTENT_Y, so the selected tab merges into the panel. */
    private static final int TAB_HEIGHT = 16;

    private static final int CONTENT_X = 8;
    private static final int CONTENT_Y = 34;
    private static final int CONTENT_WIDTH = HubMenu.IMAGE_WIDTH - 16;
    /**
     * Short enough to leave the button strip its own row above the player inventory.
     *
     * <p>The strip used to sit at {@code CONTENT_Y + CONTENT_HEIGHT + 2}, which was on top of the inventory's
     * first row — invisible while there was one button in the corner, obvious the moment the Groups tab put
     * four across the panel. Buttons that overlap slots are worse than a shorter list: you cannot click either.
     */
    private static final int CONTENT_HEIGHT = 136;

    private static final int ROW_HEIGHT = 16;

    /**
     * The Priority ladder's rows, which are two lines rather than one (§6, tab 2).
     *
     * <p>A cluster's row used to be a name, two priorities, a count, a bar and a mode — and the three things
     * that say what the cluster actually <em>is</em> (how many containers, how many item types, how full in
     * slots) were in a tooltip. A tooltip is where you put what somebody might want; the ladder is a list whose
     * whole job is comparing clusters, and you cannot compare things you have to hover one at a time.
     *
     * <p>It costs visible rows: seven instead of eight at this height. That is the trade the reference layout
     * makes and it is the right way round — a screen that shows eight rows you have to hover is showing one
     * row, eight times.
     */
    private static final int LADDER_ROW_HEIGHT = 22;

    /** The button strip's own row: below the content, above the inventory label, overlapping neither. */
    private static final int BUTTON_ROW_Y = CONTENT_Y + CONTENT_HEIGHT + 3;

    /** Height of the Filter tab's header: the cluster's name, its mode, and the entry box. */
    /**
     * How far down the per-cluster tab the filter's own entry list starts.
     *
     * <p>Deeper than it was: the tab grew the four settings §5.4 promises and nothing could reach until the
     * August audit — sticky, the capacity guard, void overflow and the extract strategy — and they need a line
     * of their own above the list.
     */
    private static final int FILTER_HEADER = HubClusterLayout.LIST_Y;

    /** How long a void-overflow chip stays armed. Two seconds: long enough to mean it, short enough to lapse. */
    private static final int VOID_ARM_TICKS = 40;

    /** Height of the Flow tab's restated question, above its list of clusters. */
    private static final int FLOW_HEADER = 22;

    /** How far apart the ladder spaces priorities when it renumbers. Room to hand-edit between two rows. */
    private static final int PRIORITY_STEP = 5;

    // The reserve stepper, in content-relative pixels. Shared by the drawing and the hit test so the two
    // cannot drift.
    /** Green for "inside the budget", amber for "look at this" — the tab's only two verdicts. */
    private static final int OK_COLOUR = 0xFF7BC46C;

    private static final int WARN_COLOUR = 0xFFE0A030;

    /** Copper, for a number this screen worked out rather than one the player set. See {@link Axis#MIRRORED}. */
    private static final int DERIVED_COLOUR = 0xFFC87A45;

    /**
     * The Priority ladder's stepper pair, which brackets the two priority numbers rather than sitting out at
     * the right-hand end like the Reserves table's does (§6, tab 2).
     *
     * <p>Round 4's row 95 was "no increase decrease buttons": the ladder could only be reordered by dragging,
     * which renumbers every row, so nudging one cluster from 20 to 25 was not expressible at all. The obvious
     * place for the buttons was beside the Reserves tab's {@link #MINUS_X}/{@link #PLUS_X}, and it is the wrong
     * one — at this width those land on top of the mode label. Putting them around the numbers they edit is both
     * clearer and free of collisions, and it is where a player looks when they want to change a number.
     */
    private static final int LADDER_MINUS_X = 3;

    /**
     * The cluster picker's two arrows, on any tab that acts on one cluster (§6, tabs 5 and 7).
     *
     * <p>Round 4: "no need to open the priotiy tab to select a cluster". Which cluster the Filter and Groups
     * tabs edit was only settable from the Map or the Priority ladder, so configuring one barrel's filter meant
     * three tab switches — pick it there, come back, edit, and repeat for the next one. The arrows step through
     * the same ordered ladder those tabs already show, and the tab adopts the first cluster on its own rather
     * than opening on "pick one", because "pick one" is a screen refusing to start.
     */
    private static final int PICKER_PREV_X = CONTENT_WIDTH - 46;

    private static final int PICKER_NEXT_X = CONTENT_WIDTH - 14;

    private static final int PICKER_ARROW_WIDTH = 12;

    /**
     * The item picker's button, and the width both entry boxes give up for it (§6, R4.6).
     *
     * <p>Fourteen rather than vanilla's sixteen: the boxes are twelve pixels tall and a sixteen-pixel button
     * beside the Reserves box would overlap the rule under it, which is the collision the Salvage Bench's
     * headers made in the same round.
     */
    private static final int PICKER_BUTTON_WIDTH = 14;

    /** How far below an entry box the dropdown's top edge sits: clear of the box's own baseline. */
    private static final int PICKER_DROP_GAP = 13;

    private static final int LADDER_PLUS_X = 49;

    /** The ladder's columns, past the steppers: the name and its second line, the fill bar, the mode. */
    private static final int LADDER_NAME_X = 62;

    private static final int LADDER_BAR_X = CONTENT_WIDTH - 108;

    private static final int LADDER_BAR_WIDTH = 40;

    private static final int LADDER_MODE_X = CONTENT_WIDTH - 62;

    private static final int MINUS_X = CONTENT_WIDTH - 68;
    private static final int PLUS_X = CONTENT_WIDTH - 30;
    private static final int STEPPER_WIDTH = 10;

    /**
     * Which priority the ladder is ordering and rewriting (§6, tab 2).
     *
     * <p>§5.2 makes insert and extract independent fields, so a ladder that can only write one of them can
     * only express half of what the mod does — "drawers first to fill, shulkers last to empty" needs both. A
     * second scrolling list would have doubled the screen; one ladder with a switch says the same thing and
     * keeps the drag gesture identical.
     */
    private enum Axis {
        INSERT("gui.vstorage.hub.axis.insert"),
        EXTRACT("gui.vstorage.hub.axis.extract"),
        LINKED("gui.vstorage.hub.axis.linked"),

        /**
         * Insert as written, extract as its negation (§5.1, §5.2).
         *
         * <p>Asked for in round 4: <i>"priority auto reverse value import/export toggle (so if import is 10
         * export is -10)"</i>, and the reason it earns a place on this button is the reason the user gave for
         * it: <i>"if you have a cluster that holds a set item and it overflows, why take items from the correct
         * to store cluster if it would be better to empty the overflow first"</i>.
         *
         * <p>That is the whole argument. The cluster you most want a stack to land in is the one you least want
         * it taken out of, and the overflow chest that receives last should be drained first. §5.2 makes insert
         * and extract independent precisely so that shape can be expressed, and until now expressing it meant
         * two passes over the same ladder with the axis flipped in between. Mirrored makes it one drag, and the
         * sign carries the meaning: positive is eager, negative is reluctant.
         *
         * <p>Mirrored around zero rather than around the ladder's own middle, which was the alternative. Zero is
         * a fixed point a player can reason about; the middle of the ladder moves every time a cluster is added,
         * so the same drag would mean something different next week.
         */
        MIRRORED("gui.vstorage.hub.axis.mirrored");

        private final String translationKey;

        Axis(String translationKey) {
            this.translationKey = translationKey;
        }

        boolean writesInsert() {
            return this != EXTRACT;
        }

        boolean writesExtract() {
            return this != INSERT;
        }

        /**
         * Whether the extract number is <em>derived</em> rather than typed.
         *
         * <p>Only the mirrored axis derives one, and the ladder draws a derived number in a different colour so
         * it reads as computed rather than as something the player set. A number that changes when you edit a
         * different number, drawn identically to one that does not, is the screen keeping a secret.
         */
        boolean derivesExtract() {
            return this == MIRRORED;
        }

        /**
         * Writes an absolute priority, however this axis means it.
         *
         * <p>One method rather than two {@code writes*} booleans at every call site, because mirrored is the
         * first axis where the two numbers are not the same number: a caller that tested the booleans and then
         * assigned the same value to both would silently turn mirrored into linked.
         */
        ClusterSettings write(ClusterSettings settings, int value) {
            return switch (this) {
                case INSERT -> settings.withInsertPriority(value);
                case EXTRACT -> settings.withExtractPriority(value);
                case LINKED -> settings.withInsertPriority(value).withExtractPriority(value);
                case MIRRORED -> settings.withInsertPriority(value).withExtractPriority(-value);
            };
        }

        /**
         * Nudges by a signed step, however this axis means it.
         *
         * <p>Mirrored nudges the insert number and re-derives extract from the result, rather than nudging both
         * by the same delta — which would drift the two apart the moment a cluster's extract had been set by
         * hand under a different axis.
         */
        ClusterSettings nudge(ClusterSettings settings, int delta) {
            return switch (this) {
                case INSERT -> settings.withInsertPriority(settings.insertPriority() + delta);
                case EXTRACT -> settings.withExtractPriority(settings.extractPriority() + delta);
                case LINKED -> settings
                        .withInsertPriority(settings.insertPriority() + delta)
                        .withExtractPriority(settings.extractPriority() + delta);
                case MIRRORED -> this.write(settings, settings.insertPriority() + delta);
            };
        }

        /** The number the ladder sorts by. LINKED and MIRRORED both sort by insert, which is what they write. */
        int of(ClusterSettings settings) {
            return this == EXTRACT ? settings.extractPriority() : settings.insertPriority();
        }
    }

    /** Which tabs exist so far. */
    private enum Tab {
        MAP("gui.vstorage.hub.tab.map", "clusters"),
        FLOW("gui.vstorage.hub.tab.flow", "priority"),
        PRIORITY("gui.vstorage.hub.tab.priority", "priority"),
        RESERVES("gui.vstorage.hub.tab.reserves", "reserves"),
        FILTER("gui.vstorage.hub.tab.filter", "filters"),
        GROUPS("gui.vstorage.hub.tab.groups", "groups"),
        DIAGNOSTICS("gui.vstorage.hub.tab.diagnostics", "diagnostics");

        private final String translationKey;

        /**
         * The manual chapter this tab is about (§11).
         *
         * <p>On the tab rather than in a switch beside the help button, so a tab added without a chapter is a
         * compile error instead of a button that quietly opens the wrong page. Flow shares Priority's chapter
         * because it is the same subject read from the other end: the ladder decides, and Flow explains what it
         * decided.
         */
        private final String chapter;

        Tab(String translationKey, String chapter) {
            this.translationKey = translationKey;
            this.chapter = chapter;
        }
    }

    private Tab tab = Tab.MAP;

    /** The ladder, ordered as it is drawn. Rebuilt when the sync revision moves. */
    private List<ClusterInfo> ladder = List.of();

    private long viewRevision = Long.MIN_VALUE;
    /**
     * The cluster whose void-overflow chip is armed, and for how much longer.
     *
     * <p>Client-only, and forgotten on a tab change or a different cluster being inspected: an armed
     * confirmation is about the chip in front of you, not a decision that follows you around the screen.
     */
    private long voidArmed;

    private int voidArmedTicks;

    private int scrollRow;

    /** Multi-select for bulk edits (§6, tab 2), by link position so it survives a resend. */
    private final LongSet selected = new LongOpenHashSet();

    private long inspected = Long.MIN_VALUE;

    /** The row being dragged, or {@link Long#MIN_VALUE}. Drag-to-reorder is the ladder's whole interaction. */
    private long dragging = Long.MIN_VALUE;

    private int dragRow;

    /** Which direction the Flow tab asks about: false is "where does it go", true is "where does it come from". */
    private boolean flowExtract;

    /** Ticks the screen has been open, for the Flow tab's pulse on a chosen cluster. */
    private int animation;

    private Axis axis = Axis.INSERT;

    /** The group the Groups tab's buttons act on, or empty. Kept by name, which is a group's identity. */
    private String selectedGroup = ClusterSettings.NO_GROUP;

    private @Nullable EditBox filterEntry;

    /** Section 6 tab 4's "add one by search", which round 4 found missing. */
    private @Nullable EditBox reserveEntry;

    /**
     * §6 — "what does this network hold", as a dropdown under whichever of those two boxes is showing.
     *
     * <p>One picker rather than one per tab, for the same reason there is one {@link EditBox} per box and not one
     * per tab: the thing that differs between the Filter tab and the Reserves tab is what a click <em>does</em>
     * with the item, which {@link #pickItem} decides at the moment of the click. Two pickers would be two
     * subscriptions to the same list.
     */
    private @Nullable NetworkItemPicker picker;

    /** The two buttons that open it — one per box, because only one box is ever on screen. */
    private @Nullable Button filterPickerButton;

    private @Nullable Button reservePickerButton;

    /**
     * Where each tab sits, worked out once in {@link #layOutTabs}.
     *
     * <p>The tabs used to be seven ordinary {@link Button}s, which is why round 4 called this screen's tabs
     * unclear: a vanilla button looks exactly the same whether it is the one you are looking at or not, so the
     * strip was seven identical grey rectangles with nothing saying which was open. They are drawn now, by
     * {@link VSPanel#tab}, where the selected one loses its bottom edge and becomes continuous with the panel
     * below it - vanilla's own creative-inventory trick, and the only thing that makes a tab strip readable
     * without colour. Drawing them means owning their geometry and their clicks, which is what these are for.
     */
    private int[] tabX = new int[0];

    private int[] tabWidth = new int[0];

    private @Nullable Button unassignSelectedButton;
    private @Nullable Button bulkModeButton;
    private @Nullable Button axisButton;
    private @Nullable Button newGroupButton;
    private @Nullable Button assignSelectedButton;
    private @Nullable Button assignTypeButton;
    private @Nullable Button deleteGroupButton;

    // Map tab view state.
    /** Whether the map has been fitted to the network it is drawing. Reset when the network changes shape. */
    private boolean mapFitted;

    private float mapZoom = 1.0F;
    private float mapPanX;
    private float mapPanZ;
    private boolean panning;

    public HubScreen(HubMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, HubMenu.IMAGE_WIDTH, HubMenu.IMAGE_HEIGHT);
        this.inventoryLabelY = HubMenu.INVENTORY_TOP - 11;
        this.inventoryLabelX = HubMenu.INVENTORY_LEFT;
    }

    @Override
    protected void init() {
        super.init();
        // §11 — "every screen has a '?' that opens the relevant page". Top-right, clear of the title, and it
        // comes back here when closed.
        //
        // The chapter follows the open tab rather than being fixed. It used to name "diagnostics" from all seven
        // tabs, which is the last chapter in the book — round 4 read that back as "opens last page", and it was
        // right: a seven-tab screen with one help page is a screen whose help button is decoration.
        this.addRenderableWidget(VSPanel.helpButton(
                this, this.leftPos + this.imageWidth - 18, this.topPos + 5, () -> this.tab.chapter));

        this.layOutTabs();

        int buttonY = this.topPos + BUTTON_ROW_Y;
        this.bulkModeButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.hub.bulk_mode"), button -> this.bulkCycleMode())
                .bounds(this.leftPos + HubMenu.IMAGE_WIDTH - 88, buttonY, 80, 16)
                .build());
        this.axisButton = this.addRenderableWidget(Button.builder(
                        this.axisLabel(), button -> this.cycleAxis())
                .bounds(this.leftPos + CONTENT_X, buttonY, 96, 16)
                .build());

        // The Groups tab's four verbs. They live on the same strip as the ladder's bulk button and are shown
        // per tab rather than always: a button that does nothing on the tab you are looking at is noise.
        int groupButtonWidth = (CONTENT_WIDTH - 8) / 5;
        int groupButtonX = this.leftPos + CONTENT_X;
        this.newGroupButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.hub.group.new"), button -> this.createGroup())
                .bounds(groupButtonX, buttonY, groupButtonWidth, 16)
                .build());
        groupButtonX += groupButtonWidth + 2;
        this.assignSelectedButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.hub.group.assign"), button -> this.assignSelected())
                .bounds(groupButtonX, buttonY, groupButtonWidth, 16)
                .build());
        groupButtonX += groupButtonWidth + 2;
        this.assignTypeButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.hub.group.assign_type"), button -> this.assignByType())
                .bounds(groupButtonX, buttonY, groupButtonWidth, 16)
                .build());
        groupButtonX += groupButtonWidth + 2;
        // Round 4's row 99, "cant unnasign". Assigning was three buttons and the only way back out of a group
        // was to delete the group itself — which releases every member, so "take this one chest out" meant
        // dismantling the group and rebuilding it. The verb was simply missing; the settings record has had
        // withGroup(NO_GROUP) all along.
        this.unassignSelectedButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.hub.group.unassign"), button -> this.unassignSelected())
                .bounds(groupButtonX, buttonY, groupButtonWidth, 16)
                .build());
        groupButtonX += groupButtonWidth + 2;
        this.deleteGroupButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.vstorage.hub.group.delete"), button -> this.deleteGroup())
                .bounds(groupButtonX, buttonY, groupButtonWidth, 16)
                .build());

        // §6, R4.6 — the item picker, and the two boxes give up fourteen pixels each for the button that opens
        // it. Both boxes shrink rather than only the one being worked on, because the picker is the same
        // affordance on both tabs and a control that moves between tabs has to be looked for.
        this.picker = new NetworkItemPicker(
                this.menu,
                this.font,
                this::pickItem,
                // The Filter tab's box is the lower of the two, so its dropdown has the least room: measured
                // down to the inventory's label, which is the first thing under the panel worth not covering.
                (HubMenu.INVENTORY_TOP - 12) - (CONTENT_Y + HubClusterLayout.SEARCH_Y + PICKER_DROP_GAP));

        this.filterEntry = new EditBox(
                this.font,
                this.leftPos + CONTENT_X + 6,
                this.topPos + CONTENT_Y + HubClusterLayout.SEARCH_Y,
                CONTENT_WIDTH - 12 - PICKER_BUTTON_WIDTH - 2,
                14,
                Component.translatable("gui.vstorage.hub.filter.add"));
        this.filterEntry.setBordered(true);
        this.filterEntry.setMaxLength(64);
        this.filterEntry.setHint(Component.translatable("gui.vstorage.hub.filter.add"));
        // The picker filters on the client against a list it already holds, so this costs a string compare per
        // keystroke and never a packet (§10).
        this.filterEntry.setResponder(this::onEntryTyped);
        this.addRenderableWidget(this.filterEntry);
        this.filterPickerButton = this.addRenderableWidget(this.pickerButton(
                this.topPos + CONTENT_Y + HubClusterLayout.SEARCH_Y - 1));

        // Round 4's row 98, "there is no add by search". §6 tab 4 has always said reserves are added "by
        // search"; what existed was clicking an item in your own inventory, which is a fine gesture and cannot
        // reach an item you do not happen to be carrying — which for a floor you are setting *because* you keep
        // running out is most of the time. One box serves both tabs rather than two boxes serving one each: the
        // Filter tab's own history (see select()) is why there is exactly one EditBox on this screen.
        this.reserveEntry = new EditBox(
                this.font,
                this.leftPos + CONTENT_X + 6,
                this.topPos + CONTENT_Y + 4,
                CONTENT_WIDTH - 12 - PICKER_BUTTON_WIDTH - 2,
                12,
                Component.translatable("gui.vstorage.hub.reserves.add"));
        this.reserveEntry.setBordered(false);
        this.reserveEntry.setMaxLength(64);
        this.reserveEntry.setHint(Component.translatable("gui.vstorage.hub.reserves.add"));
        this.reserveEntry.setResponder(this::onEntryTyped);
        this.addRenderableWidget(this.reserveEntry);
        this.reservePickerButton = this.addRenderableWidget(this.pickerButton(this.topPos + CONTENT_Y + 3));

        this.updateButtonVisibility();
    }

    /**
     * Switches tab.
     *
     * <p>It used to build a <em>new</em> {@link EditBox} here and add it as another widget, which is what killed
     * the Filter tab in the first test round: every tab switch left the previous box behind, still visible and
     * still on top, so after a few switches a stack of invisible-but-live text fields swallowed every click on
     * the panel and nothing on the tab could be pressed. Visibility was only ever updated on the newest one.
     *
     * <p>There is exactly one box, built in {@link #init()}, and switching tab shows or hides it.
     */
    private void select(Tab target) {
        // An armed void-overflow confirmation does not survive leaving the tab: it is about the chip in front of
        // you, and a click waiting on another tab would be a promise the player cannot see they made.
        this.disarmVoid();
        // The picker is a list of candidates for the box it hangs under, so it goes away with the box. Left open
        // it would hang over the next tab, filtered by text that tab's box no longer holds.
        if (this.picker != null) {
            this.picker.close();
            this.picker.setQuery("");
        }
        this.tab = target;
        this.scrollRow = 0;
        if (this.filterEntry != null) {
            // A half-typed entry belongs to the tab it was typed on, not to the next one.
            this.filterEntry.setValue("");
            this.filterEntry.setFocused(false);
        }
        if (this.reserveEntry != null) {
            this.reserveEntry.setValue("");
            this.reserveEntry.setFocused(false);
        }
        this.updateButtonVisibility();
    }

    /** Only the current tab's verbs are on screen; the rest are hidden rather than greyed. */
    private void updateButtonVisibility() {
        if (this.bulkModeButton == null) {
            return;
        }
        this.bulkModeButton.visible = this.tab == Tab.PRIORITY;
        this.axisButton.visible = this.tab == Tab.PRIORITY;
        boolean groups = this.tab == Tab.GROUPS;
        this.newGroupButton.visible = groups;
        if (this.filterEntry != null) {
            this.filterEntry.visible = this.tab == Tab.FILTER;
            if (!this.filterEntry.visible) {
                this.filterEntry.setFocused(false);
            }
        }
        this.assignSelectedButton.visible = groups;
        this.assignTypeButton.visible = groups;
        this.deleteGroupButton.visible = groups;
        if (this.unassignSelectedButton != null) {
            this.unassignSelectedButton.visible = groups;
        }
        if (this.reserveEntry != null) {
            this.reserveEntry.visible = this.tab == Tab.RESERVES;
            if (!this.reserveEntry.visible) {
                this.reserveEntry.setFocused(false);
            }
        }
        // Each picker button belongs to its box and is shown with it. A button whose box is hidden would open a
        // dropdown anchored to nothing.
        if (this.filterPickerButton != null) {
            this.filterPickerButton.visible = this.tab == Tab.FILTER;
        }
        if (this.reservePickerButton != null) {
            this.reservePickerButton.visible = this.tab == Tab.RESERVES;
        }
    }

    /**
     * The tab strip's geometry: each tab sized to its own label, then sharing out what is left.
     *
     * <p>Label widths share the bounded strip. Wide fonts or translations contract the tabs rather than pushing
     * the last ones outside the Hub; VSPanel clips their labels and hover reveals the complete name.
     *
     * <p>The strip's bottom edge is {@link #CONTENT_Y} exactly, because that is what lets the selected tab merge
     * into the panel below it. A gap of even one pixel there turns the effect back into "a rectangle above a
     * rectangle", which is what it was.
     */
    private void layOutTabs() {
        Tab[] tabs = Tab.values();
        this.tabX = new int[tabs.length];
        this.tabWidth = new int[tabs.length];

        int gap = 2;
        for (int i = 0; i < tabs.length; i++) {
            this.tabWidth[i] = this.font.width(Component.translatable(tabs[i].translationKey)) + 10;
        }
        this.tabWidth = vstorage.settings.TabWidths.fit(this.tabWidth,
                CONTENT_WIDTH - gap * (tabs.length - 1), 24);

        int x = CONTENT_X;
        for (int i = 0; i < tabs.length; i++) {
            this.tabX[i] = x;
            x += this.tabWidth[i] + gap;
        }
    }

    /** Panel-relative, because it is called from the label pass and from the click handler alike. */
    private int tabAt(int localX, int localY) {
        if (localY < CONTENT_Y - TAB_HEIGHT || localY >= CONTENT_Y) {
            return -1;
        }
        for (int i = 0; i < this.tabX.length; i++) {
            if (localX >= this.tabX[i] && localX < this.tabX[i] + this.tabWidth[i]) {
                return i;
            }
        }
        return -1;
    }

    private void drawTabs(GuiGraphicsExtractor graphics, int localX, int localY) {
        Tab[] tabs = Tab.values();
        int hovered = this.tabAt(localX, localY);
        for (int i = 0; i < tabs.length && i < this.tabX.length; i++) {
            VSPanel.tab(
                    graphics,
                    this.font,
                    Component.translatable(tabs[i].translationKey),
                    this.tabX[i],
                    CONTENT_Y - TAB_HEIGHT,
                    this.tabWidth[i],
                    TAB_HEIGHT,
                    tabs[i] == this.tab,
                    hovered == i);
        }
    }

    /**
     * Puts every cluster selected in the Priority ladder back into no group at all (section 6, tab 5).
     *
     * <p>Round 4's row 99, "cant unnasign". Assigning was three buttons and the only way out of a group was to
     * delete the group itself - which releases every member, so "take this one chest out" meant dismantling the
     * group and rebuilding it. The verb was simply missing; the settings record has had withGroup(NO_GROUP) all
     * along.
     */
    private void unassignSelected() {
        for (ClusterInfo info : this.ladder) {
            if (this.selected.contains(info.linkPos())
                    && !info.settings().group().equals(ClusterSettings.NO_GROUP)) {
                this.send(info, info.settings().withGroup(ClusterSettings.NO_GROUP));
            }
        }
    }

    /**
     * "Reserve this item", from a typed id (section 6 tab 4, section 5.3).
     *
     * <p>Round 4's row 98, "there is no add by search". The spec has always said reserves are added by search;
     * what existed was clicking an item in your own inventory, which is a good gesture and cannot reach an item
     * you are not carrying - which, for a floor you are setting because you keep running out of something, is
     * most of the time.
     *
     * <p>A default floor of one stack, the same amount the click gesture uses. The steppers are on the row
     * itself, so the box's job is reaching the item rather than choosing the number in the same gesture.
     */
    private void addReserveEntry(String raw) {
        String text = raw.trim();
        if (text.isEmpty()) {
            return;
        }
        Identifier id = Identifier.tryParse(text.contains(":") ? text : "minecraft:" + text);
        Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            return;
        }
        ItemStack stack = new ItemStack(item);
        ClientPacketDistributor.sendToServer(new SetReservePayload(
                this.menu.containerId, ItemResource.of(stack), stack.getMaxStackSize()));
        if (this.reserveEntry != null) {
            this.reserveEntry.setValue("");
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (this.voidArmedTicks > 0) {
            this.voidArmedTicks--;
        }
        this.animation++;
        if (this.viewRevision != this.menu.clientRevision()) {
            boolean first = this.viewRevision == Long.MIN_VALUE;
            this.viewRevision = this.menu.clientRevision();
            this.rebuildLadder();
            if (first) {
                // Fit once, on the first packet — the network's shape is only known then. Later syncs leave
                // the view alone, because a map that re-zoomed under a player's hand every time a chest
                // changed would be unusable.
                this.mapFitted = false;
            }
        }
    }

    /** The ladder order: the edited priority descending, then link position so equal rows never swap places. */
    private void rebuildLadder() {
        List<ClusterInfo> rows = new ArrayList<>(this.menu.clusters());
        rows.sort(Comparator.comparingInt((ClusterInfo info) -> this.axis.of(info.settings()))
                .reversed()
                .thenComparingLong(ClusterInfo::linkPos));
        this.ladder = rows;
        this.scrollRow = Math.min(
                this.scrollRow, Math.max(0, rows.size() - CONTENT_HEIGHT / LADDER_ROW_HEIGHT));
    }

    // ----------------------------------------------------------------- drawing

    /**
     * Two cards, not one panel (§7).
     *
     * <p>The Hub's card ends where its button strip does; the player's inventory is a card of its own, nine
     * slots wide. As one panel the bottom third of this screen was an inventory strip floating in 138 pixels of
     * empty grey, because a 320-pixel panel and a 162-pixel inventory cannot both be the right width.
     */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        super.extractBackground(graphics, mouseX, mouseY, partial);
        VSPanel.panel(graphics, this.leftPos, this.topPos, this.imageWidth, HubMenu.CARD_HEIGHT);
        VSPanel.inset(
                graphics,
                this.leftPos + CONTENT_X,
                this.topPos + CONTENT_Y,
                CONTENT_WIDTH,
                CONTENT_HEIGHT);
        InventoryCard.draw(
                graphics,
                this.font,
                this.playerInventoryTitle,
                this.leftPos + HubMenu.INVENTORY_CARD_LEFT,
                this.topPos + HubMenu.CARD_HEIGHT + vstorage.settings.TerminalGeometry.GAP,
                HubMenu.CARD_PAD);
        for (Slot slot : this.menu.slots) {
            VSPanel.slot(graphics, this.leftPos + slot.x, this.topPos + slot.y);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        // The inventory's label belongs to its own card and is drawn with it, in the background pass — this
        // pass is scissored to the Hub's content well a few lines below, which would clip it away.
        graphics.text(this.font, this.title, this.titleLabelX, this.titleLabelY, VSPanel.LABEL, false);

        this.drawTabs(graphics, mouseX - this.leftPos, mouseY - this.topPos);

        // Panel-local coordinates, not screen coordinates: enableScissor transforms its rectangle by the
        // current pose, and inside extractLabels the pose is already translated to the panel's corner. Passing
        // screen coordinates here translated them a second time and clipped every tab's content away entirely.
        graphics.enableScissor(
                CONTENT_X + 1,
                CONTENT_Y + 1,
                CONTENT_X + CONTENT_WIDTH - 1,
                CONTENT_Y + CONTENT_HEIGHT - 1);
        if (this.menu.hasSynced() && this.menu.clientStatus() != NetworkStatus.ACTIVE) {
            // Nothing on any tab means anything without one hub: there is no owner to configure, and every
            // edit path is refused server-side anyway. Saying so once, in the middle of the panel, beats five
            // tabs of blank.
            graphics.centeredText(
                    this.font,
                    Component.translatable(
                            this.menu.clientStatus() == NetworkStatus.HUB_CONFLICT
                                    ? "gui.vstorage.empty.conflict"
                                    : "gui.vstorage.empty.no_hub"),
                    CONTENT_X + CONTENT_WIDTH / 2,
                    CONTENT_Y + CONTENT_HEIGHT / 2,
                    VSPanel.LABEL);
            graphics.disableScissor();
            return;
        }

        switch (this.tab) {
            case MAP -> this.drawMap(graphics, mouseX, mouseY);
            case PRIORITY -> this.drawLadder(graphics, mouseX, mouseY);
            case RESERVES -> this.drawReserves(graphics, mouseX, mouseY);
            case FLOW -> this.drawFlow(graphics);
            case GROUPS -> this.drawGroups(graphics, mouseX, mouseY);
            case FILTER -> this.drawFilter(graphics, mouseX, mouseY);
            case DIAGNOSTICS -> this.drawDiagnostics(graphics);
        }
        graphics.disableScissor();
    }

    // ------------------------------------------------------------ tab 1 — Map

    /**
     * A live 2D map of the network (§6, tab 1).
     *
     * <p>Drawn from real world coordinates, so the picture has the shape of the room you built: the wiring is
     * every trim and access block as a dot, clusters are squares sized by slot count and coloured by fill, and
     * the hub is the marker everything else is positioned relative to. That is what makes it a map rather than
     * a diagram — you can recognise your own base in it.
     */
    private void drawMap(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (!this.mapFitted) {
            this.fitMap();
        }
        if (this.menu.clusters().isEmpty() && this.menu.wiring().isEmpty()) {
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.hub.map.empty"),
                    CONTENT_X + CONTENT_WIDTH / 2,
                    CONTENT_Y + CONTENT_HEIGHT / 2,
                    VSPanel.LABEL);
            return;
        }

        int centreX = CONTENT_X + CONTENT_WIDTH / 2;
        int centreY = CONTENT_Y + CONTENT_HEIGHT / 2;
        long hub = this.menu.hubPos();

        for (int i = 0; i < this.menu.wiring().size(); i++) {
            long pos = this.menu.wiring().getLong(i);
            int x = centreX + this.projectX(PackedPos.x(pos) - PackedPos.x(hub));
            int y = centreY + this.projectZ(PackedPos.z(pos) - PackedPos.z(hub));
            graphics.fill(x, y, x + 1, y + 1, 0xFF6B6B6B);
        }

        for (ClusterInfo info : this.menu.clusters()) {
            int x = centreX + this.projectX(PackedPos.x(info.linkPos()) - PackedPos.x(hub));
            int y = centreY + this.projectZ(PackedPos.z(info.linkPos()) - PackedPos.z(hub));
            // Size by slot count, so a forty-chest wall reads as bigger than a single barrel at a glance.
            int size = 3 + Math.min(5, info.totalSlots() / 54);
            int colour = info.online() ? VSPanel.fillColour(info.fillFraction()) : 0xFF5A5A5A;
            graphics.fill(x - size, y - size, x + size, y + size, colour);
            if (info.linkPos() == this.inspected) {
                graphics.outline(x - size - 1, y - size - 1, size * 2 + 2, size * 2 + 2, 0xFFFFFFFF);
            }
        }

        graphics.fill(centreX - 3, centreY - 3, centreX + 3, centreY + 3, 0xFFFFD24A);

        if (this.menu.wiringTruncated()) {
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.hub.map.truncated"),
                    CONTENT_X + 4,
                    CONTENT_Y + CONTENT_HEIGHT - 10,
                    0xFFB05A2A,
                    false);
        }

        this.drawInspector(graphics);
    }

    /**
     * Zooms and centres the map so the whole network is on screen the first time it is drawn.
     *
     * <p>One pixel per block — the old fixed default — draws a base you can walk across in ten seconds as a
     * dot in the middle of an empty panel. The map is meant to be recognisable as the room you built, and that
     * only works if it opens at the size of what you built. Capped at eight pixels per block so a network of
     * two clusters does not fill the panel with two enormous squares.
     */
    private void fitMap() {
        int extentX = 1;
        int extentZ = 1;
        long hub = this.menu.hubPos();

        for (ClusterInfo info : this.menu.clusters()) {
            extentX = Math.max(extentX, Math.abs(PackedPos.x(info.linkPos()) - PackedPos.x(hub)));
            extentZ = Math.max(extentZ, Math.abs(PackedPos.z(info.linkPos()) - PackedPos.z(hub)));
        }
        for (int i = 0; i < this.menu.wiring().size(); i++) {
            long pos = this.menu.wiring().getLong(i);
            extentX = Math.max(extentX, Math.abs(PackedPos.x(pos) - PackedPos.x(hub)));
            extentZ = Math.max(extentZ, Math.abs(PackedPos.z(pos) - PackedPos.z(hub)));
        }

        // Margin for the node squares themselves, which are drawn from their centres.
        float fitX = (CONTENT_WIDTH / 2.0F - 12.0F) / extentX;
        float fitZ = (CONTENT_HEIGHT / 2.0F - 12.0F) / extentZ;
        this.mapZoom = Math.clamp(Math.min(fitX, fitZ), 0.05F, 8.0F);
        this.mapPanX = 0.0F;
        this.mapPanZ = 0.0F;
        this.mapFitted = true;
    }

    /** World blocks to screen pixels along the map's horizontal axis, at the current zoom and pan. */
    private int projectX(int worldOffset) {
        return Math.round(worldOffset * this.mapZoom + this.mapPanX);
    }

    /** The same for the vertical axis, which is world Z: the map is a plan view, not an elevation. */
    private int projectZ(int worldOffset) {
        return Math.round(worldOffset * this.mapZoom + this.mapPanZ);
    }

    /** The selected cluster's detail, on the right of the map (§6, tab 1's inspector panel). */
    private void drawInspector(GuiGraphicsExtractor graphics) {
        ClusterInfo info = this.byLink(this.inspected);
        if (info == null) {
            return;
        }

        int x = CONTENT_X + CONTENT_WIDTH - 100;
        int y = CONTENT_Y + 4;
        graphics.fill(x - 2, y - 2, CONTENT_X + CONTENT_WIDTH - 2, y + 54, 0xC0202020);
        graphics.text(this.font, info.typeName(), x, y, VSPanel.TEXT, false);
        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.hub.items", VSPanel.shortCount(info.items())),
                x,
                y + 11,
                VSPanel.TEXT_DIM,
                false);
        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.hub.slots", info.usedSlots(), info.totalSlots()),
                x,
                y + 22,
                VSPanel.TEXT_DIM,
                false);
        graphics.text(
                this.font,
                Component.translatable(
                        "gui.vstorage.hub.priorities",
                        info.settings().insertPriority(),
                        info.settings().extractPriority()),
                x,
                y + 33,
                VSPanel.TEXT_DIM,
                false);
        graphics.text(
                this.font,
                Component.literal(PackedPos.toShortString(info.linkPos())),
                x,
                y + 44,
                VSPanel.TEXT_DIM,
                false);
    }

    // ------------------------------------------------------- tab 2 — Priority

    /**
     * The priority ladder (§6, tab 2) — the core of intuitive configuration.
     *
     * <p>Rows are ordered by insert priority and dragged to reorder; the numbers are written for the player
     * rather than typed by them. A row that has never been edited shows its container-type default (§5.5) in a
     * dimmer colour, so "20 because it is a drawer" and "20 because you said so" are visibly different states.
     */
    private void drawLadder(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (this.ladder.isEmpty()) {
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.hub.ladder.empty"),
                    CONTENT_X + CONTENT_WIDTH / 2,
                    CONTENT_Y + CONTENT_HEIGHT / 2,
                    VSPanel.LABEL);
            return;
        }

        int rows = CONTENT_HEIGHT / LADDER_ROW_HEIGHT;
        for (int i = 0; i < rows; i++) {
            int index = this.scrollRow + i;
            if (index >= this.ladder.size()) {
                break;
            }
            ClusterInfo info = this.ladder.get(index);
            int y = CONTENT_Y + 2 + i * LADDER_ROW_HEIGHT;
            boolean hovered = this.rowAt(mouseX, mouseY) == index;

            // Through VSPanel.row so the stripe, the hover and the selection wash are the same three things
            // they are on every other list in the mod. The two outlines below stay bespoke: they mean "being
            // dragged" and "the tab acts on this one", which no other list has to say.
            VSPanel.row(
                    graphics,
                    CONTENT_X + 2,
                    y - 1,
                    CONTENT_WIDTH - 4,
                    LADDER_ROW_HEIGHT - 1,
                    (index & 1) == 1,
                    hovered,
                    this.selected.contains(info.linkPos()));
            if (info.linkPos() == this.dragging) {
                graphics.outline(CONTENT_X + 2, y - 1, CONTENT_WIDTH - 4, LADDER_ROW_HEIGHT - 1, 0xFFFFFFFF);
            } else if (info.linkPos() == this.inspected) {
                // The Filter tab acts on whatever was last clicked here, and until the first test round there
                // was no way to see which row that was — "if you click a cluster it doesn't have a way to show
                // it's selected". A copper outline, so it reads as picked rather than as dragged.
                graphics.outline(CONTENT_X + 2, y - 1, CONTENT_WIDTH - 4, LADDER_ROW_HEIGHT - 1, 0xFFE0703A);
            }

            // The steppers, at the same coordinates the click test uses so the buttons are where they look
            // like they are however many digits a priority has (§6, tab 2; round 4's row 95). Centred on the
            // row's full height rather than on its first line: they act on the row, not on the name.
            graphics.text(
                    this.font,
                    Component.literal("\u2212"),
                    CONTENT_X + LADDER_MINUS_X,
                    y + 7,
                    VSPanel.TEXT,
                    false);
            graphics.text(
                    this.font, Component.literal("+"), CONTENT_X + LADDER_PLUS_X, y + 7, VSPanel.TEXT, false);

            // Both numbers, always, with the one being edited bright: a ladder that showed only the priority
            // it writes would hide the other half of every row's behaviour, and "why does this drawer fill
            // first but empty last" is a question the row itself should answer.
            int authoredColour = info.authored() ? VSPanel.TEXT : VSPanel.TEXT_DIM;
            // Side-by-side numbers had only seventeen pixels each. Default priorities already exceeded that
            // with signs, and user-authored values can span an int. Stack them in a bounded column instead;
            // the hover tooltip retains both complete values even when a translated font needs clipping.
            graphics.text(this.font, VSPanel.clip(this.font,
                            Component.literal(Integer.toString(info.settings().insertPriority())), LADDER_PLUS_X - 17),
                    CONTENT_X + 15, y + 1, this.axis.writesInsert() ? authoredColour : VSPanel.TEXT_DIM, false);
            graphics.text(this.font, VSPanel.clip(this.font,
                            Component.literal(Integer.toString(info.settings().extractPriority())), LADDER_PLUS_X - 17),
                    CONTENT_X + 15, y + 11,
                    // Copper when the mirrored axis derived it, so it reads as computed rather than typed.
                    this.axis.derivesExtract()
                            ? DERIVED_COLOUR
                            : this.axis.writesExtract() ? authoredColour : VSPanel.TEXT_DIM,
                    false);

            // Line one: what this cluster is called, its group, and how it routes.
            Component name = info.online()
                    ? info.typeName()
                    : info.typeName().copy().withStyle(ChatFormatting.DARK_GRAY);
            int nameX = CONTENT_X + LADDER_NAME_X;
            int nameWidth = LADDER_BAR_X - LADDER_NAME_X - 6;
            graphics.text(this.font, VSPanel.clip(this.font, name, nameWidth), nameX, y + 1, VSPanel.TEXT, false);

            String group = info.settings().group();
            if (!ClusterSettings.NO_GROUP.equals(group)) {
                // Beside the name rather than in a column of its own: a group is part of what to call this
                // cluster, and a column would be empty on every ungrouped row.
                int used = Math.min(nameWidth, this.font.width(name.getString()));
                graphics.text(
                        this.font,
                        VSPanel.clip(this.font, Component.literal(group), nameWidth - used - 4),
                        nameX + used + 4,
                        y + 1,
                        VSPanel.SELECT,
                        false);
            }

            // Line two: the three facts that say what this cluster actually is. They were a tooltip, which is
            // the wrong place for anything a list exists to compare — you cannot compare things you have to
            // hover one at a time.
            graphics.text(
                    this.font,
                    VSPanel.clip(
                            this.font,
                            Component.translatable(
                                    "gui.vstorage.hub.ladder.detail",
                                    info.containers(),
                                    VSPanel.shortCount(info.items()),
                                    info.usedSlots(),
                                    info.totalSlots()),
                            nameWidth),
                    nameX,
                    y + 11,
                    VSPanel.TEXT_DIM,
                    false);

            // The fill bar and its percentage, stacked, so the bar has a number under it rather than beside it.
            VSPanel.bar(graphics, CONTENT_X + LADDER_BAR_X, y + 2, LADDER_BAR_WIDTH, 7, info.fillFraction());
            Component percent = Component.literal(Math.round(info.fillFraction() * 100.0F) + "%");
            graphics.text(
                    this.font,
                    percent,
                    CONTENT_X + LADDER_BAR_X + (LADDER_BAR_WIDTH - this.font.width(percent)) / 2,
                    y + 11,
                    VSPanel.TEXT_DIM,
                    false);

            Component mode = Component.translatable(modeKey(info.settings().mode()));
            graphics.text(
                    this.font,
                    VSPanel.clip(this.font, mode, CONTENT_WIDTH - LADDER_MODE_X - 6),
                    CONTENT_X + LADDER_MODE_X,
                    y + 7,
                    VSPanel.TEXT_DIM,
                    false);
        }

        this.listScrollbar(graphics, CONTENT_Y + 1, CONTENT_HEIGHT - 2, this.ladder.size());
    }

    /**
     * The cluster this tab is editing, choosing the ladder's first row when nothing has been chosen.
     *
     * <p>Adopting rather than refusing is the point. A tab whose whole content is "pick a cluster somewhere
     * else" has told the player to go away and come back, which is what round 4's note about the Priority tab
     * was describing. Writing {@link #inspected} here rather than returning a value and leaving the field alone
     * means the arrows, the Groups tab and the Map all agree about which cluster is current from the first frame.
     */
    private @Nullable ClusterInfo adoptedCluster() {
        ClusterInfo target = this.byLink(this.inspected);
        if (target != null) {
            return target;
        }
        if (this.ladder.isEmpty()) {
            return null;
        }
        this.inspected = this.ladder.get(0).linkPos();
        return this.ladder.get(0);
    }

    /** Two arrows and "3/12", so stepping through clusters never needs another tab. */
    private void drawClusterPicker(GuiGraphicsExtractor graphics, ClusterInfo target, int y) {
        int index = this.ladderIndexOf(target.linkPos());
        graphics.text(
                this.font, Component.literal("<"), CONTENT_X + PICKER_PREV_X, y, VSPanel.TEXT, false);
        Component counter = Component.literal((index + 1) + "/" + this.ladder.size());
        graphics.text(
                this.font,
                counter,
                CONTENT_X + PICKER_PREV_X + 14 + (16 - this.font.width(counter)) / 2,
                y,
                VSPanel.TEXT_DIM,
                false);
        graphics.text(
                this.font, Component.literal(">"), CONTENT_X + PICKER_NEXT_X, y, VSPanel.TEXT, false);
    }

    private int ladderIndexOf(long linkPos) {
        for (int i = 0; i < this.ladder.size(); i++) {
            if (this.ladder.get(i).linkPos() == linkPos) {
                return i;
            }
        }
        return 0;
    }

    /**
     * Answers a click on the picker, or says it was not one.
     *
     * <p>Wrapping rather than stopping at the ends: the list is short and a player stepping through it to find
     * one barrel should not have to notice which direction they ran out in.
     */
    private boolean clickClusterPicker(int localX, int localY, int rowY) {
        if (this.ladder.isEmpty() || localY < rowY - 2 || localY >= rowY + 10) {
            return false;
        }
        int step;
        if (localX >= PICKER_NEXT_X && localX < PICKER_NEXT_X + PICKER_ARROW_WIDTH) {
            step = 1;
        } else if (localX >= PICKER_PREV_X && localX < PICKER_PREV_X + PICKER_ARROW_WIDTH) {
            step = -1;
        } else {
            return false;
        }
        int next = Math.floorMod(this.ladderIndexOf(this.inspected) + step, this.ladder.size());
        this.inspected = this.ladder.get(next).linkPos();
        return true;
    }

    /**
     * A scrollbar for one of this screen's lists, drawn only when the list overflows.
     *
     * <p>Not one of these existed before round 4, on any of the five lists this screen has, and the round found
     * the cost of that three separate times — most legibly on the Salvage Bench, where "no full durability
     * listed" turned out to mean "listed twenty rows below the visible six". The mouse wheel worked the whole
     * time; nothing on screen said it needed to.
     *
     * <p>A helper rather than five call sites doing the arithmetic, because each list starts at a different y —
     * the Reserves and Groups tabs both have a header band above theirs — and a scrollbar whose thumb disagrees
     * with its list about how many rows are visible is worse than none at all.
     */
    private void listScrollbar(GuiGraphicsExtractor graphics, int top, int height, int total) {
        VSPanel.scrollbar(
                graphics,
                CONTENT_X + CONTENT_WIDTH - VSPanel.SCROLLBAR_WIDTH - 1,
                top,
                height,
                total,
                height / ROW_HEIGHT,
                this.scrollRow);
    }

    /**
     * §9.3 — the Filter and Reserves tabs take an item dragged out of a recipe viewer.
     *
     * <p>Two tabs, two meanings, and both are the meaning that tab's own inventory click already has: on Filter
     * the item joins the inspected cluster's list, on Reserves it becomes a floor of one stack. The other five
     * tabs offer no zone, because none of them is about a particular item — a drag onto the Map would have to
     * invent an answer.
     *
     * <p>The zone is the whole content pane rather than a row, because these lists are sets: where in one you
     * drop something does not mean anything.
     */
    @Override
    public List<Zone> itemDropZones() {
        if (!this.tabTakesAnItem()) {
            return List.of();
        }
        return List.of(new Zone(
                new net.minecraft.client.renderer.Rect2i(
                        this.leftPos + CONTENT_X, this.topPos + CONTENT_Y, CONTENT_WIDTH, CONTENT_HEIGHT),
                this::pickItem));
    }

    /** Whether the open tab is about a particular item, which is what both the drop zone and the picker need. */
    private boolean tabTakesAnItem() {
        return this.tab == Tab.FILTER || this.tab == Tab.RESERVES;
    }

    // ------------------------------------------------- the network item picker (§6, R4.6)

    /** One of the two buttons that opens the picker, at the right-hand end of its box's row. */
    private Button pickerButton(int y) {
        return Button.builder(Component.translatable("gui.vstorage.picker.open"), button -> this.togglePicker())
                .bounds(
                        this.leftPos + CONTENT_X + CONTENT_WIDTH - 6 - PICKER_BUTTON_WIDTH,
                        y,
                        PICKER_BUTTON_WIDTH,
                        14)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.picker.tooltip")))
                .build();
    }

    private void togglePicker() {
        if (this.picker == null) {
            return;
        }
        this.picker.setQuery(this.activeEntryText());
        this.picker.toggle();
    }

    /** Whichever of the two boxes the open tab owns, or null on a tab that has neither. */
    private @Nullable EditBox activeEntry() {
        return switch (this.tab) {
            case FILTER -> this.filterEntry;
            case RESERVES -> this.reserveEntry;
            default -> null;
        };
    }

    private String activeEntryText() {
        EditBox box = this.activeEntry();
        return box == null ? "" : box.getValue();
    }

    /** Typing in either box re-filters the picker's list; it never asks the server again (§10). */
    private void onEntryTyped(String text) {
        if (this.picker != null) {
            this.picker.setQuery(text);
        }
    }

    /**
     * Where the dropdown hangs: straight under the box that is showing, and as wide as the content pane.
     *
     * <p>Screen coordinates, because {@code extractTooltip} and {@code mouseClicked} are both in that space —
     * see {@link NetworkItemPicker#draw}. Returns -1 when no tab owns a box, which is also when the picker is
     * closed.
     */
    private int pickerTop() {
        return switch (this.tab) {
            case FILTER -> this.topPos + CONTENT_Y + HubClusterLayout.SEARCH_Y + PICKER_DROP_GAP;
            case RESERVES -> this.topPos + CONTENT_Y + 4 + PICKER_DROP_GAP;
            default -> -1;
        };
    }

    private int pickerLeft() {
        return this.leftPos + CONTENT_X + 4;
    }

    private int pickerWidth() {
        return CONTENT_WIDTH - 8;
    }

    /**
     * What naming an item on this screen does — a drag from a recipe viewer and a click in the picker alike.
     *
     * <p>One method for both, and that is the point: they are the same sentence said two ways ("this item"), and
     * when they were two lambdas the Reserves tab's drag set a floor of one stack while nothing said what its
     * picker would do. The tab decides the verb; neither gesture does.
     */
    private void pickItem(ItemResource resource) {
        switch (this.tab) {
            case FILTER -> this.toggleFilterItem(resource);
            // A stack is the floor a reserve starts at, and the steppers are right there to change it. Zero
            // would be a row that means "no reserve", i.e. adding nothing.
            case RESERVES -> ClientPacketDistributor.sendToServer(new SetReservePayload(
                    this.menu.containerId, resource, resource.toStack(1).getMaxStackSize()));
            default -> {
                // No other tab is about an item. Reached only if a tab is added without deciding what a drop on
                // it means, and doing nothing is the honest answer to that.
            }
        }
    }

    /**
     * One of the three figures at the top of the Diagnostics tab: a label, the number, and a bar.
     *
     * <p>The bar is what turns a measurement into a verdict. "0.21 ms" means nothing to most players; a bar a
     * fifth of the way along a budget does.
     */
    private void diagnosticStat(
            GuiGraphicsExtractor graphics,
            int x,
            int y,
            int width,
            String labelKey,
            String value,
            float fraction,
            int colour) {
        graphics.text(
                this.font,
                VSPanel.clip(this.font, Component.translatable(labelKey), width - 6),
                x,
                y,
                VSPanel.TEXT_DIM,
                false);
        graphics.text(this.font, Component.literal(value), x, y + 11, colour, false);
        VSPanel.bar(graphics, x, y + 23, width - 8, 5, Math.clamp(fraction, 0.0F, 1.0F));
    }

    private static String modeKey(ClusterMode mode) {
        return "gui.vstorage.mode." + mode.name().toLowerCase(java.util.Locale.ROOT);
    }

    // ------------------------------------------------------- tab 4 — Reserves

    /**
     * The reserve table (§6, tab 4, §5.3).
     *
     * <p>Reserves are per item and network-wide, so the table lists items rather than containers, and shows the
     * floor beside what is actually held — "128 reserved" only means something next to "1,024 held". Clicking
     * an item in your own inventory adds it; the arrows adjust the floor; setting it to zero removes it.
     */
    private void drawReserves(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<NetworkItemEntry> reserves = this.menu.reserves();
        // The search box owns the top of this pane, so the table starts under it. Laid out from one constant
        // rather than from two guesses, which is the mistake the Salvage Bench's headers made in the same round.
        graphics.horizontalLine(
                CONTENT_X + 4, CONTENT_X + CONTENT_WIDTH - 5, CONTENT_Y + RESERVE_HEADER - 3, VSPanel.RULE);
        if (reserves.isEmpty()) {
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.hub.reserves.empty"),
                    CONTENT_X + CONTENT_WIDTH / 2,
                    CONTENT_Y + RESERVE_HEADER + (CONTENT_HEIGHT - RESERVE_HEADER) / 2,
                    VSPanel.LABEL);
            return;
        }

        int rows = (CONTENT_HEIGHT - RESERVE_HEADER) / ROW_HEIGHT;
        for (int i = 0; i < rows; i++) {
            int index = this.scrollRow + i;
            if (index >= reserves.size()) {
                break;
            }
            NetworkItemEntry entry = reserves.get(index);
            int y = CONTENT_Y + RESERVE_HEADER + 2 + i * ROW_HEIGHT;
            VSPanel.row(
                    graphics,
                    CONTENT_X + 2,
                    y - 1,
                    CONTENT_WIDTH - 4,
                    ROW_HEIGHT - 1,
                    (index & 1) == 1,
                    this.reserveRowAt(mouseX, mouseY) == index,
                    false);

            ItemStack stack = entry.resource().toStack(1);
            graphics.item(stack, CONTENT_X + 4, y - 1);
            graphics.text(this.font, entry.resource().getHoverName(), CONTENT_X + 24, y + 3, VSPanel.TEXT, false);
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.hub.held", VSPanel.shortCount(entry.count())),
                    CONTENT_X + 120,
                    y + 3,
                    VSPanel.TEXT_DIM,
                    false);
            // Drawn at the same coordinates the click test uses, so the buttons are where they look like they
            // are however many digits the number has. A stepper whose hit areas move with its own value is the
            // kind of thing that only shows up once somebody has a five-figure reserve.
            graphics.text(this.font, Component.literal("−"), CONTENT_X + MINUS_X, y + 3, VSPanel.TEXT, false);
            graphics.text(
                    this.font,
                    Component.literal(Integer.toString(entry.reserved())),
                    CONTENT_X + MINUS_X + 10,
                    y + 3,
                    VSPanel.TEXT,
                    false);
            graphics.text(this.font, Component.literal("+"), CONTENT_X + PLUS_X, y + 3, VSPanel.TEXT, false);
        }

        this.listScrollbar(
                graphics,
                CONTENT_Y + RESERVE_HEADER,
                CONTENT_HEIGHT - RESERVE_HEADER - 1,
                reserves.size());
    }

    /** The Reserves table's rows, panel-relative. Its own, because the table starts below the search box. */
    private int reserveRowAt(int localX, int localY) {
        int y = localY - CONTENT_Y - RESERVE_HEADER - 2;
        if (localX < CONTENT_X || localX >= CONTENT_X + CONTENT_WIDTH || y < 0) {
            return -1;
        }
        return this.scrollRow + y / ROW_HEIGHT;
    }

    // ----------------------------------------------------------- tab 3 — Flow

    /**
     * The Flow tab (§6, tab 3) — "where does this go?", answered rather than guessed at.
     *
     * <p>This is what turns priority tuning from a thing you try into a thing you can see. Click an item in
     * your inventory and the server simulates the real routing decision for it; every cluster is listed with
     * what it would take and, when it takes nothing, which rule stopped it. Clicking the list runs the same
     * panel in reverse to answer "where would this come from?".
     *
     * <p>The winners pulse rather than sitting still, because the one thing a static list cannot convey is that
     * these two or three rows are the answer and the rest are the context it was chosen against.
     */
    private void drawFlow(GuiGraphicsExtractor graphics) {
        FlowResultPayload result = this.menu.flow();
        if (result == null || result.resource().isEmpty()) {
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.hub.flow.empty"),
                    CONTENT_X + CONTENT_WIDTH / 2,
                    CONTENT_Y + CONTENT_HEIGHT / 2,
                    VSPanel.LABEL);
            return;
        }

        // The question, restated: which item, how much of it, and which direction — so the answer still says
        // what was asked when you come back to it.
        graphics.item(result.resource().toStack(1), CONTENT_X + 4, CONTENT_Y + 3);
        graphics.text(
                this.font,
                Component.translatable(
                        result.extract()
                                ? "gui.vstorage.hub.flow.question.out"
                                : "gui.vstorage.hub.flow.question.in",
                        result.amount(),
                        result.resource().getHoverName()),
                CONTENT_X + 24,
                CONTENT_Y + 7,
                VSPanel.TEXT,
                false);
        graphics.text(
                this.font,
                Component.translatable("gui.vstorage.hub.flow.swap"),
                CONTENT_X + 4,
                CONTENT_Y + CONTENT_HEIGHT - 11,
                VSPanel.TEXT_DIM,
                false);

        if (result.entries().isEmpty()) {
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.hub.flow.nowhere"),
                    CONTENT_X + CONTENT_WIDTH / 2,
                    CONTENT_Y + CONTENT_HEIGHT / 2,
                    VSPanel.LABEL);
            return;
        }

        int rows = (CONTENT_HEIGHT - FLOW_HEADER - 12) / ROW_HEIGHT;
        for (int i = 0; i < rows; i++) {
            int index = this.scrollRow + i;
            if (index >= result.entries().size()) {
                break;
            }
            FlowEntry entry = result.entries().get(index);
            int y = CONTENT_Y + FLOW_HEADER + i * ROW_HEIGHT;
            boolean chosen = entry.verdict().chosen();

            if (chosen) {
                // A slow pulse, not a flash: it marks the answer without turning a configuration screen into
                // something that blinks at you while you are reading it.
                float phase = (Mth.sin(this.animation % 40 / 40.0F * Mth.TWO_PI) + 1.0F) * 0.5F;
                int alpha = 0x30 + (int) (phase * 0x40);
                graphics.fill(
                        CONTENT_X + 2,
                        y - 1,
                        CONTENT_X + CONTENT_WIDTH - 2,
                        y + ROW_HEIGHT - 2,
                        alpha << 24 | 0x7BC46C);
            }

            ClusterInfo info = this.byLink(entry.clusterKey());
            Component name = info == null
                    ? Component.literal(PackedPos.toShortString(entry.clusterKey()))
                    : info.typeName();
            graphics.text(this.font, name, CONTENT_X + 6, y + 3, chosen ? VSPanel.TEXT : VSPanel.TEXT_DIM, false);

            if (entry.amount() > 0) {
                graphics.text(
                        this.font,
                        Component.literal(VSPanel.shortCount(entry.amount())),
                        CONTENT_X + 116,
                        y + 3,
                        OK_COLOUR,
                        false);
            }
            graphics.text(
                    this.font,
                    VSPanel.clip(
                            this.font,
                            Component.translatable(entry.verdict().translationKey()),
                            CONTENT_WIDTH - 148 - VSPanel.SCROLLBAR_WIDTH),
                    CONTENT_X + 142,
                    y + 3,
                    chosen ? VSPanel.TEXT : VSPanel.TEXT_DIM,
                    false);
        }

        this.listScrollbar(
                graphics,
                CONTENT_Y + FLOW_HEADER,
                CONTENT_HEIGHT - FLOW_HEADER - 12,
                result.entries().size());
    }

    /** Clicking the Flow list swaps direction: the same question asked the other way round (§6, tab 3). */
    private boolean clickFlow(MouseButtonEvent event) {
        FlowResultPayload result = this.menu.flow();
        if (result != null && !result.resource().isEmpty()) {
            // Flipping the direction keeps the amount that was asked about, so the two answers are about the
            // same delivery rather than about two different ones.
            this.askFlow(result.resource(), !result.extract(), Math.max(1, result.amount()));
        }
        return true;
    }

    private void askFlow(ItemResource resource, boolean extract, int amount) {
        this.flowExtract = extract;
        this.scrollRow = 0;
        ClientPacketDistributor.sendToServer(
                new FlowQueryPayload(this.menu.containerId, resource, extract, amount));
    }

    // --------------------------------------------------------- tab 5 — Groups

    /**
     * Named Cluster Groups (§6, tab 5) — the answer to the fifty-drawer problem.
     *
     * <p>A group is a settings template that its members <em>follow</em>, not a stamp applied once: editing the
     * group moves every cluster in it, which is the entire reason to have groups rather than a copy-settings
     * button. Assignment is deliberately two-step — select rows in the Priority ladder, then press Assign here
     * — because the ladder is where a player can already see which clusters they mean.
     *
     * <p>"Assign every cluster of this type" is the two-click version of the same thing, matched on the
     * dominant container type the Map tab's inspector shows, so a wall of drawers joins in one press.
     */
    private void drawGroups(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<GroupInfo> groups = this.menu.groups();

        ClusterInfo byType = this.adoptedCluster();
        if (byType != null) {
            graphics.text(
                    this.font,
                    VSPanel.clip(
                            this.font,
                            Component.translatable("gui.vstorage.hub.group.by_type", byType.typeName()),
                            PICKER_PREV_X - 12),
                    CONTENT_X + 6,
                    CONTENT_Y + 6,
                    VSPanel.TEXT_DIM,
                    false);
            this.drawClusterPicker(graphics, byType, CONTENT_Y + 6);
        }
        graphics.horizontalLine(
                CONTENT_X + 4, CONTENT_X + CONTENT_WIDTH - 5, CONTENT_Y + GROUP_HEADER - 3, VSPanel.RULE);

        if (groups.isEmpty()) {
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.hub.group.empty"),
                    CONTENT_X + CONTENT_WIDTH / 2,
                    CONTENT_Y + GROUP_HEADER + (CONTENT_HEIGHT - GROUP_HEADER) / 2,
                    VSPanel.LABEL);
            return;
        }

        int rows = (CONTENT_HEIGHT - GROUP_HEADER) / ROW_HEIGHT;
        for (int i = 0; i < rows; i++) {
            int index = this.scrollRow + i;
            if (index >= groups.size()) {
                break;
            }
            GroupInfo group = groups.get(index);
            int y = CONTENT_Y + GROUP_HEADER + 2 + i * ROW_HEIGHT;
            boolean hovered = this.groupRowAt(mouseX, mouseY) == index;

            VSPanel.row(
                    graphics,
                    CONTENT_X + 2,
                    y - 1,
                    CONTENT_WIDTH - 4,
                    ROW_HEIGHT - 1,
                    (index & 1) == 1,
                    hovered,
                    group.name().equals(this.selectedGroup));

            graphics.text(this.font, Component.literal(group.name()), CONTENT_X + 6, y + 3, VSPanel.TEXT, false);
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.hub.group.members", group.members()),
                    CONTENT_X + 90,
                    y + 3,
                    VSPanel.TEXT_DIM,
                    false);
            graphics.text(
                    this.font,
                    Component.translatable(modeKey(group.settings().mode())),
                    CONTENT_X + 146,
                    y + 3,
                    VSPanel.TEXT_DIM,
                    false);

            // The same stepper geometry the Reserves table uses, for the same reason: the hit area has to be
            // where it is drawn however many digits the number has.
            graphics.text(this.font, Component.literal("\u2212"), CONTENT_X + MINUS_X, y + 3, VSPanel.TEXT, false);
            graphics.text(
                    this.font,
                    Component.literal(Integer.toString(group.settings().insertPriority())),
                    CONTENT_X + MINUS_X + 12,
                    y + 3,
                    VSPanel.TEXT,
                    false);
            graphics.text(this.font, Component.literal("+"), CONTENT_X + PLUS_X, y + 3, VSPanel.TEXT, false);
        }

        this.listScrollbar(
                graphics, CONTENT_Y + GROUP_HEADER, CONTENT_HEIGHT - GROUP_HEADER - 1, groups.size());
    }

    /** The Groups table's own row arithmetic: it starts below the by-type header, so rowAt would be one out. */
    private int groupRowAt(double mouseX, double mouseY) {
        int y = (int) mouseY - this.topPos - CONTENT_Y - GROUP_HEADER - 2;
        return y < 0 ? -1 : this.scrollRow + y / ROW_HEIGHT;
    }

    private boolean clickGroups(MouseButtonEvent event) {
        List<GroupInfo> groups = this.menu.groups();
        if (this.clickClusterPicker(
                (int) event.x() - this.leftPos - CONTENT_X,
                (int) event.y() - this.topPos - CONTENT_Y,
                6)) {
            return true;
        }
        int index = this.groupRowAt(event.x(), event.y());
        if (index < 0 || index >= groups.size()) {
            return true;
        }
        GroupInfo group = groups.get(index);
        this.selectedGroup = group.name();

        // Both priorities move together on a plain click and split on shift, because a group is usually "these
        // are my drawers, they win both ways" and only sometimes an asymmetric rule.
        int step = event.hasShiftDown() ? 1 : 5;
        int x = (int) event.x() - this.leftPos - CONTENT_X;
        ClusterSettings settings = group.settings();

        if (x >= PLUS_X && x < PLUS_X + STEPPER_WIDTH) {
            settings = settings
                    .withInsertPriority(settings.insertPriority() + step)
                    .withExtractPriority(settings.extractPriority() + step);
        } else if (x >= MINUS_X && x < MINUS_X + STEPPER_WIDTH) {
            settings = settings
                    .withInsertPriority(settings.insertPriority() - step)
                    .withExtractPriority(settings.extractPriority() - step);
        } else if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            settings = settings.withMode(nextMode(settings.mode()));
        } else {
            return true;
        }

        this.sendGroup(group.name(), false, settings);
        return true;
    }

    /**
     * Creates a group named for the next free number.
     *
     * <p>No name box: the screen has no keyboard focus of its own and a modal rename dialog for a feature whose
     * whole promise is "two clicks" would be the wrong trade. Renaming is delete-and-recreate, which is honest
     * about what membership follows — a name.
     */
    private void createGroup() {
        int next = this.menu.groups().size() + 1;
        String name = Component.translatable("gui.vstorage.hub.group.default_name", next).getString();
        this.selectedGroup = name;
        this.sendGroup(name, false, ClusterSettings.DEFAULT);
    }

    private void deleteGroup() {
        if (!this.selectedGroup.isEmpty()) {
            this.sendGroup(this.selectedGroup, true, ClusterSettings.DEFAULT);
            this.selectedGroup = ClusterSettings.NO_GROUP;
        }
    }

    /** Puts every cluster selected in the Priority ladder into the selected group. */
    private void assignSelected() {
        if (this.selectedGroup.isEmpty()) {
            return;
        }
        for (ClusterInfo info : this.ladder) {
            if (this.selected.contains(info.linkPos())) {
                this.send(info, info.settings().withGroup(this.selectedGroup));
            }
        }
    }

    /**
     * Puts every cluster of the inspected cluster's container type into the selected group (§6, tab 5).
     *
     * <p>Matched on the displayed type name rather than on a block id, because that is the thing the player can
     * see: the row says "Barrel", so pressing this assigns the barrels.
     */
    private void assignByType() {
        ClusterInfo reference = this.adoptedCluster();
        if (this.selectedGroup.isEmpty() || reference == null) {
            return;
        }
        String type = reference.typeName().getString();
        for (ClusterInfo info : this.ladder) {
            if (info.typeName().getString().equals(type)) {
                this.send(info, info.settings().withGroup(this.selectedGroup));
            }
        }
    }

    private void sendGroup(String name, boolean delete, ClusterSettings settings) {
        ClientPacketDistributor.sendToServer(
                new GroupEditPayload(this.menu.containerId, name, delete, settings));
    }

    // --------------------------------------------------------- tab 7 — Filter

    /**
     * The filter editor for one cluster (§5.4).
     *
     * <p>Filters were part of routing from the start and there was no way to write one, which the first test
     * round found by trying. This is that way: pick a cluster in the Priority ladder, come here, and click
     * items in your own inventory to list them. The box takes the forms the terminal's search already uses —
     * {@code #tag} and {@code @mod} — so the vocabulary is learned once and works in both places.
     *
     * <p><b>An empty filter is not a filter.</b> A whitelist with nothing in it accepts everything rather than
     * refusing everything, so a half-finished edit cannot silently take a chest wall out of the network.
     */
    private void drawFilter(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        ClusterInfo target = this.adoptedCluster();
        if (target == null) {
            // Reached only when the network genuinely has no clusters, which is a different sentence from
            // "you have not chosen one" — the tab chooses for you now (see adoptedCluster).
            graphics.centeredText(
                    this.font,
                    Component.translatable("gui.vstorage.hub.ladder.empty"),
                    CONTENT_X + CONTENT_WIDTH / 2,
                    CONTENT_Y + CONTENT_HEIGHT / 2,
                    VSPanel.LABEL);
            return;
        }

        ItemFilter filter = target.settings().filter();
        graphics.text(
                this.font,
                VSPanel.clip(this.font, target.typeName(), PICKER_PREV_X - 12),
                CONTENT_X + 6,
                CONTENT_Y + 6,
                VSPanel.TEXT,
                false);
        this.drawClusterPicker(graphics, target, CONTENT_Y + 6);
        this.clusterControl(graphics, HubClusterLayout.Control.FILTER_MODE,
                Component.translatable(
                        filter.mode() == ItemFilter.Mode.WHITELIST
                                ? "gui.vstorage.hub.filter.whitelist"
                                : "gui.vstorage.hub.filter.blacklist"),
                filter.mode() == ItemFilter.Mode.WHITELIST ? OK_COLOUR : WARN_COLOUR);
        this.clusterControl(graphics, HubClusterLayout.Control.COMPONENTS,
                Component.translatable(
                        filter.componentSensitive()
                                ? "gui.vstorage.hub.filter.components_on"
                                : "gui.vstorage.hub.filter.components_off"),
                VSPanel.TEXT_DIM);

        this.drawClusterSettings(graphics, target);

        List<Component> rows = filterRows(filter);
        if (rows.isEmpty()) {
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.hub.filter.empty"),
                    CONTENT_X + 6,
                    CONTENT_Y + FILTER_HEADER,
                    VSPanel.LABEL,
                    false);
            return;
        }

        int visible = (CONTENT_HEIGHT - FILTER_HEADER) / ROW_HEIGHT;
        for (int i = 0; i < visible; i++) {
            int index = this.scrollRow + i;
            if (index >= rows.size()) {
                break;
            }
            int y = CONTENT_Y + FILTER_HEADER + i * ROW_HEIGHT;
            VSPanel.row(
                    graphics,
                    CONTENT_X + 2,
                    y - 1,
                    CONTENT_WIDTH - 4,
                    ROW_HEIGHT - 1,
                    (index & 1) == 1,
                    this.filterRowAt(mouseX, mouseY) == index,
                    false);
            graphics.text(
                    this.font,
                    VSPanel.clip(this.font, rows.get(index), CONTENT_WIDTH - 12 - VSPanel.SCROLLBAR_WIDTH),
                    CONTENT_X + 6,
                    y + 3,
                    VSPanel.TEXT,
                    false);
        }

        this.listScrollbar(
                graphics, CONTENT_Y + FILTER_HEADER, CONTENT_HEIGHT - FILTER_HEADER - 1, rows.size());
    }

    /**
     * The four per-cluster settings of §5.4 that are not a priority, a mode or a filter.
     *
     * <p><b>These were implemented and unreachable.</b> Routing honoured sticky, the capacity guard, void
     * overflow and the extract strategy from Phase 1; {@link ClusterSettings} stored and synced them; and no
     * screen ever wrote one, so {@code withSticky}, {@code withCapacityGuard}, {@code withVoidOverflow} and
     * {@code withExtractStrategy} were called from nowhere at all. Four documented features that could not be
     * turned on, found by noticing the uncalled methods rather than by playing.
     *
     * <p>They live here rather than on the Priority ladder because the ladder is a list you drag and these are
     * facts about <em>one</em> cluster, which is exactly what this tab already is. Two rows, four chips, no
     * sub-screen: §6's promise is that everything is clickable and visible, not that everything has a dialog.
     *
     * <p><b>Void overflow arms before it fires</b> — see {@link #toggleVoidOverflow}. §5.4 asks for a double
     * confirmation and this is it, because it is the only control in the mod that switches on a path that
     * destroys items.
     */
    private void drawClusterSettings(GuiGraphicsExtractor graphics, ClusterInfo target) {
        ClusterSettings settings = target.settings();
        this.clusterControl(graphics, HubClusterLayout.Control.STICKY,
                Component.translatable(settings.sticky()
                        ? "gui.vstorage.hub.cluster.sticky_on"
                        : "gui.vstorage.hub.cluster.sticky_off"),
                settings.sticky() ? OK_COLOUR : VSPanel.TEXT_DIM);

        // The guard reads as a number because that is what it is; left-click steps up, right-click down, the
        // same pairing the reserve table and the group rows already use.
        this.clusterControl(graphics, HubClusterLayout.Control.GUARD,
                Component.translatable("gui.vstorage.hub.cluster.guard", settings.capacityGuard()),
                settings.capacityGuard() > 0 ? VSPanel.TEXT : VSPanel.TEXT_DIM);

        boolean armed = this.voidArmed == target.linkPos() && this.voidArmedTicks > 0;
        this.clusterControl(graphics, HubClusterLayout.Control.VOID,
                Component.translatable(armed
                        ? "gui.vstorage.hub.cluster.void_confirm"
                        : settings.voidOverflow()
                                ? "gui.vstorage.hub.cluster.void_on"
                                : "gui.vstorage.hub.cluster.void_off"),
                armed || settings.voidOverflow() ? WARN_COLOUR : VSPanel.TEXT_DIM);
        this.clusterControl(graphics, HubClusterLayout.Control.STRATEGY,
                Component.translatable(strategyKey(settings.extractStrategy())),
                VSPanel.TEXT_DIM);
    }

    private void clusterControl(GuiGraphicsExtractor graphics, HubClusterLayout.Control control,
            Component label, int colour) {
        var bounds = HubClusterLayout.bounds(control, CONTENT_WIDTH);
        graphics.text(this.font, VSPanel.clip(this.font, label, bounds.width()),
                CONTENT_X + bounds.x(), CONTENT_Y + bounds.y(), colour, false);
    }

    private static String strategyKey(ExtractStrategy strategy) {
        return "gui.vstorage.strategy." + strategy.name().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * A click on the settings strip.
     *
     * <p>The guard is the only one of the four that is a number, so it is the only one that cares which button
     * was used. The rest are two toggles and a cycle.
     */
    private void clickClusterSettings(ClusterInfo target, HubClusterLayout.Control control, boolean rightClick, boolean shift) {
        ClusterSettings settings = target.settings();

        if (control == HubClusterLayout.Control.STICKY) {
            this.send(target, settings.withSticky(!settings.sticky()));
        } else if (control == HubClusterLayout.Control.GUARD) {
            // Capped at a double chest's worth. The record clamps at zero but cannot know how big the cluster
            // is, and a guard larger than the cluster would take it out of routing with nothing on screen
            // saying why.
            int step = shift ? 1 : 9;
            int guard = settings.capacityGuard() + (rightClick ? -step : step);
            this.send(target, settings.withCapacityGuard(Math.clamp(guard, 0, 54)));
        } else if (control == HubClusterLayout.Control.VOID) {
            this.toggleVoidOverflow(target, settings);
        } else if (control == HubClusterLayout.Control.STRATEGY) {
            ExtractStrategy[] values = ExtractStrategy.values();
            this.send(
                    target,
                    settings.withExtractStrategy(
                            values[(settings.extractStrategy().ordinal() + 1) % values.length]));
        }
    }

    /**
     * §5.4's double confirmation, as two clicks rather than a dialog.
     *
     * <p>Void overflow is the only setting in the mod that switches on a code path which destroys a player's
     * items, so §5.4 asks for it to be confirmed twice. A modal would be the obvious reading and the wrong one:
     * this screen has no dialog layer, and adding one for a single boolean would be machinery whose only job is
     * to be in the way. Arming is the same two deliberate acts — the chip turns amber and says "click again" —
     * and it disarms itself after {@link #VOID_ARM_TICKS}, so a click left behind by a distracted player is not
     * a promise.
     *
     * <p><b>Switching it off is one click.</b> The confirmation guards turning on a thing that deletes items;
     * making it hard to stop deleting items would be the confirmation working backwards.
     */
    private void toggleVoidOverflow(ClusterInfo target, ClusterSettings settings) {
        if (settings.voidOverflow()) {
            this.disarmVoid();
            this.send(target, settings.withVoidOverflow(false));
            return;
        }
        if (this.voidArmed == target.linkPos() && this.voidArmedTicks > 0) {
            this.disarmVoid();
            this.send(target, settings.withVoidOverflow(true));
            return;
        }
        this.voidArmed = target.linkPos();
        this.voidArmedTicks = VOID_ARM_TICKS;
    }

    private void disarmVoid() {
        this.voidArmed = 0L;
        this.voidArmedTicks = 0;
    }

    /** Every entry of a filter as one flat list: items, then tags, then mods — the order they are matched in. */
    private static List<Component> filterRows(ItemFilter filter) {
        List<Component> rows = new ArrayList<>(filter.items().size() + filter.tags().size() + filter.mods().size());
        for (ItemResource item : filter.items()) {
            rows.add(item.getHoverName());
        }
        for (Identifier tag : filter.tags()) {
            rows.add(Component.literal("#" + tag));
        }
        for (String mod : filter.mods()) {
            rows.add(Component.literal("@" + mod));
        }
        return rows;
    }

    private int filterRowAt(double mouseX, double mouseY) {
        int x = (int) mouseX - this.leftPos - CONTENT_X;
        int y = (int) mouseY - this.topPos - CONTENT_Y - FILTER_HEADER;
        if (x < 0 || x >= CONTENT_WIDTH || y < 0 || y >= CONTENT_HEIGHT - FILTER_HEADER) {
            return -1;
        }
        return this.scrollRow + y / ROW_HEIGHT;
    }

    /**
     * Clicking the header toggles the mode or the component sensitivity; clicking a row deletes that entry.
     *
     * <p>Deleting on a plain click rather than behind a modifier, because every entry here was added by one
     * click too and the whole edit is one message to the server — an accidental removal is one click to undo.
     */
    private boolean clickFilter(MouseButtonEvent event) {
        ClusterInfo target = this.adoptedCluster();
        if (target == null) {
            return true;
        }

        ItemFilter filter = target.settings().filter();
        int localY = (int) event.y() - this.topPos - CONTENT_Y;
        int localX = (int) event.x() - this.leftPos - CONTENT_X;
        var control = HubClusterLayout.at(localX, localY, CONTENT_WIDTH);
        if (control != null && control != HubClusterLayout.Control.FILTER_MODE
                && control != HubClusterLayout.Control.COMPONENTS) {
            this.clickClusterSettings(
                    target, control,
                    event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT,
                    event.hasShiftDown());
            return true;
        }
        if (localY < FILTER_HEADER) {
            if (this.clickClusterPicker(localX, localY, 6)) {
                return true;
            }
            if (control == null) return true;
            ItemFilter edited = control == HubClusterLayout.Control.FILTER_MODE
                    ? filter.withMode(
                            filter.mode() == ItemFilter.Mode.WHITELIST
                                    ? ItemFilter.Mode.BLACKLIST
                                    : ItemFilter.Mode.WHITELIST)
                    : filter.withComponentSensitive(!filter.componentSensitive());
            this.send(target, target.settings().withFilter(edited));
            return true;
        }

        int index = this.filterRowAt(event.x(), event.y());
        if (index >= 0) {
            ItemFilter edited = removeEntry(filter, index);
            if (edited != null) {
                this.send(target, target.settings().withFilter(edited));
            }
        }
        return true;
    }

    /** Removes the nth entry of the flattened list, in the same order {@link #filterRows} lays it out. */
    private static @Nullable ItemFilter removeEntry(ItemFilter filter, int index) {
        if (index < filter.items().size()) {
            List<ItemResource> items = new ArrayList<>(filter.items());
            items.remove(index);
            return filter.withItems(items);
        }
        index -= filter.items().size();
        if (index < filter.tags().size()) {
            List<Identifier> tags = new ArrayList<>(filter.tags());
            tags.remove(index);
            return filter.withTags(tags);
        }
        index -= filter.tags().size();
        if (index < filter.mods().size()) {
            List<String> mods = new ArrayList<>(filter.mods());
            mods.remove(index);
            return filter.withMods(mods);
        }
        return null;
    }

    /** Clicking one of your own items lists it, or unlists it if it is already there. */
    private void toggleFilterItem(ItemResource resource) {
        ClusterInfo target = this.byLink(this.inspected);
        if (target == null) {
            return;
        }

        ItemFilter filter = target.settings().filter();
        List<ItemResource> items = new ArrayList<>(filter.items());
        boolean removed = items.removeIf(entry -> entry.getItem() == resource.getItem());
        if (!removed) {
            items.add(resource);
        }
        this.send(target, target.settings().withFilter(filter.withItems(items)));
    }

    /** Adds whatever the box holds: {@code #tag}, {@code @mod}, or an item id. */
    private void addFilterEntry(String raw) {
        ClusterInfo target = this.byLink(this.inspected);
        String text = raw.trim();
        if (target == null || text.isEmpty()) {
            return;
        }

        ItemFilter filter = target.settings().filter();
        ItemFilter edited;
        if (text.startsWith("#")) {
            Identifier id = Identifier.tryParse(text.substring(1));
            if (id == null) {
                return;
            }
            List<Identifier> tags = new ArrayList<>(filter.tags());
            tags.add(id);
            edited = filter.withTags(tags);
        } else if (text.startsWith("@")) {
            List<String> mods = new ArrayList<>(filter.mods());
            mods.add(text.substring(1));
            edited = filter.withMods(mods);
        } else {
            Identifier id = Identifier.tryParse(text);
            Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                return;
            }
            List<ItemResource> items = new ArrayList<>(filter.items());
            items.add(ItemResource.of(new net.minecraft.world.item.ItemStack(item)));
            edited = filter.withItems(items);
        }

        this.send(target, target.settings().withFilter(edited));
        if (this.filterEntry != null) {
            this.filterEntry.setValue("");
        }
    }

    // ------------------------------------------------- tab 6 — Diagnostics

    /**
     * The Diagnostics tab (§6, tab 6) — §10's promise that budgets are visible rather than hidden.
     *
     * <p>Every figure here is measured, not modelled: the scan cost is the moving average the scanner keeps of
     * ticks it actually worked on, and the rebuild rate is a real sliding-window count. The scan line is
     * coloured against the 0.5 ms/tick budget §10 commits to, because the number only means something next to
     * the promise it is being held against — and a player deciding whether this mod is what is costing them
     * tick time should be able to read that off the screen instead of guessing.
     *
     * <p>Rows for a feature this network is not using are absent rather than shown as zero, on the same rule as
     * the missing tabs: an empty row reads as a broken feature. That is a per-network rule, not a per-phase one
     * — the comment here used to say crafting jobs, uplink status and Tool Links "do not exist yet", and went
     * on saying it for three phases after all three shipped, with the Tool Links row rendering forty lines
     * below it. §6 names six things this tab reports; all six are now here.
     */
    private void drawDiagnostics(GuiGraphicsExtractor graphics) {
        NetworkDiagnostics diagnostics = this.menu.diagnostics();

        int online = 0;
        int used = 0;
        int total = 0;
        long items = 0;
        for (ClusterInfo info : this.menu.clusters()) {
            if (info.online()) {
                online++;
            }
            used += info.usedSlots();
            total += info.totalSlots();
            items += info.items();
        }
        int offline = this.menu.clusters().size() - online;

        // §10 — the three numbers this tab exists for, before the table rather than inside it. Scan cost is
        // what anybody opens this tab to find out, and it was the first of fourteen identical rows: a figure
        // that decides whether this mod is what is costing you tick time should not have to be found.
        //
        // Each bar is the figure against the budget §10 commits to, because a number only means something next
        // to the promise it is being held against.
        int y = CONTENT_Y + 6;
        int statWidth = (CONTENT_WIDTH - 12) / 3;
        this.diagnosticStat(
                graphics,
                CONTENT_X + 6,
                y,
                statWidth,
                "gui.vstorage.hub.diag.scan",
                String.format(java.util.Locale.ROOT, "%.3f ms", diagnostics.scanAverageMillis()),
                (float) (diagnostics.scanAverageMillis() / NetworkDiagnostics.SCAN_BUDGET_MILLIS),
                diagnostics.withinScanBudget() ? OK_COLOUR : WARN_COLOUR);
        this.diagnosticStat(
                graphics,
                CONTENT_X + 6 + statWidth,
                y,
                statWidth,
                "gui.vstorage.hub.diag.scan_peak",
                String.format(java.util.Locale.ROOT, "%.3f ms", diagnostics.scanLastMillis()),
                (float) (diagnostics.scanLastMillis() / NetworkDiagnostics.SCAN_BUDGET_MILLIS),
                VSPanel.TEXT_DIM);
        this.diagnosticStat(
                graphics,
                CONTENT_X + 6 + statWidth * 2,
                y,
                statWidth,
                "gui.vstorage.hub.diag.rebuilds",
                String.format(java.util.Locale.ROOT, "%.0f / min", diagnostics.rebuildsPerMinute()),
                (float) (diagnostics.rebuildsPerMinute() / 60.0),
                VSPanel.TEXT);
        y += 34;

        y = this.diagnosticRow(
                graphics,
                y,
                "gui.vstorage.hub.diag.scanned",
                Component.translatable(
                        "gui.vstorage.hub.diag.scanned_value",
                        diagnostics.trackedClusters(),
                        diagnostics.backedOffClusters()),
                VSPanel.TEXT);

        y += 4;
        y = this.diagnosticRow(
                graphics,
                y,
                "gui.vstorage.hub.diag.clusters",
                Component.literal(Integer.toString(this.menu.clusters().size())),
                VSPanel.TEXT);
        y = this.diagnosticRow(
                graphics,
                y,
                "gui.vstorage.hub.diag.slots",
                Component.translatable("gui.vstorage.hub.slots", used, total),
                VSPanel.TEXT);
        y = this.diagnosticRow(
                graphics,
                y,
                "gui.vstorage.hub.diag.items",
                Component.literal(VSPanel.fullCount(items)),
                VSPanel.TEXT);
        y = this.diagnosticRow(
                graphics,
                y,
                "gui.vstorage.hub.diag.nodes",
                Component.literal(Integer.toString(diagnostics.nodeCount())),
                VSPanel.TEXT);

        if (diagnostics.toolLinks() > 0) {
            // §4.10 — absent rather than zero on a network with no Tool Link, which is the rule the rest of
            // this tab follows. Coloured as a verdict, because "one of these is adopting nothing" is exactly
            // the state the block cannot show you.
            y = this.diagnosticRow(
                    graphics,
                    y,
                    "gui.vstorage.hub.diag.stations",
                    Component.translatable(
                            "gui.vstorage.hub.diag.stations.value",
                            diagnostics.linkedStations(),
                            diagnostics.toolLinks()),
                    diagnostics.linkedStations() == diagnostics.toolLinks() ? OK_COLOUR : WARN_COLOUR);
        }

        if (diagnostics.craftingJobs() > 0) {
            // §4.6 — a stalled job is one that cannot get its ingredients, and it is the only state here a
            // player has to act on, so the row is coloured as a verdict and says the stalled count out loud
            // rather than leaving "8 jobs" to mean either everything or nothing.
            y = this.diagnosticRow(
                    graphics,
                    y,
                    "gui.vstorage.hub.diag.jobs",
                    diagnostics.stalledJobs() > 0
                            ? Component.translatable(
                                    "gui.vstorage.hub.diag.jobs.stalled",
                                    diagnostics.craftingJobs(),
                                    diagnostics.stalledJobs())
                            : Component.translatable(
                                    "gui.vstorage.hub.diag.jobs.value", diagnostics.craftingJobs()),
                    diagnostics.stalledJobs() > 0 ? WARN_COLOUR : VSPanel.TEXT);
        }

        if (diagnostics.tier().connects() || diagnostics.uplinkObstructed()) {
            // §4.11 — absent on a network with no wireless at all, present the moment there is any, because
            // "you built a Resonator and the network is still local-only" is a thing worth being able to read.
            // An obstructed uplink shows even when the tier it would have granted is not the network's best,
            // since a beacon that has lost its pyramid is a repair job either way.
            y = this.diagnosticRow(
                    graphics,
                    y,
                    "gui.vstorage.hub.diag.wireless",
                    diagnostics.uplinkObstructed()
                            ? Component.translatable("gui.vstorage.hub.diag.wireless.obstructed")
                            : Component.translatable(diagnostics.tier().translationKey()),
                    diagnostics.uplinkObstructed() ? WARN_COLOUR : OK_COLOUR);
        }

        y += 4;
        // The two rows that are a verdict rather than a measurement, so they are coloured: an offline cluster
        // and a hub conflict are both "this is why the thing you expected is not happening".
        y = this.diagnosticRow(
                graphics,
                y,
                "gui.vstorage.hub.diag.offline",
                Component.literal(Integer.toString(offline)),
                offline == 0 ? OK_COLOUR : WARN_COLOUR);
        this.diagnosticRow(
                graphics,
                y,
                "gui.vstorage.hub.diag.hubs",
                Component.literal(Integer.toString(diagnostics.hubCount())),
                diagnostics.hubCount() == 1 ? OK_COLOUR : WARN_COLOUR);

        if (diagnostics.networkCount() > 1) {
            // Only worth saying when it is true, and when it is true it is usually the answer to "why is half
            // my storage missing" — a cut trim run leaves two networks and one of them has no hub.
            graphics.text(
                    this.font,
                    Component.translatable("gui.vstorage.hub.diag.networks", diagnostics.networkCount()),
                    CONTENT_X + 6,
                    CONTENT_Y + CONTENT_HEIGHT - 12,
                    VSPanel.TEXT_DIM,
                    false);
        }
    }

    /** One label-and-value line, returning the next line's y so the caller never counts pixels. */
    private int diagnosticRow(
            GuiGraphicsExtractor graphics, int y, String labelKey, Component value, int valueColour) {
        graphics.text(this.font, Component.translatable(labelKey), CONTENT_X + 6, y, VSPanel.TEXT_DIM, false);
        graphics.text(this.font, value, CONTENT_X + 132, y, valueColour, false);
        return y + 12;
    }

    // ------------------------------------------------------------------ input

    @Override
    protected void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractTooltip(graphics, mouseX, mouseY);
        int hoveredTab = this.tabAt(mouseX - this.leftPos, mouseY - this.topPos);
        if (hoveredTab >= 0) {
            graphics.setTooltipForNextFrame(this.font,
                    List.of(Component.translatable(Tab.values()[hoveredTab].translationKey)),
                    Optional.empty(), mouseX, mouseY);
            return;
        }
        if (this.tab == Tab.FILTER && this.adoptedCluster() != null) {
            var control = HubClusterLayout.at(mouseX - this.leftPos - CONTENT_X,
                    mouseY - this.topPos - CONTENT_Y, CONTENT_WIDTH);
            if (control != null) {
                var settings = this.adoptedCluster().settings();
                Component label = switch (control) {
                    case FILTER_MODE -> Component.translatable(settings.filter().mode() == ItemFilter.Mode.WHITELIST
                            ? "gui.vstorage.hub.filter.whitelist" : "gui.vstorage.hub.filter.blacklist");
                    case COMPONENTS -> Component.translatable(settings.filter().componentSensitive()
                            ? "gui.vstorage.hub.filter.components_on" : "gui.vstorage.hub.filter.components_off");
                    case STICKY -> Component.translatable(settings.sticky()
                            ? "gui.vstorage.hub.cluster.sticky_on" : "gui.vstorage.hub.cluster.sticky_off");
                    case GUARD -> Component.translatable("gui.vstorage.hub.cluster.guard", settings.capacityGuard());
                    case VOID -> Component.translatable(settings.voidOverflow()
                            ? "gui.vstorage.hub.cluster.void_on" : "gui.vstorage.hub.cluster.void_off");
                    case STRATEGY -> Component.translatable(strategyKey(settings.extractStrategy()));
                };
                graphics.setTooltipForNextFrame(this.font, List.of(label), Optional.empty(), mouseX, mouseY);
            }
        }
        // Drawn from this pass for the reason the terminal's overlays are: it runs outside the panel's
        // translation and above the slots, so a dropdown reaching past the content inset is not clipped by the
        // scissor extractLabels sets.
        if (this.picker != null && this.picker.isOpen() && this.pickerTop() >= 0) {
            this.picker.draw(graphics, mouseX, mouseY, this.pickerLeft(), this.pickerTop(), this.pickerWidth());
        }
        if (this.tab != Tab.PRIORITY) {
            return;
        }
        int index = this.rowAt(mouseX, mouseY);
        if (index < 0 || index >= this.ladder.size()) {
            return;
        }

        ClusterInfo info = this.ladder.get(index);
        List<Component> lines = new ArrayList<>(5);
        lines.add(info.typeName());
        lines.add(Component.translatable(
                        "gui.vstorage.hub.priorities",
                        info.settings().insertPriority(),
                        info.settings().extractPriority())
                .withStyle(ChatFormatting.GRAY));
        // The container count used to be here and is now the row's second line, where it can be compared with
        // the rows above and below it. A tooltip that repeats the row is a tooltip that teaches the player it
        // is not worth opening.
        if (!info.authored()) {
            lines.add(Component.translatable("gui.vstorage.hub.default").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (!info.online()) {
            lines.add(Component.translatable("gui.vstorage.hub.offline").withStyle(ChatFormatting.DARK_GRAY));
        }
        lines.add(Component.translatable("gui.vstorage.hub.row_hint").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("gui.vstorage.hub.axis_hint", Component.translatable(this.axis.translationKey))
                .withStyle(ChatFormatting.DARK_GRAY));
        graphics.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
    }

    /**
     * The Priority ladder's row under a screen position, or -1.
     *
     * <p>The ladder's alone, and its rows are taller than every other list's — see {@link #LADDER_ROW_HEIGHT}.
     * Every caller is a ladder gesture: the hover, the tooltip, the click and the drop.
     */
    private int rowAt(double mouseX, double mouseY) {
        int x = (int) mouseX - this.leftPos - CONTENT_X;
        int y = (int) mouseY - this.topPos - CONTENT_Y - 2;
        if (x < 0 || x >= CONTENT_WIDTH || y < 0 || y >= CONTENT_HEIGHT) {
            return -1;
        }
        return this.scrollRow + y / LADDER_ROW_HEIGHT;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!this.overContent(mouseX, mouseY) || scrollY == 0.0) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }

        if (this.tab == Tab.MAP) {
            this.mapZoom = Math.clamp(this.mapZoom * (scrollY > 0 ? 1.2F : 1.0F / 1.2F), 0.05F, 8.0F);
            return true;
        }

        int size = switch (this.tab) {
            case PRIORITY -> this.ladder.size();
            case RESERVES -> this.menu.reserves().size();
            case FLOW -> this.menu.flow() == null ? 0 : this.menu.flow().entries().size();
            case GROUPS -> this.menu.groups().size();
            case FILTER -> {
                ClusterInfo target = this.byLink(this.inspected);
                yield target == null ? 0 : filterRows(target.settings().filter()).size();
            }
            default -> 0;
        };
        int max = Math.max(
                0, size - CONTENT_HEIGHT / (this.tab == Tab.PRIORITY ? LADDER_ROW_HEIGHT : ROW_HEIGHT));
        this.scrollRow = Math.clamp(this.scrollRow - (int) Math.signum(scrollY), 0, max);
        return true;
    }

    private boolean overContent(double mouseX, double mouseY) {
        int x = (int) mouseX - this.leftPos - CONTENT_X;
        int y = (int) mouseY - this.topPos - CONTENT_Y;
        return x >= 0 && y >= 0 && x < CONTENT_WIDTH && y < CONTENT_HEIGHT;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        // Before the boxes: while the dropdown is up, Escape means "put this list away" rather than "close the
        // screen". Every other key still reaches whichever box has focus, which is what makes the picker
        // something you type at rather than something you leave and come back to.
        if (this.picker != null && this.picker.keyPressed(event.key())) {
            return true;
        }
        if (this.tab == Tab.FILTER
                && this.filterEntry != null
                && this.filterEntry.isFocused()
                && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
            this.addFilterEntry(this.filterEntry.getValue());
            return true;
        }
        if (this.reserveEntry != null
                && this.reserveEntry.isFocused()
                && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
            this.addReserveEntry(this.reserveEntry.getValue());
            return true;
        }
        if (this.reserveEntry != null && this.reserveEntry.isFocused() && event.key() != GLFW.GLFW_KEY_ESCAPE) {
            this.reserveEntry.keyPressed(event);
            return true;
        }
        if (this.filterEntry != null && this.filterEntry.isFocused() && event.key() != GLFW.GLFW_KEY_ESCAPE) {
            if (this.filterEntry.keyPressed(event)) {
                return true;
            }
            // The box swallows hotbar keys while it has focus; escape still has to close the screen, because a
            // box you cannot leave is a trap.
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // The dropdown owns every click inside it, including the ones that land between rows — the list it is
        // drawn over is the one being edited, and a click falling through would delete an entry the player was
        // reaching past.
        if (this.picker != null
                && this.pickerTop() >= 0
                && this.picker.click(
                        event.x(), event.y(), this.pickerLeft(), this.pickerTop(), this.pickerWidth())) {
            return true;
        }
        if (this.filterEntry != null
                && this.filterEntry.isFocused()
                && !this.filterEntry.isMouseOver(event.x(), event.y())) {
            this.filterEntry.setFocused(false);
        }
        int clickedTab = this.tabAt((int) event.x() - this.leftPos, (int) event.y() - this.topPos);
        if (clickedTab >= 0) {
            this.select(Tab.values()[clickedTab]);
            return true;
        }
        // These widgets live inside the content panel. Let native widget dispatch focus/click them before
        // the panel's list handler swallows its background; previously even the picker button was unreachable.
        EditBox entry = this.activeEntry();
        Button pickerButton = this.tab == Tab.FILTER ? this.filterPickerButton
                : this.tab == Tab.RESERVES ? this.reservePickerButton : null;
        if ((entry != null && entry.visible && entry.isMouseOver(event.x(), event.y()))
                || (pickerButton != null && pickerButton.visible && pickerButton.isMouseOver(event.x(), event.y())))
            return super.mouseClicked(event, doubleClick);
        if (this.overContent(event.x(), event.y())) {
            return switch (this.tab) {
                case MAP -> this.clickMap(event);
                case PRIORITY -> this.clickLadder(event);
                case FLOW -> this.clickFlow(event);
                case GROUPS -> this.clickGroups(event);
                case FILTER -> this.clickFilter(event);
                case RESERVES -> this.clickReserves(event);
                // Diagnostics is a read-out, not a control surface: it swallows the click rather than letting
                // it fall through to a slot behind the panel.
                case DIAGNOSTICS -> true;
            };
        }

        // §5.3 — clicking an item in your own inventory is how a reserve is added, because the alternative is a
        // search box that duplicates the terminal's. The Flow tab asks its question the same way, for the same
        // reason: the item you want to reason about is nearly always one you are holding.
        Slot slot = this.getHoveredSlot();
        if (slot != null && slot.hasItem()) {
            if (this.tab == Tab.RESERVES) {
                ClientPacketDistributor.sendToServer(new SetReservePayload(
                        this.menu.containerId, ItemResource.of(slot.getItem()), slot.getItem().getMaxStackSize()));
                return true;
            }
            if (this.tab == Tab.FLOW) {
                this.askFlow(
                        ItemResource.of(slot.getItem()), this.flowExtract, slot.getItem().getCount());
                return true;
            }
            if (this.tab == Tab.FILTER) {
                this.toggleFilterItem(ItemResource.of(slot.getItem()));
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean clickMap(MouseButtonEvent event) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            this.panning = true;
            return true;
        }

        int centreX = this.leftPos + CONTENT_X + CONTENT_WIDTH / 2;
        int centreY = this.topPos + CONTENT_Y + CONTENT_HEIGHT / 2;
        long hub = this.menu.hubPos();

        for (ClusterInfo info : this.menu.clusters()) {
            int x = centreX + this.projectX(PackedPos.x(info.linkPos()) - PackedPos.x(hub));
            int y = centreY + this.projectZ(PackedPos.z(info.linkPos()) - PackedPos.z(hub));
            int size = 4 + Math.min(5, info.totalSlots() / 54);
            if (Math.abs(event.x() - x) <= size && Math.abs(event.y() - y) <= size) {
                this.inspected = info.linkPos();
                return true;
            }
        }
        this.inspected = Long.MIN_VALUE;
        return true;
    }

    private boolean clickLadder(MouseButtonEvent event) {
        int index = this.rowAt(event.x(), event.y());
        if (index < 0 || index >= this.ladder.size()) {
            return true;
        }
        ClusterInfo info = this.ladder.get(index);

        // Tested before the shift branch, so shift-clicking a stepper is the big step rather than a selection.
        // §6 renumbers a dragged ladder in steps of PRIORITY_STEP, so that is the step a nudge uses too — a
        // stepper that moved by one would put a row between two rungs of the ladder it is part of.
        int localX = (int) event.x() - this.leftPos - CONTENT_X;
        int delta = 0;
        if (localX >= LADDER_PLUS_X && localX < LADDER_PLUS_X + STEPPER_WIDTH) {
            delta = PRIORITY_STEP;
        } else if (localX >= LADDER_MINUS_X && localX < LADDER_MINUS_X + STEPPER_WIDTH) {
            delta = -PRIORITY_STEP;
        }
        if (delta != 0) {
            if (event.hasShiftDown()) {
                delta *= 5;
            }
            // Through the axis, which is the same rule the drag uses: a nudge and a drag that disagreed about
            // what "priority" meant would be two ladders in one list.
            this.send(info, this.axis.nudge(info.settings(), delta));
            this.inspected = info.linkPos();
            return true;
        }

        if (event.hasShiftDown()) {
            if (!this.selected.remove(info.linkPos())) {
                this.selected.add(info.linkPos());
            }
            return true;
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            // Right-click cycles the mode in place. It is the one per-row edit frequent enough to deserve a
            // gesture rather than a sub-screen.
            this.send(info, info.settings().withMode(nextMode(info.settings().mode())));
            return true;
        }

        this.dragging = info.linkPos();
        this.dragRow = index;
        this.inspected = info.linkPos();
        return true;
    }

    private boolean clickReserves(MouseButtonEvent event) {
        // Its own row arithmetic, because this table starts below the add-by-search box rather than at the top
        // of the pane. Sharing rowAt would have every click land one row out, which is the kind of thing that
        // reads as "the steppers do the wrong reserve" rather than as an offset.
        int localY = (int) event.y() - this.topPos - CONTENT_Y - RESERVE_HEADER;
        int index = localY < 0 ? -1 : this.scrollRow + localY / ROW_HEIGHT;
        List<NetworkItemEntry> reserves = this.menu.reserves();
        if (index < 0 || index >= reserves.size()) {
            return true;
        }

        NetworkItemEntry entry = reserves.get(index);
        int step = event.hasShiftDown() ? 64 : 1;
        int x = (int) event.x() - this.leftPos - CONTENT_X;
        int amount = entry.reserved();
        if (x >= PLUS_X && x < PLUS_X + STEPPER_WIDTH) {
            amount += step;
        } else if (x >= MINUS_X && x < MINUS_X + STEPPER_WIDTH) {
            amount -= step;
        } else if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            // Right-clicking the row clears the reserve, which is the same message with an amount of zero —
            // one representation for "no opinion" rather than a separate delete path.
            amount = 0;
        } else {
            return true;
        }

        ClientPacketDistributor.sendToServer(
                new SetReservePayload(this.menu.containerId, entry.resource(), Math.max(0, amount)));
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.panning) {
            this.mapPanX += (float) dragX;
            this.mapPanZ += (float) dragY;
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.panning = false;
        if (this.dragging == Long.MIN_VALUE) {
            return super.mouseReleased(event);
        }

        int target = this.rowAt(event.x(), event.y());
        long dragged = this.dragging;
        this.dragging = Long.MIN_VALUE;
        if (target >= 0 && target != this.dragRow) {
            this.reorder(dragged, Math.min(target, this.ladder.size() - 1));
            return true;
        }
        return super.mouseReleased(event);
    }

    /**
     * Moves a row and rewrites the whole ladder's priorities.
     *
     * <p>Renumbering everything rather than squeezing a value in between the neighbours is what makes §6's
     * promise — "drag to reorder, the numbers are written for you" — actually true: after any drag the ladder
     * is evenly spaced and the order on screen is exactly the order routing will use. The gap of
     * {@value #PRIORITY_STEP} leaves room to hand-edit a value between two rows without another renumber.
     */
    private void reorder(long dragged, int target) {
        List<ClusterInfo> rows = new ArrayList<>(this.ladder);
        ClusterInfo moving = this.byLink(dragged);
        if (moving == null) {
            return;
        }
        rows.remove(moving);
        rows.add(Math.clamp(target, 0, rows.size()), moving);

        for (int i = 0; i < rows.size(); i++) {
            ClusterInfo info = rows.get(i);
            int priority = (rows.size() - 1 - i) * PRIORITY_STEP;
            ClusterSettings settings = this.axis.write(info.settings(), priority);
            if (!settings.equals(info.settings()) || !info.authored()) {
                this.send(info, settings);
            }
        }
        this.ladder = rows;
    }

    /**
     * Switches which priority the ladder writes: insert, extract, or both at once.
     *
     * <p>Both-at-once is the default a player wants most of the time — "these drawers come first, whichever
     * way the item is going" — and the two single-axis modes are there for the setups §5.2 names, like an
     * archive that accepts readily and gives up last.
     */
    private void cycleAxis() {
        Axis[] values = Axis.values();
        this.axis = values[(this.axis.ordinal() + 1) % values.length];
        if (this.axisButton != null) {
            this.axisButton.setMessage(this.axisLabel());
        }
        this.rebuildLadder();
    }

    private Component axisLabel() {
        return Component.translatable("gui.vstorage.hub.axis", Component.translatable(this.axis.translationKey));
    }

    /** Applies the next mode to every selected row — the bulk edit of §6, tab 2. */
    private void bulkCycleMode() {
        if (this.selected.isEmpty()) {
            return;
        }
        for (ClusterInfo info : this.ladder) {
            if (this.selected.contains(info.linkPos())) {
                this.send(info, info.settings().withMode(nextMode(info.settings().mode())));
            }
        }
    }

    private static ClusterMode nextMode(ClusterMode mode) {
        ClusterMode[] values = ClusterMode.values();
        return values[(mode.ordinal() + 1) % values.length];
    }

    private @Nullable ClusterInfo byLink(long linkPos) {
        for (ClusterInfo info : this.menu.clusters()) {
            if (info.linkPos() == linkPos) {
                return info;
            }
        }
        return null;
    }

    private void send(ClusterInfo info, ClusterSettings settings) {
        ClientPacketDistributor.sendToServer(
                new ClusterSettingsPayload(this.menu.containerId, info.linkPos(), settings));
    }
}
