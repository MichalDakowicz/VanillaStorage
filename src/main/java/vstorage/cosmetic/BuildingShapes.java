package vstorage.cosmetic;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import vstorage.registry.VSBlocks;

/** Native shape adapter; every decorative form joins the same copper surface without becoming wiring (§8.7). */
public final class BuildingShapes {
    private static final Map<BlockState, Integer> SHAPES = new ConcurrentHashMap<>();
    private BuildingShapes() {}

    public static boolean building(BlockState state) {
        return state.is(VSBlocks.BASE_COAT_BLOCK.get()) || state.is(VSBlocks.BASE_COAT_SLAB.get())
                || state.is(VSBlocks.BASE_COAT_STAIRS.get());
    }

    public static int shape(BlockState state) {
        if (!building(state)) return 0;
        return SHAPES.computeIfAbsent(state, nativeState -> {
            var boxes = nativeState.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
            int result = 0;
            for (int z = 0; z < 2; z++) for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) {
                double px = x * 0.5 + 0.25, py = y * 0.5 + 0.25, pz = z * 0.5 + 0.25;
                for (var box : boxes) if (px >= box.minX && px < box.maxX && py >= box.minY && py < box.maxY
                        && pz >= box.minZ && pz < box.maxZ) {
                    result |= 1 << (x + 2 * y + 4 * z);
                    break;
                }
            }
            return result;
        });
    }

    public static BuildingVolume capture(BlockGetter level, BlockPos pos) {
        var cursor = new BlockPos.MutableBlockPos();
        return BuildingVolume.capture((x, y, z) -> {
            cursor.setWithOffset(pos, x, y, z);
            return shape(level.getBlockState(cursor));
        });
    }
}
