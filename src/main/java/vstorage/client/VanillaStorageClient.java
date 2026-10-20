package vstorage.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import vstorage.VanillaStorage;
import vstorage.client.screen.HubScreen;
import vstorage.client.screen.ArmoryRackScreen;
import vstorage.client.screen.ArtisanBenchScreen;
import vstorage.client.screen.NodeScreen;
import vstorage.client.screen.SalvageScreen;
import vstorage.client.screen.TerminalScreen;
import vstorage.client.render.StorageMonitorRenderer;
import vstorage.client.render.VSModelSwap;
import vstorage.registry.VSBlockEntities;
import vstorage.registry.VSMenus;

/**
 * Client-only entry point. Never loaded on a dedicated server, so client classes are safe to touch
 * from here.
 *
 * <p>Sorting, filtering and search all run client-side against the synced item index (OVERVIEW §10),
 * so most of this mod's CPU cost lives on this side of the wire rather than on the server tick.
 */
@Mod(value = VanillaStorage.MOD_ID, dist = Dist.CLIENT)
public class VanillaStorageClient {
    public VanillaStorageClient(IEventBus modBus, ModContainer container) {
        // Screens are bound to their menu types here rather than by a registry entry, because a screen class is
        // client-only and a dedicated server must never load one.
        modBus.addListener(VanillaStorageClient::onRegisterScreens);
        modBus.addListener(VanillaStorageClient::onRegisterRenderers);

        // OVERVIEW §13.6: the strict/hard-mode toggles are config settings, reachable in-game rather
        // than only by editing a file.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);

        // OVERVIEW §8: sneak-scroll cycles a placed block's frame material. Client-side because it is an input
        // gesture; the server re-derives which variant results, so the packet cannot be used to ask for one.
        VSClientInput.register(NeoForge.EVENT_BUS);

        // OVERVIEW §7 — "rebindable keys". Quick deposit was a hardcoded Space, on a key vanilla also binds
        // to Jump; it is now a mapping in the Controls screen like any other.
        VSKeyMappings.register(modBus);
        if (net.neoforged.fml.ModList.get().isLoaded("trashslot"))
            vstorage.compat.trashslot.TrashSlotSupport.register();

        // OVERVIEW §11 — every block and item says what it does, always visible rather than shift-gated.
        VSTooltips.register(NeoForge.EVENT_BUS);

        // OVERVIEW §8 — the sixteen dyes, as a tint over one texture set.
        VSColors.register(modBus);

        // OVERVIEW §4.12 — hold the Tuner and the wiring, and the clusters it has adopted, show themselves.
        VSReveal.register(NeoForge.EVENT_BUS);

        // OVERVIEW §8 — camouflage. The models are wrapped so a facaded block draws as its donor.
        VSModelSwap.register(modBus);

        // §4.10 — the Claim XP button, added to whatever station screen a Tool Link opened. Registered here
        // rather than from the payload handler so that the one place that lists what this mod reacts to stays
        // the one place to read.
        vstorage.client.StationBankView.register(NeoForge.EVENT_BUS);
        vstorage.client.StationPanelView.register(NeoForge.EVENT_BUS);

        // §9.1 — the terminal strip beside a Sophisticated backpack. A no-op without Sophisticated installed,
        // and the class that would draw it is never loaded in that case.
        vstorage.compat.sophisticated.SophisticatedSupport.registerClient(modBus);

        // Facades belong to a world; the next one is a different world.
        NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) -> {
                    vstorage.network.PaintView.clear();
                    // §4.16 — and the cuts, which belong to the same world the paint did.
                    vstorage.network.CableCutView.clear();
                    // A banked-XP session cannot outlive the connection it was granted on.
                    vstorage.client.StationBankView.clear();
                    vstorage.client.StationPanelView.clear();
                    // §9.1 — and neither can a strip's view of a network it can no longer reach.
                    vstorage.client.BackpackStripView.clear();
                });
    }

    private static void onRegisterRenderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        // OVERVIEW §4.8 — the monitor draws its item and its count on its own face.
        event.registerBlockEntityRenderer(VSBlockEntities.STORAGE_MONITOR.get(), StorageMonitorRenderer::new);
        // §4.9 — the pack a dock is holding, drawn on its front. Round 4 asked for it: a wall of docks is meant
        // to be a kit room, and as plain cubes they were indistinguishable from each other and from empty.
        event.registerBlockEntityRenderer(
                VSBlockEntities.BACKPACK_DOCK.get(), vstorage.client.render.BackpackDockRenderer::new);
    }

    private static void onRegisterScreens(RegisterMenuScreensEvent event) {
        event.register(VSMenus.TERMINAL.get(), TerminalScreen::new);
        event.register(VSMenus.HUB.get(), HubScreen::new);
        event.register(VSMenus.NODE.get(), NodeScreen::new);
        event.register(VSMenus.ARTISAN_BENCH.get(), ArtisanBenchScreen::new);
        event.register(VSMenus.ARMORY_RACK.get(), ArmoryRackScreen::new);
        event.register(VSMenus.SALVAGE.get(), SalvageScreen::new);
    }
}
