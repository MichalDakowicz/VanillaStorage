package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Link Cable — a Storage Link that is thin (OVERVIEW §4.16, §4.2).
 *
 * <p>Extends the link, so it adopts the whole touching cluster exactly as the block form does and the placement
 * notice fires the same way. The only difference is the shape and that its connections can be cut, both of which
 * live in {@link CableBlock}.
 *
 * <p>Worth stating because it is the one cable form where the arm matters most: a link cable draws an arm toward
 * the container wall it adopted, which is the closest thing this mod has to showing a player <em>which</em>
 * cluster a link took. See {@link CableBlock#joinable} for what that arm can and cannot see.
 */
public class LinkCableBlock extends StorageLinkBlock implements CableBlock {
    public LinkCableBlock(Properties properties) {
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
