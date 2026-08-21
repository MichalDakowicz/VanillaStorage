package vstorage.data;

import java.util.List;
import java.util.Set;
import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.data.event.GatherDataEvent;

/**
 * Data generation entry point.
 *
 * <p>Split across the two events on purpose: models and blockstates are client assets and must never be reached
 * from a dedicated server's classpath, so they are registered only under {@link GatherDataEvent.Client}. Tags,
 * recipes and loot are server data.
 *
 * <p>Run with {@code gradlew runData}. Output lands in {@code src/generated/resources}, which is a source root,
 * so generated files are committed and reviewable rather than being rebuilt silently at package time.
 */
public final class VSDataGeneration {
    private VSDataGeneration() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(VSDataGeneration::onGatherClientData);
        modBus.addListener(VSDataGeneration::onGatherServerData);
    }

    private static void onGatherClientData(GatherDataEvent.Client event) {
        event.createProvider(VSModels::new);
    }

    private static void onGatherServerData(GatherDataEvent.Server event) {
        // Item tags depend on block tags being built first, so the two are created as a pair.
        event.createBlockAndItemTags(VSBlockTags::new, (output, registries, blockTags) ->
                new VSItemTags(output, registries));

        event.createProvider(VSRecipes.Runner::new);

        event.createProvider((output, registries) -> new LootTableProvider(
                output,
                Set.of(),
                List.of(new LootTableProvider.SubProviderEntry(VSBlockLoot::new, LootContextParamSets.BLOCK)),
                registries));
    }
}
