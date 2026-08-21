package vstorage.block;

import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import vstorage.network.graph.NodeKind;

/**
 * Storage Trim — the wiring (OVERVIEW §3.2).
 *
 * <p>It is deliberately a <b>full block, one per block position</b>: no thin parts, no multipart geometry, no
 * two trims sharing a space. That is not a simplification, it is the reason the graph stays cheap — a storage
 * room built out of solid blocks means connectivity is a question about six neighbours, answerable from the
 * blockstate alone, with no ticker and no per-shape bookkeeping (§3.2, §10).
 *
 * <p>Because it is a full cube there is nothing for a connected-texture blockstate to express, so the state
 * carries only the frame material and whether it is waterlogged, rather than six connection flags no model
 * would read.
 */
public class StorageTrimBlock extends NetworkNodeBlock implements SimpleWaterloggedBlock {
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    public StorageTrimBlock(Properties properties) {
        super(NodeKind.TRIM, properties);
        this.registerDefaultState(this.defaultBlockState().setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
        return super.getStateForPlacement(context).setValue(WATERLOGGED, fluid.is(Fluids.WATER));
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }
}
