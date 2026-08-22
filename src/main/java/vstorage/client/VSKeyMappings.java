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
 * <p><b>Bound in the GUI conflict context, not the universal one.</b> The key only does anything while a
 * terminal is open, so declaring that is what stops the controls screen from painting it red against every
 * mapping that shares its key — including Jump, which shares it by default. Without the context, shipping a
 * default of Space would have meant shipping a conflict warning to every player.
 *
 * <p><b>Read through {@link KeyMapping#matches(KeyEvent)}, never through {@code isDown} or
 * {@code consumeClick}.</b> Those two are for the game's own input loop, which does not run while a screen has
 * the keyboard; a screen is handed the event and has to ask whether this mapping is what arrived.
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

    private VSKeyMappings() {}

    /** Called from the client entry point. Client-only: a dedicated server has no {@code Options} to add to. */
    public static void register(IEventBus modBus) {
        modBus.addListener(VSKeyMappings::onRegisterKeyMappings);
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        // The category has to be registered before anything filed under it, or the Controls screen has a
        // mapping pointing at a heading it will not draw.
        event.registerCategory(CATEGORY);
        event.register(QUICK_DEPOSIT);
    }
}
