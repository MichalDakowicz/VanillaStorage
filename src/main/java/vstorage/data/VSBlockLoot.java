package vstorage.data;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.data.loot.BlockLootSubProvider;
import vstorage.registry.VSBlocks;

/**
 * Block loot.
 *
 * <p>Every block drops itself, which is the only sane answer for storage infrastructure: losing a hub to a
 * mis-swing would be a punishment with no lesson in it. The one thing worth spelling out is
 * that there is nothing left worth spelling out: the frame-material copy this used to need went with the
 * fifteen materials themselves (§8.2), so every block simply drops itself.
 */
public class VSBlockLoot extends BlockLootSubProvider {
    private static final List<Block> BLOCKS = List.of(
            VSBlocks.STORAGE_TRIM.get(),
            VSBlocks.BASE_COAT_BLOCK.get(),
            VSBlocks.BASE_COAT_STAIRS.get(),
            VSBlocks.STORAGE_LINK.get(),
            VSBlocks.NETWORK_HUB.get(),
            VSBlocks.STORAGE_TERMINAL.get(),
            VSBlocks.CRAFTING_TERMINAL.get(),
            // §4.6 — the bench drops itself and spills its upgrades on the floor (see ArtisanBenchBlock): a
            // loot table carrying them would make four crafted upgrades pocketable as one item.
            VSBlocks.ARTISAN_BENCH.get(),
            // §4.14 — the bench holds nothing at all: the salvage queue lives on the open menu and moves no
            // items until the button is pressed, so there is nothing here for a loot table to carry.
            VSBlocks.SALVAGE_BENCH.get(),
            // The rack drops itself and spills its gear on the floor (see ArmoryRackBlock): a loot table
            // carrying its 54 slots would make a chest of netherite pocketable as one item.
            VSBlocks.ARMORY_RACK.get(),
            // §4.9 — the dock drops itself and the docked pack drops beside it (see BackpackDockBlock): a dock
            // item carrying a full backpack would be a bag of holding.
            VSBlocks.BACKPACK_DOCK.get(),
            VSBlocks.STORAGE_MONITOR.get(),
            // §4.11 — the three wireless blocks hold nothing and configure nothing, so dropping themselves is
            // the whole table. The uplink drops itself whether or not its beacon is standing: the beacon is a
            // fact about the world, not a part of the block.
            // §4.10 — the Tool Link holds nothing either: what it adopted is derived from the world, so there
            // is nothing on the block for a drop to carry.
            VSBlocks.TOOL_LINK.get(),
            VSBlocks.RESONATOR.get(),
            VSBlocks.BEACON_UPLINK.get(),
            VSBlocks.ECHO_ANCHOR.get(),
            // §4.7 — the nodes hold no items of their own, so dropping themselves is the whole table. The
            // settings go with the block rather than with the item on purpose: a Config Card is how a setup
            // travels (§4.7), and a node item that silently carried one would make two ways to do it.
            VSBlocks.IMPORT_NODE.get(),
            VSBlocks.EXPORT_NODE.get(),
            VSBlocks.STOCK_NODE.get(),
            // §4.16 — a cable drops itself, cuts and all thrown away with the block. A cable item that carried
            // its cut faces would make "which of these six is the one I cut" a question about an item in a
            // hotbar, and the answer would be invisible there.
            VSBlocks.CABLE.get(),
            VSBlocks.LINK_CABLE.get(),
            VSBlocks.TOOL_CABLE.get(),
            VSBlocks.IMPORT_CABLE.get(),
            VSBlocks.EXPORT_CABLE.get(),
            VSBlocks.STOCK_CABLE.get());

    public VSBlockLoot(HolderLookup.Provider registries) {
        super(Set.of(), FeatureFlags.VANILLA_SET, registries);
    }

    @Override
    protected void generate() {
        BLOCKS.forEach(this::dropSelfKeepingVariant);
        this.add(VSBlocks.BASE_COAT_SLAB.get(), this.createSlabItemTable(VSBlocks.BASE_COAT_SLAB.get()));
    }

    private void dropSelfKeepingVariant(Block block) {
        this.add(
                block,
                LootTable.lootTable()
                        .withPool(this.applyExplosionCondition(
                                block,
                                LootPool.lootPool()
                                        .setRolls(ConstantValue.exactly(1.0F))
                                        .add(LootItem.lootTableItem(block)))));
    }

    @Override
    protected Iterable<Block> getKnownBlocks() {
        return Stream.concat(BLOCKS.stream(), Stream.of(VSBlocks.BASE_COAT_SLAB.get())).toList();
    }

    static Stream<Block> blocks() {
        return BLOCKS.stream();
    }
}
