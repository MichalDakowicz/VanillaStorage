package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import vstorage.automation.NodeRole;

/**
 * Import, Export and Stock Cable — the three automation nodes, thin (OVERVIEW §4.16, §4.7).
 *
 * <p>Extends the node, so the block entity, the rate limit, the redstone modes, the filter, the Config Card
 * gesture and the target-face setting are all the same code. §4.16's promise that a cable "keeps its target from
 * placement, as the block form does" is therefore not something this class implements — it is something it cannot
 * avoid, because the facing property and the placement rule are the node's own.
 *
 * <p>These are the three cable forms with a facing, so their role overlay is on one face of the core and the
 * blockstate's rotation aims it. The arms rotate with it and are unaffected: a set of six arms is the same set
 * whichever way it is turned.
 */
public class AutomationCableBlock extends AutomationNodeBlock implements CableBlock {
    public AutomationCableBlock(NodeRole role, Properties properties) {
        super(role, properties);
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
