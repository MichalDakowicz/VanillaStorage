package vstorage.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import vstorage.block.BackpackDockBlock;
import vstorage.block.entity.BackpackDockBlockEntity;

/**
 * Draws the pack a dock is holding, standing on the tray's connector (OVERVIEW §4.9).
 *
 * <p>Round 4 asked for this: <i>"backpack dock would look very good as a model instead of a block so items could
 * be visible inside"</i>. The reason it matters is that §4.9's whole point is a wall of docks being a kit room —
 * "my mining pack is the third one" — and as a plain cube every dock looked identical to every other and to
 * whether it held anything at all. The only way to find out was to click one, which is the opposite of what a
 * rack of gear is for.
 *
 * <p>The silhouette came after this did, twice, and each time the only thing it changed here was where the pack
 * sits: a hair proud of a full cube's face while the dock was a cube, three pixels inside the first bracket's arms,
 * and now standing on the iron connector in the middle of the user's tray ({@link #PACK_LIFT}). Splitting the two
 * apart that way is why the pack was visible a whole feature before the silhouette was.
 *
 * <p>Everything drawn comes off the block entity's synced state, so a hundred docks cost a hundred small item
 * models and no lookups (§10). A dock holding nothing draws nothing and returns on its first line.
 */
public class BackpackDockRenderer
        implements BlockEntityRenderer<BackpackDockBlockEntity, BackpackDockRenderer.State> {

    /**
     * How far the pack's centre sits below the block's, so that it stands on the connector.
     *
     * <p><b>On the connector, not hung on a wall.</b> The first bracket had no floor to stand on, so the pack hung
     * three pixels in front of its arms at mid-height ({@code FACE_DEPTH = 0.1875} along the facing). The user's
     * tray has a floor with an iron hopper head in the middle of it — the part the pack connects through — so the
     * pack now stands on that, centred, which is also what keeps it clear of the back wall and the front ledge. The
     * connector's top is at 1.15/16 and the pack is two thirds of a block tall, so its centre is 1.15/16 + 1/3.
     * Keeping the old depth would have hung it over the open front of the tray, a pixel from the ledge.
     */
    private static final float PACK_LIFT = 1.15F / 16.0F + 0.33F - 0.5F;

    /** The render state: what to draw, already resolved, so {@code submit} touches no world data. */
    public static class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        ItemStackRenderState item = new ItemStackRenderState();
        boolean docked;
    }

    private final ItemModelResolver items;

    public BackpackDockRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.itemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(
            BackpackDockBlockEntity dock,
            State state,
            float partialTicks,
            Vec3 cameraPosition,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(dock, state, partialTicks, cameraPosition, breakProgress);

        state.facing = dock.getBlockState().getValue(BackpackDockBlock.FACING);
        state.docked = !dock.isEmpty();
        if (state.docked) {
            // GUI display context, like the monitor's: a pack's own model is drawn for an inventory slot and
            // that is the view that reads as "this is the item", rather than the held or fixed variants which
            // are posed for a hand or a frame.
            this.items.updateForTopItem(
                    state.item,
                    dock.docked(),
                    ItemDisplayContext.GUI,
                    dock.getLevel(),
                    null,
                    (int) dock.getBlockPos().asLong());
        } else {
            state.item = new ItemStackRenderState();
        }
    }

    @Override
    public void submit(
            State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.docked) {
            return;
        }

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.5F, 0.5F);
        // Local +Z becomes the face the dock is showing. The same rotation the monitor uses and for the same
        // reason it is negated: Axis.YP.rotationDegrees sends +Z to (sin, 0, cos) while Direction#toYRot runs
        // the other way round the compass. Getting the sign wrong here hangs the pack inside the wall, which is
        // exactly how the monitor's version was reported in round 3.
        poseStack.mulPose(Axis.YP.rotationDegrees(-state.facing.toYRot()));
        poseStack.translate(0.0F, PACK_LIFT, 0.0F);

        // Two thirds size and flattened. Two thirds is what fits: the tray's side walls leave eleven pixels between
        // them, and a pack any wider would clip into them. The flattening is what makes it read as a pack standing
        // in the tray rather than as a second block wedged into it.
        poseStack.scale(0.66F, 0.66F, 0.06F);
        state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }

    /** About as far as you would stand to pick a pack off a wall of them. */
    @Override
    public int getViewDistance() {
        return 32;
    }
}
