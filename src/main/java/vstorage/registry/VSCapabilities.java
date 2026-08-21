package vstorage.registry;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;

/**
 * The item capability on our own containers.
 *
 * <p>Two blocks need one: everything else the mod places is wiring, and the containers a network actually
 * stores in belong to vanilla or to other mods.
 *
 * <p>The <b>Armory Rack</b> is wrapped rather than hand-written, so the filter it enforces through
 * {@code canPlaceItem} (§4.13) is the same filter a hopper, a pipe from another mod and our own routing all
 * meet — one rule, one implementation, no way for the three to disagree.
 *
 * <p>The <b>Backpack Dock</b> exposes the docked item's own handler (§4.9), so a pack on the network is the
 * pack's real slots rather than a copy of them. It answers {@code null} when nothing is docked, which is what
 * makes an empty dock a member of its cluster that contributes no slots rather than a container of size zero.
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

        event.registerBlockEntity(
                Capabilities.Item.BLOCK,
                VSBlockEntities.BACKPACK_DOCK.get(),
                (dock, side) -> dock.contents());
    }
}
