package vstorage.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import vstorage.block.NetworkNodeBlock;
import vstorage.client.screen.ConfigCardScreen;
import vstorage.client.screen.FaceScreen;
import vstorage.client.screen.ManualScreen;
import vstorage.cosmetic.PaintMode;
import vstorage.item.ConfigCardItem;
import vstorage.item.PaintBrushItem;
import vstorage.item.StorageManualItem;
import vstorage.network.payload.PaintModePayload;
import vstorage.network.payload.SelectConfigCardSlotPayload;

/**
 * The client-side gestures that cannot live on an item (OVERVIEW §11).
 *
 * <p>Two kinds live here. <b>Screens</b>, because the item hook runs on both sides and common code must never
 * name a client-only class — so the item says "this interaction succeeded" and the side that has a screen opens
 * one. And <b>sneak-scroll</b>, which is not an item hook at all: it is a raw input event, and the only thing
 * that can decide whether the gesture applies is the client, which is why the event is swallowed only when it
 * actually did something. Stealing an input the player meant for their hotbar would be worse than not having
 * the feature.
 *
 * <p><b>The scroll handler was lost for a round.</b> It used to also cycle a placed block's frame material;
 * §8.2 removed the frame materials and the whole listener went with them — including the Config Card's slot
 * cycling, which §4.12 documents and which had simply stopped existing. It is restored here alongside the Paint
 * Brush's own use of the same gesture (§8.3).
 */
public final class VSClientInput {
    private VSClientInput() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener(VSClientInput::onMouseScroll);
        gameBus.addListener(VSClientInput::onRightClickItem);
        gameBus.addListener(VSClientInput::onRightClickBlock);
    }

    /**
     * Opens the Storage Manual (§11) and the Config Card chooser (§4.12).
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

    /**
     * Opens the face screen when the brush's wheel is on Faces (§8.3).
     *
     * <p>This is the answer to "how does the face screen open", and it is deliberately not a new click: the
     * brush's clicks were all spoken for after round 4, so the mode picks which of them this is and the click
     * itself is the same plain right-click it always was.
     *
     * <p>Four things have to be false for the screen to open, and each of them is a gesture that already means
     * something else: sneaking strips the facade, an armed copy pastes, a mode other than Faces edits, and a
     * block that is not ours is not the brush's business. The event is not cancelled — the server still sees
     * the click and answers it with {@code InteractionResult.CONSUME}, which is what stops the brush from also
     * placing whatever is in the other hand.
     */
    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide() || event.getEntity().isShiftKeyDown()) {
            return;
        }
        ItemStack held = event.getItemStack();
        if (!(held.getItem() instanceof PaintBrushItem)
                || PaintBrushItem.modeOf(held) != PaintMode.FACES
                || PaintBrushItem.copySourceOf(held) != null) {
            return;
        }
        BlockState state = event.getLevel().getBlockState(event.getPos());
        if (!(state.getBlock() instanceof NetworkNodeBlock)) {
            return;
        }
        Minecraft.getInstance().setScreenAndShow(new FaceScreen(event.getPos(), state));
    }

    /**
     * Sneak-scroll: the Config Card's slots (§4.12) and the Paint Brush's mode (§8.3).
     *
     * <p>Main hand only for both. Scrolling normally changes the hotbar selection, so a gesture that only reads
     * the <em>off</em> hand would steal the wheel from a player holding an unrelated item — and the hand you
     * are pointing with is the one you think the gesture is about.
     */
    private static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        // No screen check: this event only reaches us for in-world scrolling.
        if (player == null || !player.isShiftKeyDown()) {
            return;
        }
        double scroll = event.getScrollDeltaY();
        if (scroll == 0.0) {
            return;
        }
        int step = scroll > 0.0 ? 1 : -1;
        ItemStack main = player.getMainHandItem();

        if (main.getItem() instanceof ConfigCardItem) {
            int current = ConfigCardItem.slotsOn(main).selected();
            int next = Math.floorMod(current + step, vstorage.settings.CardSlots.SLOTS);
            ClientPacketDistributor.sendToServer(new SelectConfigCardSlotPayload(false, next));
            event.setCanceled(true);
            return;
        }

        if (main.getItem() instanceof PaintBrushItem) {
            // The direction, never the mode. See PaintModePayload: the server owns where the wheel stops, so
            // two scrolls in the same tick cannot leave the two sides disagreeing about it.
            ClientPacketDistributor.sendToServer(new PaintModePayload(step));
            event.setCanceled(true);
        }
    }
}
