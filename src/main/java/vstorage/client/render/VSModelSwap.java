package vstorage.client.render;

import java.util.Map;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;
import vstorage.block.NetworkNodeBlock;
import vstorage.registry.VSBlocks;

/**
 * Wraps our blocks' baked models so they can wear a facade (OVERVIEW §8).
 *
 * <p>Every baked state of a facadeable block is replaced with a {@link FacadeModel} around the model that was
 * baked for it. When no facade is present the wrapper delegates and costs one map lookup; when one is, the
 * donor's model draws instead.
 *
 * <p>Done here rather than by shipping custom model JSON because the disguise is per <em>position</em>, and a
 * model file describes a state. The state's model is still the honest fallback — it is what you see with no
 * facade and what a Tuner-less player sees the moment one is stripped.
 */
public final class VSModelSwap {
    private VSModelSwap() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(VSModelSwap::onModifyBakingResult);
    }

    private static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        Map<BlockState, BlockStateModel> models = event.getBakingResult().blockStateModels();
        for (BlockState state : models.keySet().toArray(BlockState[]::new)) {
            if (isFacadeable(state.getBlock())) {
                models.computeIfPresent(state, (ignored, baked) -> new FacadeModel(baked));
            }
        }
    }

    /**
     * Which blocks can wear a disguise (§8).
     *
     * <p>The wiring blocks, which is the case the feature exists for — a trim run through a wall should read
     * as the wall. The Armory Rack is deliberately not included: its own face is the thing that makes a room
     * of them read as an armoury.
     */
    private static boolean isFacadeable(Block block) {
        return block instanceof NetworkNodeBlock && block != VSBlocks.STORAGE_MONITOR.get();
    }
}
