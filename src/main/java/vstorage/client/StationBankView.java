package vstorage.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import vstorage.network.payload.StationBankPayload;
import vstorage.network.payload.StationClaimPayload;

/**
 * Bank state and Claim XP button for remote workstation pages (OVERVIEW §4.10).
 *
 * <p>Integrated vanilla pages draw their button in TerminalScreen. Modded native screens get a button through
 * {@code ScreenEvent.Init.Post}.
 * Nothing here knows which station it is decorating; the server told it a number, and the claim it sends names
 * nothing, so there is no state to keep in step.
 *
 * <p><b>Held in a static rather than on the screen</b>, because the payload arrives before the screen exists: the
 * server sends the bank immediately after opening the menu, and the client builds the screen from the open packet
 * that precedes it. A field the button reads every frame is also what makes the label follow the bank as a
 * grindstone fills it, with no second packet shape for "the number changed".
 */
public final class StationBankView {
    private StationBankView() {}

    /** Where the button sits relative to the station's panel: above its top-left corner. */
    private static final int OFFSET_Y = -22;

    private static final int WIDTH = 96;
    private static final int HEIGHT = 16;

    private static boolean active;
    private static int points;
    private static boolean full;

    /**
     * The button we added to the screen that is up, or {@code null}.
     *
     * <p>Two jobs, both about ordering. It is how the label follows the bank while a grindstone fills it, and it
     * is how {@link #onScreenClosing} tells "the station's screen is closing, forget the session" apart from
     * "the terminal's screen is closing because the station is about to open" — which happens *between* the
     * payload arriving and the screen being built, and cleared the session in the first version of this.
     */
    private static @org.jspecify.annotations.Nullable Button button;

    public static void register(IEventBus gameBus) {
        gameBus.addListener(StationBankView::onScreenInit);
        gameBus.addListener(StationBankView::onScreenClosing);
    }

    /** The server's answer. Arming happens here, so a screen opened for anything else never grows a button. */
    public static void apply(StationBankPayload payload) {
        if (!payload.active()) {
            clear();
            return;
        }
        active = true;
        points = payload.points();
        full = payload.full();
        if (button != null) {
            button.setMessage(label());
        }
    }

    /**
     * Forgets the session.
     *
     * <p>Called when the station's screen closes, which is also the moment the server revokes the reach that made
     * it work. Leaving it armed would put a Claim XP button on the next chest a player opened by hand.
     */
    public static void clear() {
        active = false;
        points = 0;
        full = false;
        button = null;
    }

    public static boolean active() { return active; }

    public static Component currentLabel() { return label(); }

    /**
     * Ends the session when the screen that carried the button closes — and only then.
     *
     * <p>Opening a station closes the terminal, so a {@code Closing} event arrives for the terminal's screen in
     * between the bank payload and the station's screen being built. Clearing on any container screen closing
     * therefore threw the session away a moment before it was used, and the button never appeared.
     */
    private static void onScreenClosing(ScreenEvent.Closing event) {
        if (button != null && event.getScreen() instanceof AbstractContainerScreen<?>) {
            if (StationPanelView.isSwitchPending()) {
                button = null;
            } else {
                clear();
            }
        }
    }

    private static void onScreenInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        if (minecraft.gui.screen() instanceof vstorage.client.screen.TerminalScreen
                || minecraft.player != null && vstorage.compat.sophisticated.SophisticatedSupport.ownsTerminal(
                        minecraft.player, minecraft.player.containerMenu.containerId)) {
            // Nested native pages belong to their terminal host; that host owns its Claim XP control.
            return;
        }
        if (!active || !(screen instanceof AbstractContainerScreen<?> container)) {
            return;
        }
        if (container.getMenu() instanceof vstorage.menu.AbstractNetworkMenu) {
            clear();
            return;
        }

        int inlineHeight = StationPanelView.inlineStationHeight(screen);
        int buttonX = inlineHeight > 0
                ? container.getLeftPos() + container.getImageWidth() - WIDTH - 4
                : container.getLeftPos();
        int buttonY = inlineHeight > 0
                ? container.getTopPos() + inlineHeight - HEIGHT - 3
                : container.getTopPos() + OFFSET_Y;
        Button claim = Button.builder(label(), pressed -> {
                    ClientPacketDistributor.sendToServer(new StationClaimPayload());
                    // Optimistic only in the label: the server sends the real number back, and if it refuses
                    // for any reason the next payload puts the old one straight back.
                    points = 0;
                    full = false;
                    pressed.setMessage(label());
                })
                .bounds(buttonX, buttonY, WIDTH, HEIGHT)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("gui.vstorage.stations.claim.tooltip")))
                .build();
        // Drawn even when the bank is empty, because its absence would be indistinguishable from a station
        // opened in person — and a player who has just walked away from a grindstone needs to know that the
        // experience went somewhere rather than nowhere.
        event.addListener(claim);
        button = claim;
    }

    private static Component label() {
        return full
                ? Component.translatable("gui.vstorage.stations.claim.full", points)
                : Component.translatable("gui.vstorage.stations.claim", points);
    }
}
