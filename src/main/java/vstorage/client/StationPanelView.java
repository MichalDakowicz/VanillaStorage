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
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

    static boolean isSwitchPending() {
        return ticks < switchPendingUntil;
    }

    public static void register(IEventBus bus) {
        bus.addListener(StationPanelView::onOpening);
        bus.addListener(StationPanelView::onRender);
        bus.addListener(StationPanelView::onClick);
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
        if (containerId != payload.containerId()) {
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
    }

    private static boolean active(Screen screen) {
        Minecraft minecraft = Minecraft.getInstance();
        return containerId >= 0 && screen != null && !(screen instanceof TerminalScreen)
                && minecraft.player != null
                && minecraft.player.containerMenu.containerId == containerId;
    }

    private static void onOpening(ScreenEvent.Opening event) {
        if (containerId >= 0 && event.getNewScreen() != event.getCurrentScreen()) {
            String carriedQuery = isSwitchPending() ? query : "";
            clear();
            query = carriedQuery;
        }
    }

    private static void onTick(ClientTickEvent.Post event) {
        ticks++;
        Minecraft minecraft = Minecraft.getInstance();
        if (active(minecraft.gui.screen()) && ticks % POLL_TICKS == 0) {
            send(StationPanelActionPayload.Action.REFRESH, ItemResource.EMPTY, 0, revision, false);
        }
    }

    /** Place the item pane in the larger side margin; native station slots stay untouched. */
    private static Layout layout(Screen screen) {
        int nativeWidth = screen instanceof AbstractContainerScreen<?> container
                ? container.getImageWidth() : 176;
        int nativeHeight = screen instanceof AbstractContainerScreen<?> container
                ? container.getImageHeight() : 166;
        int nativeLeft = screen instanceof AbstractContainerScreen<?> container
                ? container.getLeftPos() : (screen.width - nativeWidth) / 2;
        int nativeTop = screen instanceof AbstractContainerScreen<?> container
                ? container.getTopPos() : (screen.height - nativeHeight) / 2;
        int rightSpace = screen.width - nativeLeft - nativeWidth;
        int leftSpace = nativeLeft;
        boolean right = rightSpace > leftSpace;
        int space = Math.max(rightSpace, leftSpace);
        int columns = Math.clamp((space - GAP - 2 * PAD) / CELL, 1, 3);
        int width = 2 * PAD + columns * CELL;
        int x = right ? nativeLeft + nativeWidth + GAP : nativeLeft - GAP - width;
        x = Math.clamp(x, 0, Math.max(0, screen.width - width));
        int rows = Math.clamp((nativeHeight - 26) / CELL, 3, 8);
        int y = Math.clamp(nativeTop, 0, Math.max(0, screen.height - 26 - rows * CELL));
        int tabsX = right ? Math.max(0, nativeLeft - CELL - GAP)
                : Math.min(screen.width - CELL, nativeLeft + nativeWidth + GAP);
        return new Layout(x, y, width, rows, columns, tabsX, y + 2,
                space < width + GAP, right ? screen.width - CELL : 0);
    }

    private record Layout(
            int x, int y, int width, int rows, int columns, int tabsX, int tabsY,
            boolean cramped, int compactX) {
        int gridX() { return x + PAD; }
        int gridY() { return y + 20; }
        int height() { return 25 + rows * CELL; }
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
            graphics.item(new ItemStack(Items.CHEST), at.compactX + 1, 1);
            if (!expandedForCrampedScreen) {
                return;
            }
        }
        VSPanel.panel(graphics, at.x, at.y, at.width, at.height());
        Component title = searchFocused || !query.isEmpty()
                ? Component.literal(">" + query + (searchFocused ? "_" : ""))
                : Component.translatable("gui.vstorage.station_panel.items");
        graphics.text(Minecraft.getInstance().font, VSPanel.clip(Minecraft.getInstance().font, title, at.width - 8),
                at.x + PAD, at.y + 6, VSPanel.LABEL, false);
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
        drawTabs(graphics, event.getMouseX(), event.getMouseY(), at);
        if (items.isEmpty()) {
            graphics.text(Minecraft.getInstance().font,
                    VSPanel.clip(Minecraft.getInstance().font,
                            Component.translatable(status == NetworkStatus.ACTIVE
                                    ? "gui.vstorage.empty.network" : "gui.vstorage.station_panel.offline"),
                            at.columns * CELL),
                    at.gridX(), at.gridY() + 4, VSPanel.LABEL, false);
        }
    }

    private static void drawTabs(GuiGraphicsExtractor graphics, int mouseX, int mouseY, Layout at) {
        int x = at.tabsX;
        int y = at.tabsY;
        tab(graphics, mouseX, mouseY, x, y, new ItemStack(Items.CHEST), false,
                Component.translatable("gui.vstorage.station_panel.return"));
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
        int depositY = y + (MAX_TABS + 1) * (CELL + GAP);
        tab(graphics, mouseX, mouseY, x, depositY, new ItemStack(Items.HOPPER), false,
                Component.translatable("gui.vstorage.deposit.tooltip"));
    }

    private static void tab(
            GuiGraphicsExtractor graphics, int mouseX, int mouseY, int x, int y,
            ItemStack icon, boolean selected, Component label) {
        boolean hovered = over(mouseX, mouseY, x, y, CELL, CELL);
        VSPanel.sideTab(graphics, x, y, CELL, selected, hovered);
        graphics.item(icon, x + 1, y + 1);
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
        if (over(mouseX, mouseY, at.tabsX, at.tabsY, CELL, CELL)) {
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
            send(StationPanelActionPayload.Action.SWITCH, ItemResource.EMPTY, 0,
                    stations.get(stationIndex).stationPos(), false);
            event.setCanceled(true);
            return;
        }
        int depositY = at.tabsY + (MAX_TABS + 1) * (CELL + GAP);
        if (over(mouseX, mouseY, at.tabsX, depositY, CELL, CELL)) {
            send(StationPanelActionPayload.Action.DEPOSIT_PLAYER, ItemResource.EMPTY, 0, 0, false);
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
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && !minecraft.player.containerMenu.getCarried().isEmpty()) {
            send(StationPanelActionPayload.Action.DEPOSIT_CARRIED, ItemResource.EMPTY, 0, 0, false);
            return;
        }
        int column = ((int) mouseX - at.gridX()) / CELL;
        int row = ((int) mouseY - at.gridY()) / CELL;
        int index = (scrollRow + row) * at.columns + column;
        if (index < 0 || index >= items.size()) {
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

    private static void send(
            StationPanelActionPayload.Action action, ItemResource resource, int amount, long target, boolean confirmed) {
        if (containerId >= 0) {
            ClientPacketDistributor.sendToServer(new StationPanelActionPayload(
                    containerId, action, resource, amount, target, confirmed));
        }
    }
}
