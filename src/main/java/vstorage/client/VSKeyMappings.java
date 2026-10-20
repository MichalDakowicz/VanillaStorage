package vstorage.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import vstorage.VanillaStorage;

/**
 * The mod's rebindable keys (OVERVIEW §7).
 *
 * <p>§7 closes with "full keyboard navigation, narration strings, rebindable keys", and the last of those was
 * simply absent: there was no {@link KeyMapping} anywhere in the mod and quick deposit was a literal
 * {@code GLFW_KEY_SPACE} comparison inside the terminal screen. A hardcoded key is not a small omission for
 * this one in particular — Space is bound to Jump, so a player who has moved Jump has moved it for a reason,
 * and a player on a keyboard layout or an accessibility setup where Space is awkward had no recourse at all.
 *
 * <p><b>Quick deposit is bound in the GUI conflict context.</b> It only does anything while a
 * terminal is open, so declaring that is what stops the controls screen from painting it red against every
 * mapping that shares its key — including Jump, which shares it by default. Without the context, shipping a
 * default of Space would have meant shipping a conflict warning to every player.
 *
 * <p><b>Screen actions use {@link KeyMapping#matches(KeyEvent)}.</b> The game's input loop does not run while a
 * screen owns the keyboard. The two terminal-opening keys instead use IN_GAME context and consumeClick from
 * the client tick; requests are drained without sending while a screen is open, so typing never opens a menu.
 */
public final class VSKeyMappings {
    /**
     * Our own category, so the bindings sit together in Controls rather than being scattered through Inventory.
     *
     * <p>Its label is {@code key.category.vstorage.main} — {@code Identifier.toLanguageKey("key.category")},
     * which is where {@code KeyMapping.Category#label} looks and is not a name worth guessing at.
     */
    public static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(VanillaStorage.MOD_ID, "main"));

    /**
     * §7 — "Quick deposit (Space): dumps your inventory into the network through the routing rules".
     *
     * <p>Space is kept as the default because it is what §7 documents and what players who have used the mod
     * already have in their fingers. What changes is that it is now a default rather than the only option.
     */
    public static final KeyMapping QUICK_DEPOSIT = new KeyMapping(
            "key.vstorage.quick_deposit",
            KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_SPACE,
            CATEGORY);

    /** Shared V opens one full terminal; either binding can still be reassigned independently (§7). */
    public static final KeyMapping OPEN_WIRELESS = new KeyMapping("key.vstorage.open_wireless",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.KEY_V, CATEGORY);
    public static final KeyMapping OPEN_BACKPACK_TERMINAL = new KeyMapping("key.vstorage.open_backpack_terminal",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.KEY_V, CATEGORY);

    private VSKeyMappings() {}

    /** Raw keyboard state bypasses GUI conflict contexts, which may change while movement keys are held. */
    public static vstorage.settings.QuickDepositLatch newDepositLatch() {
        var key = QUICK_DEPOSIT.getKey();
        return new vstorage.settings.QuickDepositLatch(key.getType() == InputConstants.Type.KEYSYM
                && key.getValue() >= 0 && InputConstants.isKeyDown(
                        net.minecraft.client.Minecraft.getInstance().getWindow(), key.getValue()));
    }

    /** Called from the client entry point. Client-only: a dedicated server has no {@code Options} to add to. */
    public static void register(IEventBus modBus) {
        modBus.addListener(VSKeyMappings::onRegisterKeyMappings);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(VSKeyMappings::onTick);
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        // The category has to be registered before anything filed under it, or the Controls screen has a
        // mapping pointing at a heading it will not draw.
        event.registerCategory(CATEGORY);
        event.register(QUICK_DEPOSIT);
        event.register(OPEN_WIRELESS);
        event.register(OPEN_BACKPACK_TERMINAL);
    }

    private static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        boolean wireless = false;
        boolean backpack = false;
        while (OPEN_WIRELESS.consumeClick()) wireless = true;
        while (OPEN_BACKPACK_TERMINAL.consumeClick()) backpack = true;
        // Both defaults share a key. Sending two requests used to race two menu opens and show a false
        // missing-source hint. The wireless route now falls back to a linked backpack on the server.
        if ((wireless || backpack) && minecraft.player != null && minecraft.gui.screen() == null) {
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                    new vstorage.network.payload.OpenTerminalPayload(backpack && !wireless));
        }
    }
}
