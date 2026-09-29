package vstorage.client.render;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import vstorage.block.CableBlock;
import vstorage.cosmetic.CableLook;

/**
 * Draws a cable with only the arms it actually reaches on, and a collar or a port where each belongs (OVERVIEW
 * §4.16, {@link CableLook}).
 *
 * <p>A few lines on top of {@link PaintedBlockModel}, and that is the point: a cable is painted, facaded and
 * dyed by exactly the same code as its full-block form, because it <em>is</em> its full-block form with a
 * different shape. The only things it answers differently are what each side draws and what a facade does to
 * its overlay.
 *
 * <p><b>The arms are computed here rather than kept on the blockstate.</b> Six connection booleans would have been
 * the idiomatic answer and it costs about 23,000 extra blockstates across the six cable forms, because our blocks
 * already carry a dye and the automation cables a six-way facing on top of it. {@link CableBlock} carries the
 * arithmetic; this class is only the seam that lets the mesher ask for it. The same function answers the collision
 * shape, so what you can walk into is what you can see.
 */
public class CableModel extends PaintedBlockModel {
    public CableModel(BlockStateModel original) {
        super(original);
    }

    @Override
    protected int cableLook(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return CableBlock.look(level, pos, state);
    }

    @Override
    protected int contextFreeCableLook() {
        return CableLook.lone();
    }

    @Override
    protected boolean keepsOverlayUnderFacade() {
        return false;
    }
}
