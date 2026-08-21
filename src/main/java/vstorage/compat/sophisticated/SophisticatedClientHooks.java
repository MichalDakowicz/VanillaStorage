package vstorage.compat.sophisticated;

import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.p3pp3rf1y.sophisticatedcore.client.gui.UpgradeGuiManager;

/**
 * The client half of the Sophisticated integration (OVERVIEW §9.1).
 *
 * <p>A class of its own rather than two methods on {@link SophisticatedHooks}, and the reason is the same one
 * that gave the mod a separate client entrypoint: <b>the JVM verifies a whole class when it loads it</b>, so a
 * single method mentioning {@code UpgradeGuiManager} — which reaches {@code StorageScreenBase} and through it
 * {@code AbstractContainerScreen} — would make the common class unloadable on a dedicated server, where that
 * vanilla class does not exist. Splitting on the dist line is not tidiness; it is the difference between a
 * server that boots and one that does not.
 */
public final class SophisticatedClientHooks {
    private SophisticatedClientHooks() {}

    /**
     * Registers the strip as the upgrade's settings tab, from client setup.
     *
     * <p>Called by {@link SophisticatedSupport} rather than listening for the event itself, for the same reason
     * the common half is: the decision of whether to call it belongs in a class that names no Sophisticated type.
     *
     * <p>{@code enqueueWork} because {@code UpgradeGuiManager}'s registry is a plain map and setup listeners run
     * in parallel — the same reason the container type is registered that way on the common side.
     */
    static void registerTab(FMLClientSetupEvent event) {
        event.enqueueWork(() ->
                UpgradeGuiManager.registerTab(SophisticatedHooks.CONTAINER_TYPE, BackpackTerminalTab::new));
    }
}
