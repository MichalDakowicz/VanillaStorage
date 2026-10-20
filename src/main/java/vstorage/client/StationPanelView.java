package vstorage.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.lwjgl.glfw.GLFW;
import vstorage.client.screen.TerminalScreen;
import vstorage.client.screen.VSPanel;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.StationPanelActionPayload;
import vstorage.network.payload.StationPanelSyncPayload;
import vstorage.network.sync.NetworkItemEntry;
import vstorage.network.sync.StationEntry;
import vstorage.settings.TerminalGeometry;

/** Terminal item pane and Tool Link tabs around a workstation's own container screen. */
public final class StationPanelView {
    private StationPanelView() {}

    private static final int CELL = 18;
    private static final int PAD = 5;
    private static final int GAP = 3;
    private static final int MAX_TABS = 4;
    private static final int POLL_TICKS = 20;

    private static int containerId = -1;
    private static long stationPos = Long.MIN_VALUE;
    private static long revision = Long.MIN_VALUE;
    private static NetworkStatus status = NetworkStatus.INERT;
    private static List<NetworkItemEntry> items = List.of();
    private static List<NetworkItemEntry> allItems = List.of();
    private static List<StationEntry> stations = List.of();
    private static int scrollRow;
    private static int stationScroll;
    private static int ticks;
    private static ItemResource armed = ItemResource.EMPTY;
    private static int armedAt;
    private static int switchPendingUntil = Integer.MIN_VALUE;
    private static String query = "";
    private static boolean searchFocused;
    private static boolean expandedForCrampedScreen;
    private static double cursorX;
    private static double cursorY;
    private static boolean restoreCursor;
    private static Screen transitionOrigin;
    private static boolean inventoryPress;

    static boolean isSwitchPending() {
        return ticks < switchPendingUntil;
    }

    /** Public only for optional overlay placement; reuse current layout rather than a second station model. */
    public static List<net.minecraft.client.renderer.Rect2i> overlayAreas(Screen screen) {
        if (!active(screen)) return List.of();
        var at = layout(screen);
        var areas = new ArrayList<net.minecraft.client.renderer.Rect2i>();
        areas.add(new net.minecraft.client.renderer.Rect2i(at.x, at.y, at.width, at.height()));
        areas.add(new net.minecraft.client.renderer.Rect2i(at.nativeLeft, at.nativeTop, at.nativeWidth, at.nativeHeight));
        areas.add(new net.minecraft.client.renderer.Rect2i(at.tabsX, at.tabsY, CELL, MAX_TABS * (CELL + GAP)));
        if (at.inline) areas.add(new net.minecraft.client.renderer.Rect2i(at.inventoryLeft(), at.inventoryTop,
                TerminalGeometry.inventoryCardWidth(), TerminalGeometry.INVENTORY_CARD_HEIGHT));
        return areas;
    }

    static int inlineStationHeight(Screen screen) {
        if (!active(screen)) {
            return 0;
        }
        Layout at = layout(screen);
        return at.inline ? at.stationHeight : 0;
    }

    public static void register(IEventBus bus) {
        bus.addListener(StationPanelView::onOpening);
        bus.addListener(StationPanelView::onRenderBefore);
        bus.addListener(StationPanelView::onRender);
        bus.addListener(StationPanelView::onClick);
        bus.addListener(StationPanelView::onDrag);
        bus.addListener(StationPanelView::onRelease);
        bus.addListener(StationPanelView::onScroll);
        bus.addListener(StationPanelView::onCharacter);
        bus.addListener(StationPanelView::onKey);
        bus.addListener(StationPanelView::onTick);
    }

    public static void apply(StationPanelSyncPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        if (containerId != payload.containerId() && !isSwitchPending()) {
            scrollRow = 0;
            stationScroll = 0;
        }
        containerId = payload.containerId();
        stationPos = payload.stationPos();
        revision = payload.revision();
        status = payload.status();
        int previousScroll = scrollRow;
        allItems = new ArrayList<>(payload.entries());
        allItems.sort(Comparator.comparing(row -> row.resource().toStack(1).getHoverName().getString(),
                String.CASE_INSENSITIVE_ORDER));
        rebuildItems();
        scrollRow = previousScroll;
        stations = payload.stations();
        positionVanilla(minecraft.gui.screen());
    }

    private static void rebuildItems() {
        String needle = query.toLowerCase(Locale.ROOT);
        items = needle.isEmpty() ? allItems : allItems.stream()
                .filter(row -> row.resource().toStack(1).getHoverName().getString()
                        .toLowerCase(Locale.ROOT).contains(needle))
                .toList();
        scrollRow = 0;
    }

    public static void clear() {
        containerId = -1;
        stationPos = Long.MIN_VALUE;
        revision = Long.MIN_VALUE;
        status = NetworkStatus.INERT;
        items = List.of();
        allItems = List.of();
        stations = List.of();
        scrollRow = 0;
        stationScroll = 0;
        armed = ItemResource.EMPTY;
        query = "";
        searchFocused = false;
        expandedForCrampedScreen = false;
        switchPendingUntil = Integer.MIN_VALUE;
        restoreCursor = false;
        transitionOrigin = null;
        inventoryPress = false;
    }

    private static boolean active(Screen screen) {
        Minecraft minecraft = Minecraft.getInstance();
        return containerId >= 0 && screen != null && !(screen instanceof TerminalScreen)
                && minecraft.player != null
                && minecraft.player.containerMenu.containerId == containerId;
    }

    private static void onOpening(ScreenEvent.Opening event) {
        if (containerId >= 0 && event.getNewScreen() != event.getCurrentScreen()) {
            if (isSwitchPending()) {
                containerId = -1;
                restoreCursor = true;
            } else {
                clear();
            }
        }
    }

    private static void onTick(ClientTickEvent.Post event) {
        ticks++;
        Minecraft minecraft = Minecraft.getInstance();
        if (restoreCursor && minecraft.gui.screen() == transitionOrigin && ticks >= switchPendingUntil) {
            restoreCursor = false;
            transitionOrigin = null;
        }
        if (restoreCursor && minecraft.gui.screen() != transitionOrigin
                && (active(minecraft.gui.screen())
                || minecraft.gui.screen() instanceof TerminalScreen)) {
            GLFW.glfwSetCursorPos(minecraft.getWindow().handle(), cursorX, cursorY);
            restoreCursor = false;
            transitionOrigin = null;
            if (minecraft.gui.screen() instanceof TerminalScreen) {
                clear();
            }
        }
        if (active(minecraft.gui.screen()) && ticks % POLL_TICKS == 0) {
            send(StationPanelActionPayload.Action.REFRESH, ItemResource.EMPTY, 0, revision, false);
        }
    }

    private static boolean vanillaPage(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?>)
                || screen instanceof TerminalScreen
                || !screen.getClass().getName().startsWith("net.minecraft.client.gui.screens.inventory.")) {
            return false;
        }
        return stations.stream().anyMatch(row -> row.stationPos() == stationPos && row.linked() && row.loaded()
                && "minecraft".equals(BuiltInRegistries.ITEM.getKey(row.icon().toStack(1).getItem())
                        .getNamespace()));
    }

    private static int stationContentHeight(AbstractContainerScreen<?> screen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            int inventoryY = Integer.MAX_VALUE;
            int stationBottom = 0;
            for (Slot slot : screen.getMenu().slots) {
                if (slot.container == minecraft.player.getInventory()
                        && slot.getContainerSlot() >= 9 && slot.getContainerSlot() < 36) {
                    inventoryY = Math.min(inventoryY, slot.y);
                } else if (slot.container != minecraft.player.getInventory()) {
                    stationBottom = Math.max(stationBottom, slot.y + CELL);
                }
            }
            if (inventoryY != Integer.MAX_VALUE) {
                return Math.max(36, Math.max(inventoryY - 12, stationBottom + 2));
            }
        }
        return Math.max(36, screen.getImageHeight() - TerminalGeometry.INVENTORY_CARD_HEIGHT);
    }

    /** Vanilla workstation occupies crafting section between network grid and player inventory. */
    private static Layout layout(Screen screen) {
        int physicalHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int nativeWidth = screen instanceof AbstractContainerScreen<?> container
                ? container.getImageWidth() : 176;
        int nativeHeight = screen instanceof AbstractContainerScreen<?> container
                ? container.getImageHeight() : 166;
        int nativeLeft = screen instanceof AbstractContainerScreen<?> container
                ? container.getLeftPos() : (screen.width - nativeWidth) / 2;
        int nativeTop = screen instanceof AbstractContainerScreen<?> container
                ? container.getTopPos() : (screen.height - nativeHeight) / 2;
        int stationHeight = screen instanceof AbstractContainerScreen<?> container
                ? stationContentHeight(container) : 0;
        int fixed = 25 + GAP + stationHeight + GAP + TerminalGeometry.INVENTORY_CARD_HEIGHT;
        if (vanillaPage(screen) && physicalHeight >= fixed + CELL
                && screen.width >= nativeWidth + 2 * (CELL + GAP)) {
            int rows = Math.clamp((physicalHeight - fixed) / CELL, 1, 8);
            int columns = Math.clamp((nativeWidth - 2 * PAD) / CELL, 1, 9);
            int width = 2 * PAD + columns * CELL;
            int y = (physicalHeight - fixed - rows * CELL) / 2;
            int x = nativeLeft + (nativeWidth - width) / 2;
            int tabsX = Math.min(screen.width - CELL, nativeLeft + nativeWidth + GAP);
            int pageTop = y + 25 + rows * CELL + GAP;
            return new Layout(x, y, width, rows, columns, tabsX, pageTop + 2,
                    false, 0, true, nativeLeft, pageTop, nativeWidth, nativeHeight, stationHeight,
                    pageTop + stationHeight + GAP);
        }
        int rightSpace = screen.width - nativeLeft - nativeWidth;
        int leftSpace = nativeLeft;
        boolean right = rightSpace > leftSpace;
        int space = Math.max(rightSpace, leftSpace);
        int columns = Math.clamp((space - GAP - 2 * PAD) / CELL, 1, 3);
        int width = 2 * PAD + columns * CELL;
        int x = right ? nativeLeft + nativeWidth + GAP : nativeLeft - GAP - width;
        x = Math.clamp(x, 0, Math.max(0, screen.width - width));
        int rows = Math.clamp((nativeHeight - 45) / CELL, 3, 8);
        int y = Math.clamp(nativeTop, 0, Math.max(0, physicalHeight - 45 - rows * CELL));
        int tabsX = right ? Math.max(0, nativeLeft - CELL - GAP)
                : Math.min(screen.width - CELL, nativeLeft + nativeWidth + GAP);
        return new Layout(x, y, width, rows, columns, tabsX, y + 2,
                space < width + GAP, right ? screen.width - CELL : 0, false,
                nativeLeft, nativeTop, nativeWidth, nativeHeight, 0, 0);
    }

    private record Layout(
            int x, int y, int width, int rows, int columns, int tabsX, int tabsY,
            boolean cramped, int compactX, boolean inline, int nativeLeft, int nativeTop,
            int nativeWidth, int nativeHeight, int stationHeight, int inventoryTop) {
        int gridX() { return x + PAD; }
        int gridY() { return y + 20; }
        int height() { return (inline ? 25 : 45) + rows * CELL; }
        int depositX() { return inline ? x - CELL - GAP : x + width - PAD - CELL; }
        int depositY() { return inline ? y + 2 : gridY() + rows * CELL + 5; }
        int inventoryLeft() { return nativeLeft + (nativeWidth - TerminalGeometry.inventoryCardWidth()) / 2; }
    }

    private static void positionVanilla(Screen screen) {
        if (!active(screen)) {
            return;
        }
        Layout at = layout(screen);
        if (!at.inline || !(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        int physicalHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int centeredTop = (physicalHeight - container.getImageHeight()) / 2;
        int pageHeight = physicalHeight + 2 * (at.nativeTop - centeredTop);
        if (screen.height != pageHeight) {
            // Vanilla backgrounds often use (height - imageHeight) / 2 instead of topPos. Resizing the
            // screen's layout coordinates moves background, slots, and child widgets together.
            screen.resize(screen.width, pageHeight);
        }
    }

    private static void onRenderBefore(ScreenEvent.Render.Pre event) {
        positionVanilla(event.getScreen());
    }

    private static void onRender(ScreenEvent.Render.Post event) {
        if (!active(event.getScreen())) {
            return;
        }
        Layout at = layout(event.getScreen());
        GuiGraphicsExtractor graphics = event.getGuiGraphics();
        graphics.nextStratum();
        if (at.cramped) {
            VSPanel.sideTab(graphics, at.compactX, 0, CELL, expandedForCrampedScreen,
                    over(event.getMouseX(), event.getMouseY(), at.compactX, 0, CELL, CELL));
            graphics.text(Minecraft.getInstance().font, Component.literal("I"),
                    at.compactX + 7, 5, VSPanel.LABEL, false);
            if (!expandedForCrampedScreen) {
                return;
            }
        }
        VSPanel.panel(graphics, at.x, at.y, at.width, at.height());
        if (at.inline) {
            graphics.text(Minecraft.getInstance().font,
                    Component.translatable("gui.vstorage.station_panel.terminal"),
                    at.x + PAD, at.y + 6, VSPanel.LABEL, false);
            Component search = searchFocused || !query.isEmpty()
                    ? Component.literal(">" + query + (searchFocused ? "_" : ""))
                    : Component.translatable("gui.vstorage.search");
            graphics.text(Minecraft.getInstance().font,
                    VSPanel.clip(Minecraft.getInstance().font, search, at.width - 92),
                    at.x + 88, at.y + 6, VSPanel.LABEL, false);
        } else {
            Component title = searchFocused || !query.isEmpty()
                    ? Component.literal(">" + query + (searchFocused ? "_" : ""))
                    : Component.translatable("gui.vstorage.station_panel.items");
            graphics.text(Minecraft.getInstance().font,
                    VSPanel.clip(Minecraft.getInstance().font, title, at.width - 8),
                    at.x + PAD, at.y + 6, VSPanel.LABEL, false);
        }
        if (over(event.getMouseX(), event.getMouseY(), at.x, at.y, at.width, 19)) {
            graphics.setTooltipForNextFrame(Minecraft.getInstance().font,
                    List.of(Component.translatable("gui.vstorage.station_panel.search_hint")),
                    Optional.empty(), event.getMouseX(), event.getMouseY());
        }
        VSPanel.inset(graphics, at.gridX() - 2, at.gridY() - 2,
                at.columns * CELL + 4, at.rows * CELL + 4);
        int first = scrollRow * at.columns;
        for (int slot = 0; slot < at.rows * at.columns; slot++) {
            int x = at.gridX() + slot % at.columns * CELL;
            int y = at.gridY() + slot / at.columns * CELL;
            VSPanel.slot(graphics, x, y);
            if (first + slot < items.size()) {
                NetworkItemEntry row = items.get(first + slot);
                graphics.item(row.resource().toStack(1), x, y);
                graphics.itemDecorations(Minecraft.getInstance().font, row.resource().toStack(1), x, y,
                        VSPanel.shortCount(row.count()));
                if (over(event.getMouseX(), event.getMouseY(), x, y, CELL, CELL)) {
                    graphics.fill(x, y, x + 16, y + 16, VSPanel.HOVER);
                    graphics.setTooltipForNextFrame(Minecraft.getInstance().font,
                            List.of(row.resource().toStack(1).getHoverName(),
                                    Component.literal(Long.toString(row.count()))),
                            Optional.empty(), event.getMouseX(), event.getMouseY());
                }
            }
        }
        boolean depositHovered = over(event.getMouseX(), event.getMouseY(),
                at.depositX(), at.depositY(), CELL, CELL);
        VSPanel.sideTab(graphics, at.depositX(), at.depositY(), CELL, false, depositHovered);
        graphics.text(Minecraft.getInstance().font, Component.literal("↓"),
                at.depositX() + 5, at.depositY() + 5, VSPanel.LABEL, false);
        if (depositHovered) {
            graphics.setTooltipForNextFrame(Minecraft.getInstance().font,
                    List.of(Component.translatable("gui.vstorage.deposit.tooltip")),
                    Optional.empty(), event.getMouseX(), event.getMouseY());
        }
        drawTabs(graphics, event.getMouseX(), event.getMouseY(), at);
        if (items.isEmpty()) {
            graphics.text(Minecraft.getInstance().font,
                    VSPanel.clip(Minecraft.getInstance().font,
                            Component.translatable(status == NetworkStatus.ACTIVE
                                    ? "gui.vstorage.empty.network" : "gui.vstorage.station_panel.offline"),
                            at.columns * CELL),
                    at.gridX(), at.gridY() + 4, VSPanel.LABEL, false);
        }
        if (at.inline) {
            drawVanillaInventory(graphics, event.getMouseX(), event.getMouseY(), at);
        }
    }

    private static void drawVanillaInventory(GuiGraphicsExtractor graphics, int mouseX, int mouseY, Layout at) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        // Cover native inventory half; station controls above this line remain fully native and interactive.
        graphics.fill(at.nativeLeft, at.nativeTop + at.stationHeight,
                at.nativeLeft + at.nativeWidth, at.nativeTop + at.nativeHeight, VSPanel.BACKGROUND);
        int x = at.inventoryLeft();
        int y = at.inventoryTop;
        int width = TerminalGeometry.inventoryCardWidth();
        VSPanel.panel(graphics, x, y, width, TerminalGeometry.INVENTORY_CARD_HEIGHT);
        graphics.text(minecraft.font, Component.translatable("container.inventory"),
                x + TerminalGeometry.CARD_PAD, y + 6, VSPanel.LABEL, false);
        VSPanel.inset(graphics, x + TerminalGeometry.CARD_PAD, y + 16,
                width - 2 * TerminalGeometry.CARD_PAD, 3 * CELL + 4);
        VSPanel.inset(graphics, x + TerminalGeometry.CARD_PAD, y + 73,
                width - 2 * TerminalGeometry.CARD_PAD, CELL + 4);
        for (Slot slot : minecraft.player.containerMenu.slots) {
            if (slot.container != minecraft.player.getInventory()) {
                continue;
            }
            int inventorySlot = slot.getContainerSlot();
            if (inventorySlot < 0 || inventorySlot >= 36) {
                continue;
            }
            int slotX = inventorySlotX(at, inventorySlot);
            int slotY = inventorySlotY(at, inventorySlot);
            VSPanel.slot(graphics, slotX, slotY);
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty()) {
                graphics.item(stack, slotX, slotY);
                graphics.itemDecorations(minecraft.font, stack, slotX, slotY,
                        stack.getCount() > 1 ? Integer.toString(stack.getCount()) : "");
                if (over(mouseX, mouseY, slotX, slotY, CELL, CELL)) {
                    graphics.fill(slotX, slotY, slotX + 16, slotY + 16, VSPanel.HOVER);
                    graphics.setTooltipForNextFrame(minecraft.font,
                            List.of(stack.getHoverName()), Optional.empty(), mouseX, mouseY);
                }
            }
        }
        ItemStack carried = minecraft.player.containerMenu.getCarried();
        if (!carried.isEmpty() && (over(mouseX, mouseY, at.x, at.y, at.width, at.height())
                || over(mouseX, mouseY, x, y, width, TerminalGeometry.INVENTORY_CARD_HEIGHT))) {
            graphics.item(carried, mouseX - 8, mouseY - 8);
            graphics.itemDecorations(minecraft.font, carried, mouseX - 8, mouseY - 8,
                    carried.getCount() > 1 ? Integer.toString(carried.getCount()) : "");
        }
    }

    private static int inventorySlotX(Layout at, int slot) {
        int column = slot < 9 ? slot : (slot - 9) % 9;
        return at.inventoryLeft() + TerminalGeometry.CARD_PAD + TerminalGeometry.WELL_PAD + column * CELL;
    }

    private static int inventorySlotY(Layout at, int slot) {
        return at.inventoryTop + (slot < 9 ? 76 : 18 + (slot - 9) / 9 * CELL);
    }

    private static void drawTabs(GuiGraphicsExtractor graphics, int mouseX, int mouseY, Layout at) {
        int x = at.tabsX;
        int y = at.tabsY;
        boolean returnHovered = over(mouseX, mouseY, x, y, CELL, CELL);
        VSPanel.sideTab(graphics, x, y, CELL, false, returnHovered);
        graphics.text(Minecraft.getInstance().font, Component.literal("<"), x + 6, y + 5, VSPanel.LABEL, false);
        if (returnHovered) {
            graphics.setTooltipForNextFrame(Minecraft.getInstance().font,
                    List.of(Component.translatable("gui.vstorage.station_panel.return")),
                    Optional.empty(), mouseX, mouseY);
        }
        int drawn = 0;
        for (StationEntry row : stations) {
            if (!row.linked() || !row.loaded()) {
                continue;
            }
            if (drawn++ < stationScroll) {
                continue;
            }
            if (drawn > stationScroll + MAX_TABS) {
                break;
            }
            int tabY = y + (drawn - stationScroll) * (CELL + GAP);
            tab(graphics, mouseX, mouseY, x, tabY, row.icon().toStack(1),
                    row.stationPos() == stationPos, row.icon().toStack(1).getHoverName());
        }
    }

    private static void tab(
            GuiGraphicsExtractor graphics, int mouseX, int mouseY, int x, int y,
            ItemStack icon, boolean selected, Component label) {
        boolean hovered = over(mouseX, mouseY, x, y, CELL, CELL);
        VSPanel.sideTab(graphics, x, y, CELL, icon, selected, hovered);
        if (hovered) {
            graphics.setTooltipForNextFrame(Minecraft.getInstance().font,
                    List.of(label), Optional.empty(), mouseX, mouseY);
        }
    }

    private static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!active(event.getScreen())) {
            return;
        }
        Layout at = layout(event.getScreen());
        double mouseX = event.getMouseButtonEvent().x();
        double mouseY = event.getMouseButtonEvent().y();
        if (at.cramped && over(mouseX, mouseY, at.compactX, 0, CELL, CELL)) {
            expandedForCrampedScreen = !expandedForCrampedScreen;
            event.setCanceled(true);
            return;
        }
        if (at.cramped && !expandedForCrampedScreen) {
            return;
        }
        if (over(mouseX, mouseY, at.x, at.y, at.width, 19)) {
            searchFocused = true;
            event.setCanceled(true);
            return;
        }
        searchFocused = false;
        if (over(mouseX, mouseY, at.depositX(), at.depositY(), CELL, CELL)) {
            send(StationPanelActionPayload.Action.DEPOSIT_PLAYER, ItemResource.EMPTY, 0, 0, false);
            event.setCanceled(true);
            return;
        }
        if (over(mouseX, mouseY, at.tabsX, at.tabsY, CELL, CELL)) {
            rememberCursor();
            switchPendingUntil = ticks + 40;
            send(StationPanelActionPayload.Action.RETURN, ItemResource.EMPTY, 0, 0, false);
            event.setCanceled(true);
            return;
        }
        int stationIndex = stationAt(mouseX, mouseY, at);
        if (stationIndex >= 0) {
            if (stations.get(stationIndex).stationPos() == stationPos) {
                event.setCanceled(true);
                return;
            }
            switchPendingUntil = ticks + 40;
            rememberCursor();
            send(StationPanelActionPayload.Action.SWITCH, ItemResource.EMPTY, 0,
                    stations.get(stationIndex).stationPos(), false);
            event.setCanceled(true);
            return;
        }
        if (at.inline && over(mouseX, mouseY, at.inventoryLeft(), at.inventoryTop,
                TerminalGeometry.inventoryCardWidth(), TerminalGeometry.INVENTORY_CARD_HEIGHT)) {
            inventoryPress = true;
            event.getScreen().mouseClicked(nativeInventoryEvent(event.getMouseButtonEvent(), at),
                    event.isDoubleClick());
            event.setCanceled(true);
            return;
        }
        if (at.inline && over(mouseX, mouseY, at.nativeLeft, at.nativeTop + at.stationHeight,
                at.nativeWidth, at.nativeHeight - at.stationHeight)) {
            inventoryPress = true;
            event.setCanceled(true);
            return;
        }
        if (!over(mouseX, mouseY, at.x, at.y, at.width, at.height())) {
            return;
        }
        event.setCanceled(true);
        if (!over(mouseX, mouseY, at.gridX(), at.gridY(), at.columns * CELL, at.rows * CELL)) {
            return;
        }
        int column = ((int) mouseX - at.gridX()) / CELL;
        int row = ((int) mouseY - at.gridY()) / CELL;
        int index = (scrollRow + row) * at.columns + column;
        if (index < 0 || index >= items.size()) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null && !minecraft.player.containerMenu.getCarried().isEmpty()) {
                send(StationPanelActionPayload.Action.DEPOSIT_CARRIED, ItemResource.EMPTY, 0, 0, false);
            }
            return;
        }
        ItemResource resource = items.get(index).resource();
        int amount = event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                ? Math.max(1, resource.getMaxStackSize() / 2) : resource.getMaxStackSize();
        boolean confirmed = resource.equals(armed) && ticks - armedAt < 100;
        armed = resource;
        armedAt = ticks;
        send(StationPanelActionPayload.Action.WITHDRAW, resource, amount, 0, confirmed);
    }

    private static Slot inventorySlotAt(double mouseX, double mouseY, Layout at) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return null;
        }
        for (Slot slot : minecraft.player.containerMenu.slots) {
            if (slot.container != minecraft.player.getInventory()) {
                continue;
            }
            int index = slot.getContainerSlot();
            if (index >= 0 && index < 36
                    && over(mouseX, mouseY, inventorySlotX(at, index), inventorySlotY(at, index), CELL, CELL)) {
                return slot;
            }
        }
        return null;
    }

    private static MouseButtonEvent nativeInventoryEvent(MouseButtonEvent event, Layout at) {
        Slot slot = inventorySlotAt(event.x(), event.y(), at);
        double x = slot == null ? at.nativeLeft + at.nativeWidth - 2 : at.nativeLeft + slot.x + 8;
        double y = slot == null ? at.nativeTop + at.nativeHeight - 2 : at.nativeTop + slot.y + 8;
        return new MouseButtonEvent(x, y, event.buttonInfo());
    }

    private static void onDrag(ScreenEvent.MouseDragged.Pre event) {
        if (!active(event.getScreen())) {
            return;
        }
        Layout at = layout(event.getScreen());
        if (at.inline && over(event.getMouseX(), event.getMouseY(), at.inventoryLeft(), at.inventoryTop,
                TerminalGeometry.inventoryCardWidth(), TerminalGeometry.INVENTORY_CARD_HEIGHT)) {
            event.getScreen().mouseDragged(nativeInventoryEvent(event.getMouseButtonEvent(), at),
                    event.getDragX(), event.getDragY());
            event.setCanceled(true);
        } else if (at.inline && over(event.getMouseX(), event.getMouseY(), at.nativeLeft,
                at.nativeTop + at.stationHeight, at.nativeWidth, at.nativeHeight - at.stationHeight)) {
            event.setCanceled(true);
        }
    }

    private static void onRelease(ScreenEvent.MouseButtonReleased.Pre event) {
        if (!active(event.getScreen())) {
            inventoryPress = false;
            return;
        }
        Layout at = layout(event.getScreen());
        if (at.inline && over(event.getMouseX(), event.getMouseY(), at.inventoryLeft(), at.inventoryTop,
                TerminalGeometry.inventoryCardWidth(), TerminalGeometry.INVENTORY_CARD_HEIGHT)) {
            event.getScreen().mouseReleased(nativeInventoryEvent(event.getMouseButtonEvent(), at));
            inventoryPress = false;
            event.setCanceled(true);
        } else if (at.inline && over(event.getMouseX(), event.getMouseY(), at.nativeLeft,
                at.nativeTop + at.stationHeight, at.nativeWidth, at.nativeHeight - at.stationHeight)) {
            inventoryPress = false;
            event.setCanceled(true);
        } else if (inventoryPress && at.inline && over(event.getMouseX(), event.getMouseY(),
                at.x, at.y, at.width, at.height())) {
            inventoryPress = false;
            event.setCanceled(true);
        } else {
            inventoryPress = false;
        }
    }

    private static int stationAt(double mouseX, double mouseY, Layout at) {
        int drawn = 0;
        for (int index = 0; index < stations.size(); index++) {
            StationEntry row = stations.get(index);
            if (!row.linked() || !row.loaded()) {
                continue;
            }
            if (drawn++ < stationScroll) {
                continue;
            }
            if (drawn > stationScroll + MAX_TABS) {
                break;
            }
            int y = at.tabsY + (drawn - stationScroll) * (CELL + GAP);
            if (over(mouseX, mouseY, at.tabsX, y, CELL, CELL)) {
                return index;
            }
        }
        return -1;
    }

    private static void onScroll(ScreenEvent.MouseScrolled.Pre event) {
        if (!active(event.getScreen())) {
            return;
        }
        Layout at = layout(event.getScreen());
        if (at.cramped && !expandedForCrampedScreen) {
            return;
        }
        if (over(event.getMouseX(), event.getMouseY(), at.tabsX, at.tabsY,
                CELL, (MAX_TABS + 1) * (CELL + GAP))) {
            int available = (int) stations.stream().filter(row -> row.linked() && row.loaded()).count();
            stationScroll = Math.clamp(stationScroll - (int) Math.signum(event.getScrollDeltaY()),
                    0, Math.max(0, available - MAX_TABS));
            event.setCanceled(true);
        } else if (over(event.getMouseX(), event.getMouseY(), at.x, at.y, at.width, at.height())) {
            int totalRows = Math.ceilDiv(items.size(), at.columns);
            scrollRow = Math.clamp(scrollRow - (int) Math.signum(event.getScrollDeltaY()),
                    0, Math.max(0, totalRows - at.rows));
            event.setCanceled(true);
        }
    }

    private static void onCharacter(ScreenEvent.CharacterTyped.Pre event) {
        if (!searchFocused || !active(event.getScreen())) {
            return;
        }
        int codepoint = event.getCodePoint();
        if (Character.isValidCodePoint(codepoint) && !Character.isISOControl(codepoint) && query.length() < 64) {
            query += new String(Character.toChars(codepoint));
            rebuildItems();
        }
        event.setCanceled(true);
    }

    private static void onKey(ScreenEvent.KeyPressed.Pre event) {
        if (!searchFocused || !active(event.getScreen())) {
            return;
        }
        if (event.getKeyCode() == GLFW.GLFW_KEY_BACKSPACE && !query.isEmpty()) {
            query = query.substring(0, query.offsetByCodePoints(query.length(), -1));
            rebuildItems();
            event.setCanceled(true);
        } else if (event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE
                || event.getKeyCode() == GLFW.GLFW_KEY_ENTER) {
            searchFocused = false;
            event.setCanceled(true);
        }
    }

    private static boolean over(double px, double py, int x, int y, int width, int height) {
        return px >= x && px < x + width && py >= y && py < y + height;
    }

    private static void rememberCursor() {
        long window = Minecraft.getInstance().getWindow().handle();
        double[] x = new double[1];
        double[] y = new double[1];
        GLFW.glfwGetCursorPos(window, x, y);
        cursorX = x[0];
        cursorY = y[0];
        transitionOrigin = Minecraft.getInstance().gui.screen();
    }

    public static void beginStationPage() {
        rememberCursor();
        restoreCursor = true;
        switchPendingUntil = ticks + 40;
    }

    private static void send(
            StationPanelActionPayload.Action action, ItemResource resource, int amount, long target, boolean confirmed) {
        if (containerId >= 0) {
            ClientPacketDistributor.sendToServer(new StationPanelActionPayload(
                    containerId, action, resource, amount, target, confirmed));
        }
    }
}
