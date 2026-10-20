package vstorage.compat.sophisticated;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import vstorage.client.screen.VSPanel;
import vstorage.network.payload.StationInlineClickPayload;
import vstorage.network.payload.StationInlineButtonPayload;

/**
 * Native workstation viewport inside the backpack terminal (OVERVIEW §9.1).
 *
 * <p>The rendering and slot-coordinate mapping match the ordinary terminal's native viewport. The host owns
 * inventory and cursor; this page excludes native inventory slots and sends only authenticated station intents.
 * Native button ids are captured from the actual menu so scrolled recipes retain vanilla's selection rules.
 */
final class BackpackWorkstationPage {
    private final BackpackWorkstationMenu menu;
    private final Minecraft minecraft = Minecraft.getInstance();
    private @Nullable Screen inlineScreen;
    private @Nullable AbstractContainerMenu drawnInlineMenu;
    private int inlineScroll;
    private @Nullable Holder<MobEffect> inlineBeaconPrimary;
    private @Nullable Holder<MobEffect> inlineBeaconSecondary;
    private int pendingInlineSlot = -1;
    private int pendingInlineButton;
    private int lastDraggedInlineSlot = -1;
    private boolean draggingInlineStack;
    private int x, y, width, height;

    BackpackWorkstationPage(BackpackWorkstationMenu menu) { this.menu = menu; }

    void setBounds(int x, int y, int width, int height) {
        this.x = x; this.y = y; this.width = width; this.height = height;
    }

    void tick() {
        this.refreshInlineScreen();
        if (this.inlineScreen != null) this.inlineScreen.tick();
    }

    private void home() {
        ClientPacketDistributor.sendToServer(new vstorage.network.payload.StationActionPayload(
                this.menu.containerId, vstorage.network.payload.StationActionPayload.Action.CRAFTING, 0L));
    }

    private void sendButton(int button) {
        ClientPacketDistributor.sendToServer(new StationInlineButtonPayload(
                this.menu.containerId, this.menu.inlineStationPos(), button));
    }

    boolean scroll(double x, double y, double delta) {
        if (!this.overInlineView(x, y)) return false;
        boolean pageCanScroll = delta < 0 && this.inlineScroll < this.inlineScrollMax()
                || delta > 0 && this.inlineScroll > 0;
        if (!pageCanScroll && (this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.StonecutterScreen
                || this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.LoomScreen)) {
            this.inlineScreen.mouseScrolled(this.inlineLocalX(x), this.inlineLocalY(y), 0, delta);
        } else {
                this.inlineScroll = Math.clamp(this.inlineScroll - (int) Math.signum(delta) * 18, 0, this.inlineScrollMax());
        }
        return true;
    }

    boolean drag(MouseButtonEvent event, double dx, double dy) {
        if (this.pendingInlineSlot < 0) {
            if (!this.overInlineView(event.x(), event.y()) || this.inlineScreen == null) return false;
            return this.inlineScreen.mouseDragged(
                    new MouseButtonEvent(this.inlineLocalX(event.x()), this.inlineLocalY(event.y()), event.buttonInfo()),
                    dx / this.inlineScale(), dy / this.inlineScale());
        }
        if (!this.draggingInlineStack) {
            this.draggingInlineStack = true;
            this.sendInlineClick(-999, AbstractContainerMenu.getQuickcraftMask(0, this.pendingInlineButton),
                    ContainerInput.QUICK_CRAFT);
            this.sendInlineClick(this.pendingInlineSlot, AbstractContainerMenu.getQuickcraftMask(1, this.pendingInlineButton),
                    ContainerInput.QUICK_CRAFT);
            this.lastDraggedInlineSlot = this.pendingInlineSlot;
        }
        int slot = this.inlineSlotAt(event.x(), event.y());
        if (slot >= 0 && slot != this.lastDraggedInlineSlot) {
            this.sendInlineClick(slot, AbstractContainerMenu.getQuickcraftMask(1, this.pendingInlineButton),
                    ContainerInput.QUICK_CRAFT);
            this.lastDraggedInlineSlot = slot;
        }
        return true;
    }

    boolean release(MouseButtonEvent event) {
        if (this.pendingInlineSlot >= 0) {
            this.sendInlineClick(this.draggingInlineStack ? -999 : this.pendingInlineSlot,
                    this.draggingInlineStack ? AbstractContainerMenu.getQuickcraftMask(2, this.pendingInlineButton)
                            : this.pendingInlineButton,
                    this.draggingInlineStack ? ContainerInput.QUICK_CRAFT : ContainerInput.PICKUP);
            this.pendingInlineSlot = -1;
            this.draggingInlineStack = false;
            return true;
        }
        return this.inlineScreen != null && this.inlineScreen.mouseReleased(
                new MouseButtonEvent(this.inlineLocalX(event.x()), this.inlineLocalY(event.y()), event.buttonInfo()));
    }

    boolean key(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE || !(this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.AnvilScreen))
            return false;
        if (this.inlineScreen.keyPressed(event)) { this.rename(); return true; }
        return false;
    }

    boolean character(CharacterEvent event) {
        if (this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.AnvilScreen && this.inlineScreen.charTyped(event)) {
            this.rename(); return true;
        }
        return false;
    }

    private void rename() {
        if (this.inlineScreen == null) return;
        for (var child : this.inlineScreen.children()) {
            if (child instanceof EditBox name) {
                ClientPacketDistributor.sendToServer(new vstorage.network.payload.StationInlineRenamePayload(
                        this.menu.containerId, this.menu.inlineStationPos(), name.getValue()));
                return;
            }
        }
    }

    void tooltip(GuiGraphicsExtractor graphics, int x, int y) {
        int slot = this.inlineSlotAt(x, y);
        if (slot >= 0 && this.menu.inlineStation() != null && this.menu.getCarried().isEmpty()) {
            var stack = this.menu.inlineStation().getSlot(slot).getItem();
            if (!stack.isEmpty()) graphics.setTooltipForNextFrame(this.minecraft.font, stack, x, y);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void refreshInlineScreen() {
        AbstractContainerMenu stationMenu = this.menu.inlineStation();
        if (stationMenu == this.drawnInlineMenu) {
            return;
        }
        if (this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.LecternScreen lectern) lectern.removed();
        this.drawnInlineMenu = stationMenu;
        this.inlineScreen = null;
        this.inlineScroll = 0;
        this.inlineBeaconPrimary = null;
        this.inlineBeaconSecondary = null;
        this.pendingInlineSlot = -1;
        this.draggingInlineStack = false;
        if (stationMenu == null || this.minecraft == null) {
            return;
        }
        MenuType type = stationMenu.getType();
        var factory = MenuScreens.getScreenFactory(type);
        if (factory.isEmpty()) {
            return;
        }
        Screen screen = (Screen) ((MenuScreens.ScreenConstructor) factory.get()).create(
                stationMenu, this.minecraft.player.getInventory(),
                Component.literal(this.menu.inlineStationTitle()));
        if (stationMenu instanceof net.minecraft.world.inventory.LecternMenu lectern) {
            screen = new net.minecraft.client.gui.screens.inventory.LecternScreen(lectern,
                    this.minecraft.player.getInventory(), Component.literal(this.menu.inlineStationTitle())) {
                @Override protected void pageBack() { BackpackWorkstationPage.this.sendButton(1); }
                @Override protected void pageForward() { BackpackWorkstationPage.this.sendButton(2); }
                @Override protected boolean forcePage(int page) {
                    if (page == lectern.getPage()) return false;
                    BackpackWorkstationPage.this.sendButton(100 + page);
                    return true;
                }
                @Override protected void createMenuControls() {
                    int middle = this.width / 2;
                    this.addRenderableWidget(Button.builder(net.minecraft.network.chat.CommonComponents.GUI_DONE,
                            button -> BackpackWorkstationPage.this.home())
                            .pos(middle - 100, this.menuControlsTop()).width(98).build());
                    if (this.minecraft.player.mayBuild()) {
                        this.addRenderableWidget(Button.builder(Component.translatable("lectern.take_book"),
                                button -> BackpackWorkstationPage.this.sendButton(3))
                                .pos(middle + 2, this.menuControlsTop()).width(98).build());
                    }
                }
            };
        }
        this.inlineScreen = screen;
        vstorage.client.EmbeddedScreens.mark(screen);
        this.positionInlineScreen();
        if (stationMenu instanceof net.minecraft.world.inventory.BeaconMenu beacon) {
            this.inlineBeaconPrimary = beacon.getPrimaryEffect();
            this.inlineBeaconSecondary = beacon.getSecondaryEffect();
        }
    }

    private void positionInlineScreen() {
        if (this.inlineScreen == null) {
            return;
        }
        // Native menu lives at local origin. Terminal draws it through a scaled, scrollable viewport.
        this.inlineScreen.init(this.inlineNativeWidth(), this.inlineNativeHeight());
    }

    private int inlineNativeWidth() {
        return this.inlineScreen instanceof AbstractContainerScreen<?> container
                ? container.getImageWidth() : 192;
    }

    private int inlineNativeHeight() {
        return this.inlineScreen instanceof AbstractContainerScreen<?> container
                ? container.getImageHeight() : 216;
    }

    private int inlineContentTop() {
        // Native title and upper frame end at y=14. Terminal draws its own page title above the well.
        return this.inlineScreen instanceof AbstractContainerScreen<?> container
                ? container.getTopPos() + 15 : 0;
    }

    private int inlineContentBottom() {
        if (this.inlineScreen == null) {
            return 0;
        }
        if (!(this.inlineScreen instanceof AbstractContainerScreen<?> container)) {
            return this.inlineNativeHeight();
        }
        int firstInventory = Integer.MAX_VALUE;
        for (Slot slot : this.menu.inlineStation().slots) {
            if (slot.container instanceof Inventory) {
                firstInventory = Math.min(firstInventory, slot.y);
            }
        }
        if (firstInventory == Integer.MAX_VALUE) {
            return this.inlineNativeHeight();
        }
        // Player-inventory label starts about 12 px before its first slot. Keep native station controls,
        // including buttons at the bottom of unusual pages such as Beacon, but stop before inventory slots.
        int bottom = firstInventory + container.getTopPos() - 12;
        for (var child : this.inlineScreen.children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget
                    && widget.getY() < firstInventory + container.getTopPos()) {
                bottom = Math.max(bottom, Math.min(firstInventory + container.getTopPos(),
                        widget.getY() + widget.getHeight()));
            }
        }
        return Math.max(this.inlineContentTop() + 16, bottom);
    }

    private int inlineContentHeight() {
        return this.inlineContentBottom() - this.inlineContentTop();
    }

    private int inlineContentLeft() {
        return this.inlineScreen instanceof AbstractContainerScreen<?> container
                ? container.getLeftPos() + 5 : 0;
    }

    private int inlineContentWidth() {
        return this.inlineScreen instanceof AbstractContainerScreen<?>
                ? this.inlineNativeWidth() - 10 : this.inlineNativeWidth();
    }

    private int inlineViewX() { return this.x; }

    private int inlineViewWidth() { return this.width; }

    private int inlineViewY() { return this.y; }

    private int inlineViewHeight() { return this.height; }

    private float inlineScale() {
        return this.inlineScreen == null ? 1.0F : Math.min(1.0F,
                (float) this.inlineViewWidth() / this.inlineContentWidth());
    }

    private float inlineDrawX() {
        return this.inlineViewX()
                + (this.inlineViewWidth() - this.inlineContentWidth() * this.inlineScale()) / 2.0F
                - this.inlineContentLeft() * this.inlineScale();
    }

    private int inlineVisibleHeight() {
        return Math.min(this.inlineViewHeight(), Math.round(this.inlineContentHeight() * this.inlineScale()));
    }

    private int inlineContentY() {
        return this.inlineViewY() + (this.inlineViewHeight() - this.inlineVisibleHeight()) / 2;
    }

    private int inlineScrollMax() {
        return Math.max(0, Math.round(this.inlineContentHeight() * this.inlineScale())
                - this.inlineViewHeight());
    }

    private boolean overInlineView(double x, double y) {
        return this.inlineScreen != null && x >= this.inlineViewX()
                && x < this.inlineViewX() + this.inlineViewWidth()
                && y >= this.inlineContentY() && y < this.inlineContentY() + this.inlineVisibleHeight();
    }

    private double inlineLocalX(double x) {
        return (x - this.inlineDrawX()) / this.inlineScale();
    }

    private double inlineLocalY(double y) {
        return (y - this.inlineContentY() + this.inlineScroll) / this.inlineScale()
                + this.inlineContentTop();
    }

    public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        this.refreshInlineScreen();
        if (this.inlineScreen == null) {
            return;
        }
        this.inlineScroll = Math.min(this.inlineScroll, this.inlineScrollMax());
        int x = this.inlineViewX();
        int y = this.inlineContentY();
        graphics.enableScissor(x, y, x + this.inlineViewWidth(), y + this.inlineVisibleHeight());
        graphics.pose().pushMatrix();
        graphics.pose().translate(this.inlineDrawX(),
                y - this.inlineScroll - this.inlineContentTop() * this.inlineScale());
        graphics.pose().scale(this.inlineScale(), this.inlineScale());
        int localX = (int) this.inlineLocalX(mouseX);
        int localY = (int) this.inlineLocalY(mouseY);
        this.inlineScreen.extractBackground(graphics, localX, localY, partial);
        if (this.inlineScreen instanceof AbstractContainerScreen<?> container) {
            container.extractContents(graphics, localX, localY, partial);
            if (this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.BeaconScreen) {
                // Beacon confirm controls overlap the native inventory-label row. Hide only that label.
                graphics.fill(container.getLeftPos() + 7, container.getTopPos() + 125,
                        container.getLeftPos() + 83, container.getTopPos() + 135, VSPanel.BACKGROUND);
            }
        } else {
            this.inlineScreen.extractRenderState(graphics, localX, localY, partial);
        }
        graphics.pose().popMatrix();
        graphics.disableScissor();
    }

    public boolean click(MouseButtonEvent event, boolean doubleClick) {
        this.refreshInlineScreen();
        if (!this.overInlineView(event.x(), event.y())) {
            return false;
        }
        double localX = this.inlineLocalX(event.x());
        double localY = this.inlineLocalY(event.y());
        if (localY < this.inlineContentTop() || localY >= this.inlineContentBottom()) {
            return true;
        }
        if (this.inlineScreen instanceof AbstractContainerScreen<?> container) {
            for (Slot slot : container.getMenu().slots) {
                if (slot.container instanceof Inventory || !slot.isActive()) {
                    continue;
                }
                int x = container.getLeftPos() + slot.x;
                int y = container.getTopPos() + slot.y;
                if (localX >= x && localX < x + 16 && localY >= y && localY < y + 16) {
                    ContainerInput input = event.hasShiftDown() ? ContainerInput.QUICK_MOVE
                            : event.button() == GLFW.GLFW_MOUSE_BUTTON_MIDDLE ? ContainerInput.CLONE
                            : ContainerInput.PICKUP;
                    if (input == ContainerInput.PICKUP && !this.menu.getCarried().isEmpty()
                            && (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                                    || event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT)) {
                        this.pendingInlineSlot = slot.index;
                        this.pendingInlineButton = event.button();
                        this.lastDraggedInlineSlot = -1;
                        this.draggingInlineStack = false;
                    } else {
                        this.sendInlineClick(slot.index, event.button(), input);
                    }
                    return true;
                }
            }
        }
        if (this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.BeaconScreen
                && this.clickInlineBeacon(localX, localY)) {
            return true;
        }
        if (this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.LecternScreen) {
            for (var child : this.inlineScreen.children()) {
                if (child instanceof Button button && button.isMouseOver(localX, localY)
                        && button.getMessage().equals(net.minecraft.network.chat.CommonComponents.GUI_DONE)) {
                    ClientPacketDistributor.sendToServer(new vstorage.network.payload.StationActionPayload(
                            this.menu.containerId,
                            vstorage.network.payload.StationActionPayload.Action.CRAFTING, 0L));
                    return true;
                }
            }
        }
        // Slots were intercepted above. Drawn recipe controls also need native mouse dispatch; they are
        // not children. Only those three vanilla screens receive it outside their registered widgets.
        boolean recipeScreen = this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.StonecutterScreen
                || this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.LoomScreen
                || this.inlineScreen instanceof net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
        boolean widget = this.inlineScreen.children().stream().anyMatch(child -> child.isMouseOver(localX, localY));
        if (recipeScreen || widget) {
            // Slot gestures already use the shared host cursor. Native empty-space handling must never start
            // its own quick-craft sequence and send vanilla slot indexes to the unrelated backpack menu.
            if (this.menu.inlineStation() != null) this.menu.inlineStation().setCarried(net.minecraft.world.item.ItemStack.EMPTY);
            this.inlineScreen.mouseClicked(new MouseButtonEvent(localX, localY, event.buttonInfo()), doubleClick);
            int button = this.menu.consumeButton();
            if (button >= 0) this.sendButton(button);
        }
        return true;
    }

    private int inlineSlotAt(double mouseX, double mouseY) {
        if (!this.overInlineView(mouseX, mouseY)
                || this.inlineLocalY(mouseY) < this.inlineContentTop()
                || this.inlineLocalY(mouseY) >= this.inlineContentBottom()
                || !(this.inlineScreen instanceof AbstractContainerScreen<?> container)) return -1;
        double x = this.inlineLocalX(mouseX);
        double y = this.inlineLocalY(mouseY);
        for (Slot slot : container.getMenu().slots) {
            if (!(slot.container instanceof Inventory) && slot.isActive()
                    && x >= container.getLeftPos() + slot.x && x < container.getLeftPos() + slot.x + 16
                    && y >= container.getTopPos() + slot.y && y < container.getTopPos() + slot.y + 16) {
                return slot.index;
            }
        }
        return -1;
    }

    private void sendInlineClick(int slot, int button, ContainerInput input) {
        this.menu.clickInline(slot, button, input, this.minecraft.player);
        ClientPacketDistributor.sendToServer(new StationInlineClickPayload(
                this.menu.containerId, this.menu.inlineStationPos(), slot, button, input));
    }

    private boolean clickInlineBeacon(double x, double y) {
        if (!(this.menu.inlineStation() instanceof net.minecraft.world.inventory.BeaconMenu beacon)) {
            return false;
        }
        if (x >= 190 && x < 212 && y >= 107 && y < 129) {
            ClientPacketDistributor.sendToServer(new vstorage.network.payload.StationActionPayload(
                    this.menu.containerId, vstorage.network.payload.StationActionPayload.Action.CRAFTING, 0L));
            return true;
        }
        if (x >= 164 && x < 186 && y >= 107 && y < 129) {
            int primary = this.beaconEffectIndex(this.inlineBeaconPrimary);
            if (beacon.hasPayment() && primary >= 0) {
                ClientPacketDistributor.sendToServer(new vstorage.network.payload.StationInlineBeaconPayload(
                        this.menu.containerId, this.menu.inlineStationPos(), primary,
                        this.beaconEffectIndex(this.inlineBeaconSecondary)));
            }
            return true;
        }
        for (int tier = 0; tier < 3; tier++) {
            List<Holder<MobEffect>> effects = BeaconBlockEntity.BEACON_EFFECTS.get(tier);
            int totalWidth = effects.size() * 22 + (effects.size() - 1) * 2;
            for (int index = 0; index < effects.size(); index++) {
                int left = 76 + index * 24 - totalWidth / 2;
                int top = 22 + tier * 25;
                if (x >= left && x < left + 22 && y >= top && y < top + 22) {
                    if (tier < beacon.getLevels()) {
                        Holder<MobEffect> selected = effects.get(index);
                        this.inlineBeaconPrimary = selected;
                        if (this.inlineBeaconSecondary != selected) this.inlineBeaconSecondary = null;
                    }
                    return false;
                }
            }
        }
        List<Holder<MobEffect>> secondary = BeaconBlockEntity.BEACON_EFFECTS.get(3);
        int totalWidth = (secondary.size() + 1) * 22 + secondary.size() * 2;
        for (int index = 0; index <= secondary.size(); index++) {
            int left = 167 + index * 24 - totalWidth / 2;
            if (x >= left && x < left + 22 && y >= 47 && y < 69) {
                if (beacon.getLevels() >= 4) {
                    this.inlineBeaconSecondary = index == secondary.size()
                            ? this.inlineBeaconPrimary : secondary.get(index);
                }
                return false;
            }
        }
        return false;
    }

    private int beaconEffectIndex(@Nullable Holder<MobEffect> effect) {
        if (effect == null) return -1;
        int index = 0;
        for (List<Holder<MobEffect>> tier : BeaconBlockEntity.BEACON_EFFECTS) {
            for (Holder<MobEffect> candidate : tier) {
                if (candidate.equals(effect)) return index;
                index++;
            }
        }
        return -1;
    }


}
