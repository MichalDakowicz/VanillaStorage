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
 * Draws the pack a dock is holding, on its front (OVERVIEW §4.9).
 *
 * <p>Round 4 asked for this: <i>"backpack dock would look very good as a model instead of a block so items could
 * be visible inside"</i>. The reason it matters is that §4.9's whole point is a wall of docks being a kit room —
 * "my mining pack is the third one" — and as a plain cube every dock looked identical to every other and to
 * whether it held anything at all. The only way to find out was to click one, which is the opposite of what a
 * rack of gear is for.
 *
 * <p>The bracket landed after this did, and the only thing it changed here is {@link #FACE_DEPTH}: the pack used
 * to hang a hair proud of a full cube's face because that was the only place it could, and it now sits inside the
 * arms. Splitting the two apart that way is why the pack was visible a whole feature before the silhouette was.
 *
 * <p>Everything drawn comes off the block entity's synced state, so a hundred docks cost a hundred small item
 * models and no lookups (§10). A dock holding nothing draws nothing and returns on its first line.
 */
public class BackpackDockRenderer
        implements BlockEntityRenderer<BackpackDockBlockEntity, BackpackDockRenderer.State> {

    /**
     * How far along its facing the pack sits from the block's centre.
     *
     * <p><b>Inside the bracket now, not proud of a cube.</b> It used to be 0.505 — a hair past a full block's
     * front face, which was the only place a pack could hang when the dock was a cube. The bracket's arms run from
     * z=4 to z=13, so 3/16 puts the pack a pixel in front of their front edge: visible from the side and from
     * above, and framed by the arms rather than stuck onto them.
     */
    private static final float FACE_DEPTH = 0.1875F;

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
        poseStack.translate(0.0F, 0.0F, FACE_DEPTH);

        // Two thirds size and flattened. Two thirds is what fits: the bracket's arms are two pixels each, so the
        // gap between them is twelve, and a pack any wider would clip into them. The flattening is what makes it
        // read as hanging in the bracket rather than as a second block wedged into it.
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
