package vstorage.registry;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import vstorage.VanillaStorage;
import vstorage.automation.NodeRole;
import vstorage.block.entity.ArmoryRackBlockEntity;
import vstorage.block.entity.AutomationNodeBlockEntity;
import vstorage.block.entity.BackpackDockBlockEntity;
import vstorage.block.entity.ArtisanBenchBlockEntity;
import vstorage.block.entity.CraftingTerminalBlockEntity;
import vstorage.block.entity.NetworkHubBlockEntity;
import vstorage.block.entity.SalvageBenchBlockEntity;
import vstorage.block.entity.StorageMonitorBlockEntity;
import vstorage.block.entity.StorageTerminalBlockEntity;

/**
 * Block entity type registry.
 *
 * <p>26.2 dropped {@code BlockEntityType.Builder}: the type is constructed directly from a factory
 * plus its valid blocks, which is what {@link #register} wraps.
 *
 * <p>A block entity here is a place to keep <em>state</em>, never a ticker. The network graph is
 * event-driven (OVERVIEW §10), so no type registered in this class should ever hold a ticking
 * behaviour.
 */
public final class VSBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, VanillaStorage.MOD_ID);

    /** OVERVIEW §5.3, §5.4 — where a network's authored settings and reserve table will live. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NetworkHubBlockEntity>> NETWORK_HUB =
            register("network_hub", NetworkHubBlockEntity::new, VSBlocks.NETWORK_HUB);

    /** OVERVIEW §4.4 — per-block terminal state; the player's own layout lives on the player. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StorageTerminalBlockEntity>> STORAGE_TERMINAL =
            register("storage_terminal", StorageTerminalBlockEntity::new, VSBlocks.STORAGE_TERMINAL);

    /** OVERVIEW §4.6 — the four upgrade slots that decide what the planner may do. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArtisanBenchBlockEntity>> ARTISAN_BENCH =
            register("artisan_bench", ArtisanBenchBlockEntity::new, VSBlocks.ARTISAN_BENCH);

    /** OVERVIEW §4.5 — the terminal, with the crafting grid switched on. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CraftingTerminalBlockEntity>> CRAFTING_TERMINAL =
            register("crafting_terminal", CraftingTerminalBlockEntity::new, VSBlocks.CRAFTING_TERMINAL);

    /**
     * OVERVIEW §4.14 — a Salvage Bench's automation setup.
     *
     * <p>No inventory: the manual queue lives on the open menu and holds nothing, so there is no state here
     * except the four answers on the Automation tab. Not a ticker either — with automation off the block is not
     * even in the level's node set (see {@code SalvageBenchBlockEntity}).
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SalvageBenchBlockEntity>> SALVAGE_BENCH =
            register("salvage_bench", SalvageBenchBlockEntity::new, VSBlocks.SALVAGE_BENCH);

    /** OVERVIEW §4.13 — the rack's 54 slots. State, not a ticker, like everything else here. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArmoryRackBlockEntity>> ARMORY_RACK =
            register("armory_rack", ArmoryRackBlockEntity::new, VSBlocks.ARMORY_RACK);

    /**
     * OVERVIEW §4.9 — the one docked container item and the stock list that fills it.
     *
     * <p>State, not a ticker: stocking happens on a right-click, so a level full of docks does no work at all
     * until somebody walks up to one.
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BackpackDockBlockEntity>> BACKPACK_DOCK =
            register("backpack_dock", BackpackDockBlockEntity::new, VSBlocks.BACKPACK_DOCK);

    /** OVERVIEW §4.8 — the item a monitor watches and the number it last read. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StorageMonitorBlockEntity>> STORAGE_MONITOR =
            register("storage_monitor", StorageMonitorBlockEntity::new, VSBlocks.STORAGE_MONITOR);

    /**
     * OVERVIEW §4.7 — the filter, redstone mode and round-robin cursor of an automation node.
     *
     * <p><b>One type for all three node blocks.</b> They differ by role, and the role is a field on the block
     * rather than a separate registry entry, so a single block entity type is valid for all three — which is
     * also what lets a Config Card written at an Import Node be read at an Export Node.
     *
     * <p>The one entry in this class whose contents are acted on without a player present, and still not a
     * ticker: the level's per-tick pass drives it (see {@code NetworkGraphData#tickNodes}).
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AutomationNodeBlockEntity>> AUTOMATION_NODE =
            BLOCK_ENTITIES.register("automation_node", () -> new BlockEntityType<>(
                    (pos, state) -> new AutomationNodeBlockEntity(
                            pos,
                            state,
                            state.getBlock() instanceof vstorage.block.AutomationNodeBlock node
                                    ? node.role()
                                    : NodeRole.IMPORT),
                    VSBlocks.IMPORT_NODE.get(),
                    VSBlocks.EXPORT_NODE.get(),
                    VSBlocks.STOCK_NODE.get(),
                    // §4.16 — the three cable forms are the same block class with a thinner shape, so they need
                    // the same block entity. Listing them here is not optional and it is not cosmetic: a type
                    // that does not claim a block returns null from create, so an Import Cable would have no
                    // settings, no filter and nothing to save. Six blocks on one type rather than two types,
                    // because a Config Card written at a node has to be readable at its cable.
                    VSBlocks.IMPORT_CABLE.get(),
                    VSBlocks.EXPORT_CABLE.get(),
                    VSBlocks.STOCK_CABLE.get()));

    private VSBlockEntities() {}

    public static <T extends BlockEntity> DeferredHolder<BlockEntityType<?>, BlockEntityType<T>> register(
            String name, BlockEntityType.BlockEntitySupplier<T> factory, Supplier<? extends Block> block) {
        return BLOCK_ENTITIES.register(name, () -> new BlockEntityType<>(factory, block.get()));
    }
}
