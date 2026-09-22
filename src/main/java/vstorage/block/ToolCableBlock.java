package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Tool Cable — a Tool Link that is thin (OVERVIEW §4.16, §4.10).
 *
 * <p>Extends the Tool Link, so which workstation it adopted is still decided by which neighbour has a screen, its
 * experience bank is still the graph's, and its Config Card gesture is unchanged. Shape and cutting come from
 * {@link CableBlock}.
 */
public class ToolCableBlock extends ToolLinkBlock implements CableBlock {
    public ToolCableBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CableBlock.shape(level, pos, state);
    }

    /** See {@code StorageCableBlock#hasDynamicShape}: without this the shape is cached without its arms. */
    @Override
    public boolean hasDynamicShape() {
        return true;
    }
}
