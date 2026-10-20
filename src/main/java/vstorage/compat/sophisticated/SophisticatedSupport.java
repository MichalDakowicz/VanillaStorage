package vstorage.compat.sophisticated;

import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import vstorage.network.payload.StripActionPayload;
import net.minecraft.world.entity.player.Player;
import vstorage.menu.TerminalMenu;
import java.util.Optional;
import vstorage.network.payload.KeepListPayload;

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

    private SophisticatedSupport() {}

    /**
     * Whether Sophisticated Core is installed.
     *
     * <p><b>Deliberately not cached, and that is a fix rather than an oversight.</b> The first version cached the
     * answer in a {@code Boolean} field, which turned "asked before {@link ModList} could answer" into "wrong for
     * the rest of the session" — and every part of this feature hangs off it, so one early {@code false} would
     * register the item as the inert stand-in, skip the container type, and leave the player with an upgrade that
     * a backpack silently refuses and no tab to explain why. A set lookup is not worth that risk; the guard is
     * asked once per registration and once per packet, not per frame.
     *
     * <p>The null check on {@code ModList.get()} is the same thought carried one step further: during very early
     * loading there may be no list at all, and "no" is the safe answer to give then rather than an exception.
     */
    public static boolean loaded() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(CORE);
    }

    public static void openTerminalFromKey(ServerPlayer player) {
        if (player.containerMenu != player.inventoryMenu || !player.containerMenu.getCarried().isEmpty()) return;
        if (tryOpenTerminalFromKey(player)) return;
        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.vstorage.backpack.no_terminal"), true);
    }

    /** Quiet fallback for the shared opening key; optional classes stay behind the mod guard. */
    public static boolean tryOpenTerminalFromKey(ServerPlayer player) {
        return player.containerMenu == player.inventoryMenu && player.containerMenu.getCarried().isEmpty()
                && loaded() && ModList.get().isLoaded("sophisticatedbackpacks") && BackpackTerminalKey.open(player);
    }

    /**
     * Registers everything that plugs into Sophisticated, or does nothing at all.
     *
     * <p><b>The listener is added unconditionally and the guard runs inside it.</b> This is called from the mod
     * constructor, and whether {@link ModList} can be trusted that early is exactly the assumption that made the
     * upgrade unslottable the first time. Common setup is late enough to be certain, so the question is asked
     * there instead — and asking it inside a listener costs nothing, because a game without Sophisticated simply
     * runs one {@code isLoaded} and returns.
     *
     * <p>Adding the listener here rather than in {@link SophisticatedHooks} is what keeps the verifier happy: the
     * method reference below is to a method of <em>this</em> class, whose descriptor names nothing of
     * Sophisticated's. See the class comment.
     */
    public static void register(IEventBus modBus) {
        modBus.addListener(SophisticatedSupport::onCommonSetup);
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        if (loaded()) {
            SophisticatedHooks.registerContainerType(event);
        }
    }

    /**
     * The client half: the upgrade's tab on the backpack screen. Called from the client entrypoint.
     *
     * <p>Separate from {@link #register} because the class it reaches names client-only Minecraft types — see
     * {@link SophisticatedClientHooks} on why a dedicated server must never load them.
     */
    public static void registerClient(IEventBus modBus) {
        modBus.addListener(SophisticatedSupport::onClientSetup);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        if (loaded()) {
            SophisticatedClientHooks.registerTab(event);
        }
    }

    /**
     * The Backpack Terminal Upgrade item, or the inert stand-in.
     *
     * <p>Declared to return {@link Item} rather than the upgrade class, which is what lets the verifier check
     * this method without loading anything of Sophisticated's.
     */
    public static Item upgradeItem(Item.Properties properties) {
        boolean present = loaded();
        // One line, once, at registration, and it stays in. "The backpack will not take the upgrade" is a report
        // that cannot be told apart from "the item is the inert stand-in" by looking at the screen — the slot
        // refuses silently either way — and that ambiguity cost a test round. This says which side to look at,
        // in the log the player already sends.
        vstorage.VanillaStorage.LOGGER.info(
                "Backpack Terminal Upgrade registered as {} (sophisticatedcore {})",
                present ? "the real upgrade" : "an inert stand-in",
                present ? "present" : "absent");
        return present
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

    /** Native descriptors keep optional Core types out of payload registration and dedicated-server loading. */
    public static Optional<TerminalMenu> workstationMenu(Player player, int containerId) {
        return loaded() ? SophisticatedHooks.workstationMenu(player, containerId) : Optional.empty();
    }

    public static void handleKeepList(ServerPlayer player, KeepListPayload payload) {
        if (loaded()) {
            SophisticatedHooks.handleKeepList(player, payload);
        }
    }

    public static boolean ownsTerminal(Player player, int containerId) {
        return loaded() && SophisticatedHooks.ownsTerminal(player, containerId);
    }

    public static void handleRecipeTransfer(ServerPlayer player, vstorage.network.payload.RecipeTransferPayload payload) {
        if (loaded()) SophisticatedHooks.handleRecipeTransfer(player, payload);
    }

    public static void handleDeposit(ServerPlayer player, vstorage.network.payload.BackpackDepositPayload payload) {
        if (loaded()) SophisticatedHooks.handleDeposit(player, payload);
    }

    public static void handleKeepMark(ServerPlayer player, vstorage.network.payload.KeepMarkPayload payload) {
        if (loaded()) SophisticatedHooks.handleKeepMark(player, payload);
    }

    public static @Nullable Predicate<ServerPlayer> backpackReturn(Player player) {
        return loaded() ? SophisticatedHooks.backpackReturn(player) : null;
    }

    public static boolean isSalvageBackpack(net.minecraft.world.item.ItemStack stack) {
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return loaded() && "sophisticatedbackpacks".equals(id.getNamespace())
                && (id.getPath().equals("backpack") || id.getPath().endsWith("_backpack"));
    }

    public static boolean backpackHasContents(net.minecraft.world.item.ItemStack stack) {
        return isSalvageBackpack(stack) && BackpackSalvage.hasContents(stack);
    }

    public static java.util.List<net.minecraft.world.item.ItemStack> emptySalvageBackpack(net.minecraft.world.item.ItemStack stack) {
        return isSalvageBackpack(stack) ? BackpackSalvage.empty(stack) : java.util.List.of();
    }

    /** Client-only call site; the descriptor contains no optional mod type. */
    public static boolean routeClientQuickMove(int containerId, int slot, String source) {
        return loaded() && SophisticatedClientHooks.routeQuickMove(containerId, slot, source);
    }
}
