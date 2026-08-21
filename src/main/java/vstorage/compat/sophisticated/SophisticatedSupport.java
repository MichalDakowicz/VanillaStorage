package vstorage.compat.sophisticated;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import vstorage.network.payload.StripActionPayload;

/**
 * The one door between Vanilla Storage and Sophisticated (OVERVIEW §9.1, §9.2).
 *
 * <p><b>Nothing in this class names a Sophisticated type, and that is a load-bearing rule rather than a style
 * choice.</b> The JVM verifies a method when its class is loaded, and verification resolves the types a method's
 * bytecode assigns between — so a single {@code new SomeSophisticatedSubclass(...)} in a method that can run
 * without Sophisticated installed turns into a {@code NoClassDefFoundError} at class-load time, long before the
 * branch guarding it is ever evaluated. The guard therefore has to live in a class the verifier can check
 * entirely against vanilla types, with every Sophisticated-typed member behind a static call whose descriptor is
 * vanilla ({@link SophisticatedHooks}). That class is loaded the first time such a call executes, which by
 * construction is only ever inside {@link #loaded()}.
 *
 * <p>This is the same soft-dependency discipline the JEI integration follows, with one difference worth naming:
 * JEI finds <em>us</em> by scanning for a plugin annotation, so nothing of ours ever has to ask whether JEI is
 * there. Sophisticated is the other way round — we register into it — so somebody has to ask, and this is the
 * only place that does.
 */
public final class SophisticatedSupport {
    /** The module that owns the upgrade and upgrade-GUI API. Backpacks and Storage both depend on it. */
    public static final String CORE = "sophisticatedcore";

    private static Boolean loaded;

    private SophisticatedSupport() {}

    /**
     * Whether Sophisticated Core is installed.
     *
     * <p>Cached after the first answer: {@code ModList} is fixed once the game has loaded, and this is asked on
     * a click path.
     */
    public static boolean loaded() {
        if (loaded == null) {
            loaded = ModList.get().isLoaded(CORE);
        }
        return loaded;
    }

    /**
     * Registers everything that plugs into Sophisticated, or does nothing at all.
     *
     * <p>Called from the mod constructor, which is after mod discovery, so {@link ModList} already knows the
     * answer.
     */
    public static void register(IEventBus modBus) {
        if (loaded()) {
            SophisticatedHooks.register(modBus);
        }
    }

    /**
     * The client half: the upgrade's tab on the backpack screen. Called from the client entrypoint.
     *
     * <p>Separate from {@link #register} because the class it reaches names client-only Minecraft types — see
     * {@link SophisticatedClientHooks} on why a dedicated server must never load them.
     */
    public static void registerClient(IEventBus modBus) {
        if (loaded()) {
            SophisticatedClientHooks.register(modBus);
        }
    }

    /**
     * The Backpack Terminal Upgrade item, or the inert stand-in.
     *
     * <p>Declared to return {@link Item} rather than the upgrade class, which is what lets the verifier check
     * this method without loading anything of Sophisticated's.
     */
    public static Item upgradeItem(Item.Properties properties) {
        return loaded()
                ? SophisticatedHooks.upgradeItem(properties)
                : new vstorage.item.InertUpgradeItem(
                        properties, "tooltip.vstorage.backpack_terminal_upgrade.requires");
    }

    /**
     * A strip's request (§9.1).
     *
     * <p>Silently dropped without Sophisticated, because there is no legitimate way for a client to have a strip
     * open in that state — no backpack screen, no upgrade, no tab. A payload arriving anyway is a stale or
     * forged one, and the mod's rule for those is that they do nothing rather than complain.
     */
    public static void handleStrip(ServerPlayer player, StripActionPayload payload) {
        if (loaded()) {
            SophisticatedHooks.handleStrip(player, payload);
        }
    }
}
