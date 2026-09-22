package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Cable — a Storage Trim that is thin (OVERVIEW §4.16).
 *
 * <p>It extends the trim rather than reimplementing it, which is the whole design: same wiring, same node kind,
 * same waterlogging, same graph bookkeeping. What differs is a shape and the fact that its connections can be
 * cut, and both of those are in {@link CableBlock}.
 *
 * <p>A run of cables across a room reads as a line rather than as a row of blocks, which is the point; trims stay
 * the full-block option because they are the ones you facade into a wall.
 */
public class StorageCableBlock extends StorageTrimBlock implements CableBlock {
    public StorageCableBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CableBlock.shape(level, pos, state);
    }

    /**
     * <b>Required, and its absence is silent.</b> Without it {@code BlockStateBase} builds a shape cache at
     * registry-freeze time by calling {@link #getShape} with an <em>empty</em> block getter, and
     * {@code getCollisionShape(level, pos)} then returns that cached shape forever — so every cable in the world
     * would collide as a bare six-pixel core with no arms, whatever it was drawn as. Nothing would log.
     */
    @Override
    public boolean hasDynamicShape() {
        return true;
    }
}
