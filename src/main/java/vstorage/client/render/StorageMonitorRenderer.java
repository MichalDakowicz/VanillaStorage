package vstorage.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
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
import vstorage.block.StorageMonitorBlock;
import vstorage.block.entity.StorageMonitorBlockEntity;
import vstorage.client.screen.VSPanel;

/**
 * Draws what a monitor is watching, on its face (OVERVIEW §4.8).
 *
 * <p>An item and a number, sized to be readable from across a room and no larger. Everything it draws comes
 * off the block entity's synced state — the item and the last count — so the renderer performs no lookups of
 * its own and a hundred monitors cost a hundred small item models rather than a hundred network queries.
 */
public class StorageMonitorRenderer
        implements BlockEntityRenderer<StorageMonitorBlockEntity, StorageMonitorRenderer.State> {

    /**
     * How far from the block's centre the monitor's visible surface is, along the way it faces.
     *
     * <p>The plate is the last two pixels of its cell (see {@code StorageMonitorBlock}'s shapes), so its face
     * sits at 6/16 = 0.375 <em>behind</em> the centre. A hair less than that puts the item just clear of it.
     */
    private static final float FACE_DEPTH = 0.37F;

    /** The render state: what to draw, already resolved, so {@code submit} touches no world data. */
    public static class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        ItemStackRenderState item = new ItemStackRenderState();
        String label = "";
        boolean assigned;
    }

    private final ItemModelResolver items;
    private final Font font;

    public StorageMonitorRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.itemModelResolver();
        this.font = context.font();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(
            StorageMonitorBlockEntity monitor,
            State state,
            float partialTicks,
            Vec3 cameraPosition,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(monitor, state, partialTicks, cameraPosition, breakProgress);

        state.facing = monitor.getBlockState().getValue(StorageMonitorBlock.FACING);
        state.assigned = !monitor.assigned().isEmpty();
        state.label = state.assigned ? VSPanel.shortCount(monitor.count()) : "";
        if (state.assigned) {
            this.items.updateForTopItem(
                    state.item,
                    monitor.assigned().toStack(1),
                    ItemDisplayContext.GUI,
                    monitor.getLevel(),
                    null,
                    (int) monitor.getBlockPos().asLong());
        } else {
            state.item = new ItemStackRenderState();
        }
    }

    @Override
    public void submit(
            State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.assigned) {
            return;
        }

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.5F, 0.5F);
        // Local +Z is now the face the monitor is showing. Axis.YP.rotationDegrees(θ) sends +Z to
        // (sin θ, 0, cos θ), and Direction#toYRot runs the other way round the compass, so the angle is the
        // negated y-rotation and nothing else. The +180 that used to be here turned the item and its number to
        // face into the wall, which is the third round's "the number is only visible from the back".
        poseStack.mulPose(Axis.YP.rotationDegrees(-state.facing.toYRot()));
        // The plate is two pixels thick and hugs the block behind it, so its visible surface is 6/16 short of
        // the block's centre rather than in front of it. Drawing at +0.44 put the item out at the far edge of
        // the cell, floating clear of the monitor — "the sprite hovers on the edge of the block".
        poseStack.translate(0.0F, 0.0F, -FACE_DEPTH);

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.08F, 0.0F);
        poseStack.scale(0.5F, 0.5F, 0.02F);
        state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();

        // The count sits under the item, drawn small: the block is a label, and a label that shouts is worse
        // than one you step closer to read. A hair further out than the item so the two never z-fight.
        poseStack.translate(0.0F, -0.22F, 0.005F);
        poseStack.scale(0.02F, -0.02F, 0.02F);
        int width = this.font.width(state.label);
        collector.submitText(
                poseStack,
                -width / 2.0F,
                0.0F,
                net.minecraft.util.FormattedCharSequence.forward(
                        state.label, net.minecraft.network.chat.Style.EMPTY),
                false,
                Font.DisplayMode.NORMAL,
                state.lightCoords,
                0xFFFFFFFF,
                0,
                0);
        poseStack.popPose();
    }

    /** Readable from about the distance you would stand to read a sign. */
    @Override
    public int getViewDistance() {
        return 32;
    }

    /** Registered from the client entrypoint; kept here so the renderer owns its own binding detail. */
    public static Minecraft client() {
        return Minecraft.getInstance();
    }
}
