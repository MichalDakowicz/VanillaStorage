package vstorage.client.render;

import java.util.Map;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;
import vstorage.block.NetworkNodeBlock;
import vstorage.registry.VSBlocks;

/**
 * Wraps our blocks' baked models so they can be painted (OVERVIEW §8).
 *
 * <p>Every baked state of one of our blocks is replaced with a {@link PaintedBlockModel} around the model that
 * was baked for it. With nothing painted and nothing hidden the wrapper delegates and costs one map lookup.
 *
 * <p>Done here rather than by shipping custom model JSON because paint is per <em>position</em> and a model file
 * describes a state. The state's model is still the honest fallback — it is what you see unpainted and what you
 * see the moment a facade is stripped.
 */
public final class VSModelSwap {
    private VSModelSwap() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(VSModelSwap::onModifyBakingResult);
    }

    private static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        Map<BlockState, BlockStateModel> models = event.getBakingResult().blockStateModels();
        for (BlockState state : models.keySet().toArray(BlockState[]::new)) {
            if (state.getBlock() instanceof vstorage.block.CableBlock) {
                // §4.16 — a cable is painted exactly as its block form is and additionally chooses its arms, so
                // the cable wrapper is the painted one with two answers overridden.
                models.computeIfPresent(state, (ignored, baked) -> new CableModel(baked));
            } else if (isPaintable(state.getBlock())) {
                models.computeIfPresent(state, (ignored, baked) -> new PaintedBlockModel(baked));
            } else if (state.is(VSBlocks.BASE_COAT_BLOCK.get())
                    || state.is(VSBlocks.BASE_COAT_SLAB.get()) && state.getValue(SlabBlock.TYPE) == SlabType.DOUBLE) {
                models.computeIfPresent(state, (ignored, baked) -> new BuildingCoatModel(baked));
            }
        }
    }

    /**
     * Which blocks are drawn through the wrapper (§8).
     *
     * <p>Every one of ours except the monitor, and the reason is wider than facades now: §8.1 made <em>hiding a
     * face</em> a thing any decorated block can do, so a block left out of this list is not merely un-camouflagable
     * — it also ignores the Paint Brush. The monitor stays out because it is a two-pixel plate whose whole front is
     * the screen: there is no frame there for a donor to replace.
     */
    private static boolean isPaintable(Block block) {
        return block instanceof NetworkNodeBlock && block != VSBlocks.STORAGE_MONITOR.get();
    }
}
