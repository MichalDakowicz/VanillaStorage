package vstorage;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import vstorage.command.VSCommands;
import vstorage.config.VSConfig;
import vstorage.data.VSDataGeneration;
import vstorage.network.VSNetworkEvents;
import vstorage.network.VSPayloads;
import vstorage.network.graph.PackedPosSelfCheck;
import vstorage.registry.VSRegistries;

/**
 * Entry point for Vanilla Storage.
 *
 * <p>The mod deliberately owns no ticking block entities for network wiring: connectivity is derived
 * from blockstates and cached in per-level saved data, so placing or breaking a block costs one
 * bounded graph update instead of a per-tick traversal.
 */
@Mod(VanillaStorage.MOD_ID)
public class VanillaStorage {
    public static final String MOD_ID = "vstorage";
    public static final Logger LOGGER = LogUtils.getLogger();

    public VanillaStorage(IEventBus modBus, ModContainer container) {
        // The graph core duplicates BlockPos's packing so it can be tested without the game; refuse to
        // start if that duplication has drifted, rather than silently corrupting clusters.
        PackedPosSelfCheck.run();

        VSRegistries.register(modBus);
        VSDataGeneration.register(modBus);
        VSPayloads.register(modBus);
        VSNetworkEvents.register(NeoForge.EVENT_BUS);
        // §3.3 — the chunk-ticket controller has to exist before any level loads, or NeoForge discards the
        // tickets it saved for us and force-loading silently stops working after a restart.
        vstorage.network.ChunkKeeper.register(modBus);
        VSCommands.register(NeoForge.EVENT_BUS);
        // §7 — the keep mark comes off a stack the moment it moves; see KeepMarks for the three doors.
        vstorage.settings.KeepMarks.register(NeoForge.EVENT_BUS);
        // The gametests of `runGameTestServer`. Registering the loader is all this costs outside a test run; the
        // functions themselves are only ever called by the test framework.
        vstorage.gametest.VSGameTests.register(modBus);

        // OVERVIEW §9.1 — the Backpack Terminal Upgrade, if Sophisticated Core is installed. Everything this
        // touches lives behind one ModList check; see SophisticatedSupport on why the check cannot live in the
        // class that does the work.
        vstorage.compat.sophisticated.SophisticatedSupport.register(modBus);

        // Server-side, because every value in it either changes gameplay or changes server cost, and a
        // client must never hold a different opinion about them than the server does (OVERVIEW §13.6).
        container.registerConfig(ModConfig.Type.SERVER, VSConfig.SERVER_SPEC);

        // And two screen habits that are nobody else's business (§7). Client rather than common on purpose: an
        // admin deciding whether your search box takes the keyboard would be a server telling you how to hold
        // your mouse. See VSConfig.Client.
        container.registerConfig(ModConfig.Type.CLIENT, VSConfig.CLIENT_SPEC);

        LOGGER.info("Vanilla Storage loading");
    }

    /** Builds an {@link Identifier} in this mod's namespace. */
    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
