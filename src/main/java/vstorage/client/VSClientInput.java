package vstorage.client;

import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import vstorage.client.screen.ConfigCardScreen;
import vstorage.client.screen.ManualScreen;
import vstorage.item.ConfigCardItem;
import vstorage.item.StorageManualItem;
import vstorage.network.payload.SelectConfigCardSlotPayload;

/**
 * The client-side gestures that cannot live on an item (OVERVIEW §11).
 *
 * <p>One at the moment: opening the Storage Manual, which has to be done by the side that has a screen.
 *
 * <p>This class used to also own sneak-scroll cycling a placed block's frame material. §8.2 removed the frame
 * materials, so the gesture went with them — and the gesture being free again is what let the Config Card have
 * it (§4.12). Two features competing for one input was going to be a problem shortly regardless.
 */
public final class VSClientInput {
    private VSClientInput() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener(VSClientInput::onRightClickItem);
    }

    /**
     * Opens the Storage Manual (§11).
     *
     * <p>Handled here rather than from the item so that no client-only class is ever named by common code: the
     * item says "this interaction succeeded" on both sides, and the screen is opened by the side that has one.
     */
    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getItemStack().getItem() instanceof StorageManualItem && event.getLevel().isClientSide()) {
            Minecraft.getInstance().setScreenAndShow(new ManualScreen());
            return;
        }
        if (event.getItemStack().getItem() instanceof ConfigCardItem && event.getLevel().isClientSide()) {
            Minecraft.getInstance().setScreenAndShow(new ConfigCardScreen(event.getHand(), event.getItemStack()));
        }
    }

}
