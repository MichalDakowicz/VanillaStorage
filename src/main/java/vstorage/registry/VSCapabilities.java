package vstorage.registry;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;

/**
 * The item capability on our own containers.
 *
 * <p>Only the Armory Rack needs one: everything else the mod places is wiring, and the containers a network
 * actually stores in belong to vanilla or to other mods. The rack is wrapped rather than hand-written, so the
 * filter it enforces through {@code canPlaceItem} (§4.13) is the same filter a hopper, a pipe from another mod
 * and our own routing all meet — one rule, one implementation, no way for the three to disagree.
 */
public final class VSCapabilities {
    private VSCapabilities() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(VSCapabilities::onRegisterCapabilities);
    }

    private static void onRegisterCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.Item.BLOCK,
                VSBlockEntities.ARMORY_RACK.get(),
                (rack, side) -> VanillaContainerWrapper.of(rack));
    }
}
