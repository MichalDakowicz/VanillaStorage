package vstorage.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import vstorage.block.NetworkNodeBlock;
import vstorage.client.screen.ConfigCardScreen;
import vstorage.client.screen.ManualScreen;
import vstorage.item.ConfigCardItem;
import vstorage.item.StorageManualItem;
import vstorage.network.payload.CycleVariantPayload;
import vstorage.network.payload.SelectConfigCardSlotPayload;

/**
 * Sneak-scroll to cycle a placed block's frame material (OVERVIEW §8).
 *
 * <p>No GUI, no slot, no crafting step — the same shape as the trim-click camouflage it sits beside. The event is
 * only swallowed when the gesture actually applies, so sneak-scrolling anywhere else still changes your hotbar
 * slot as usual; stealing an input the player meant for something else would be worse than not having the
 * feature.
 */
public final class VSClientInput {
    private VSClientInput() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener(VSClientInput::onMouseScroll);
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

    private static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        // No screen check: this event only reaches us for in-world scrolling, and a block hit result already
        // implies the player is looking at the world rather than at a GUI.
        if (player == null || !player.isShiftKeyDown()) {
            return;
        }

        double scroll = event.getScrollDeltaY();
        if (scroll == 0.0) {
            return;
        }

        // A card's selected slot is an inventory gesture, not a block gesture: requiring the player to point at
        // air would make it fail while they are standing in the very automation room the card is for. It wins
        // over wood cycling only while a card is in the main hand, where scrolling normally changes hotbar slots.
        if (player.getMainHandItem().getItem() instanceof ConfigCardItem) {
            int current = ConfigCardItem.slotsOn(player.getMainHandItem()).selected();
            int next = Math.floorMod(current + (scroll > 0.0 ? 1 : -1), vstorage.settings.CardSlots.SLOTS);
            ClientPacketDistributor.sendToServer(new SelectConfigCardSlotPayload(false, next));
            event.setCanceled(true);
            return;
        }

        if (!(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }

        // The property, not the class. The Armory Rack carries the same VARIANT and is deliberately not a
        // NetworkNodeBlock — it works as furniture with no network at all (§4.13) — so a class check quietly
        // excluded the one block whose wood a player is most likely to want to change. The first test round
        // found it as "sneak-scroll a placed rack: fail".
        BlockState state = player.level().getBlockState(hit.getBlockPos());
        if (!state.hasProperty(NetworkNodeBlock.VARIANT)) {
            return;
        }

        ClientPacketDistributor.sendToServer(
                new CycleVariantPayload(hit.getBlockPos(), scroll > 0.0 ? 1 : -1));
        event.setCanceled(true);
    }
}
