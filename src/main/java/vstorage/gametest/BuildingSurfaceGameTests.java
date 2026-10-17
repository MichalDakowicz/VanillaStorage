package vstorage.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import vstorage.cosmetic.BuildingShapes;
import vstorage.cosmetic.BuildingSurface;
import vstorage.cosmetic.BuildingVolume;
import vstorage.registry.VSBlocks;

/** Native states, including all rotations/halves/waterlogging, feed the same shape-aware mesher (§8.7). */
final class BuildingSurfaceGameTests {
    private BuildingSurfaceGameTests() {}

    static void run(GameTestHelper helper) {
        for (var state : VSBlocks.BASE_COAT_STAIRS.get().getStateDefinition().getPossibleStates()) {
            int expected = switch (state.getValue(StairBlock.SHAPE)) {
                case STRAIGHT -> 6;
                case INNER_LEFT, INNER_RIGHT -> 7;
                case OUTER_LEFT, OUTER_RIGHT -> 5;
            };
            int shape = BuildingShapes.shape(state);
            if (Integer.bitCount(shape) != expected || BuildingSurface.mesh(BuildingVolume.isolated(shape)).isEmpty()) {
                helper.fail("native stair state has wrong surface occupancy: " + state); return;
            }
        }
        for (var state : VSBlocks.BASE_COAT_SLAB.get().getStateDefinition().getPossibleStates()) {
            int expected = switch (state.getValue(SlabBlock.TYPE)) {
                case BOTTOM -> BuildingVolume.BOTTOM;
                case TOP -> BuildingVolume.TOP;
                case DOUBLE -> BuildingVolume.FULL;
            };
            if (BuildingShapes.shape(state) != expected) { helper.fail("native slab shape differs from occupied half"); return; }
        }
        var full = new BlockPos(1, 1, 1);
        var slab = new BlockPos(2, 1, 1);
        helper.setBlock(full, VSBlocks.BASE_COAT_BLOCK.get());
        helper.setBlock(slab, VSBlocks.BASE_COAT_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
        var before = BuildingShapes.capture(helper.getLevel(), helper.absolutePos(full));
        if (before.shape(1, 0, 0) != BuildingVolume.BOTTOM) { helper.fail("world snapshot missed adjacent half slab"); return; }
        helper.setBlock(slab, VSBlocks.BASE_COAT_SLAB.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        var after = BuildingShapes.capture(helper.getLevel(), helper.absolutePos(full));
        if (before.equals(after) || after.shape(1, 0, 0) != BuildingVolume.TOP) {
            helper.fail("neighbor-only slab change retained stale geometry key"); return;
        }
        helper.succeed();
    }
}
