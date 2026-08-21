package vstorage.data;

import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.data.BlockTagsProvider;
import vstorage.VanillaStorage;
import vstorage.registry.VSBlocks;
import vstorage.registry.VSTags;

/**
 * Block tags.
 *
 * <p>{@link VSTags.Blocks#CLUSTER_MEMBERS} ships generously on purpose. The rule in code is "anything exposing
 * an item handler, unless blacklisted" (OVERVIEW §4.2), so modded containers work with no compatibility patch;
 * this tag exists for the blocks that should cluster but do <em>not</em> advertise a handler, and as the place a
 * pack author looks first. Nothing here is a whitelist — removing an entry does not un-cluster a chest.
 *
 * <p>The priority tags are the whole of "ships pre-tuned" (§5.5): a third-party drawer gets drawer-first
 * behaviour by joining {@link VSTags.Blocks#PRIORITY_DRAWER_LIKE}, with no code change on either side.
 */
public class VSBlockTags extends BlockTagsProvider {
    public VSBlockTags(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries, VanillaStorage.MOD_ID);
    }

    /** 26.2's tag appenders take registry keys rather than the objects themselves. */
    private static ResourceKey<Block> key(Block block) {
        return block.builtInRegistryHolder().key();
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        // Mining tags are not decoration: trim, link and hub are `requiresCorrectToolForDrops`, and a block
        // that requires the correct tool while belonging to no `mineable/*` tag has no correct tool. They took
        // a very long time to break and dropped nothing, while explosions — which skip the tool check — dropped
        // them fine, which is what that combination looks like from inside the game.
        this.tag(BlockTags.MINEABLE_WITH_PICKAXE)
                .add(
                        key(VSBlocks.STORAGE_TRIM.get()),
                        key(VSBlocks.STORAGE_LINK.get()),
                        key(VSBlocks.NETWORK_HUB.get()),
                        key(VSBlocks.IMPORT_NODE.get()),
                        key(VSBlocks.EXPORT_NODE.get()),
                        key(VSBlocks.STOCK_NODE.get()),
                        key(VSBlocks.ARTISAN_BENCH.get()),
                        key(VSBlocks.SALVAGE_BENCH.get()),
                        // §4.11 — amethyst-and-copper blocks, and every one of them is
                        // requiresCorrectToolForDrops: a block in no mineable tag has no correct tool, takes an
                        // age to break and drops nothing. That combination is what this list exists to prevent.
                        key(VSBlocks.TOOL_LINK.get()),
                        key(VSBlocks.RESONATOR.get()),
                        key(VSBlocks.BEACON_UPLINK.get()),
                        key(VSBlocks.ECHO_ANCHOR.get()));

        // The terminal and the rack are wooden frames and always were mineable by hand; the axe is simply the
        // fast way.
        this.tag(BlockTags.MINEABLE_WITH_AXE)
                .add(
                        key(VSBlocks.STORAGE_TERMINAL.get()),
                        key(VSBlocks.CRAFTING_TERMINAL.get()),
                        key(VSBlocks.ARMORY_RACK.get()),
                        key(VSBlocks.BACKPACK_DOCK.get()));

        // No `needs_*_tool` tag on any of them: the tier gate exists to pace progression through ore, and
        // these are crafted from materials you already had. Any pickaxe is the correct tool.

        this.tag(VSTags.Blocks.CLUSTER_MEMBERS)
                .addTag(BlockTags.SHULKER_BOXES)
                .add(
                        key(Blocks.CHEST),
                        key(Blocks.TRAPPED_CHEST),
                        key(Blocks.BARREL),
                        key(Blocks.HOPPER),
                        key(Blocks.DISPENSER),
                        key(Blocks.DROPPER),
                        key(VSBlocks.ARMORY_RACK.get()),
                        // §4.9 — listed even though an empty dock exposes no handler, so taking your pack out
                        // does not cut the chest wall it stands in half. It contributes no slots while empty;
                        // that is not the same as being a wall.
                        key(VSBlocks.BACKPACK_DOCK.get()));

        // OVERVIEW §4.2 — an absolute refusal, whatever else is true. An ender chest is per-player storage
        // whose contents follow the player, so aggregating it into a shared network would be a lie about where
        // the items are. Deliberately short: the code rule is already permissive, and everything debatable
        // (a crafter's recipe grid, a furnace's fuel slot) is better handled by the read-only default than by
        // refusing outright.
        this.tag(VSTags.Blocks.BLACKLISTED_CONTAINERS)
                .add(key(Blocks.ENDER_CHEST));

        // §5.5 — vanilla ships no drawers, so this one is empty by design and waits for Sophisticated Storage's
        // limited barrels or any other mod's drawers to join it.
        this.tag(VSTags.Blocks.PRIORITY_DRAWER_LIKE);

        // §4.13, §5.5 — the rack ships pre-tuned at +25/+25, which is the whole of "zero configuration needed".
        this.tag(VSTags.Blocks.PRIORITY_RACK).add(key(VSBlocks.ARMORY_RACK.get()));

        this.tag(VSTags.Blocks.PRIORITY_BULK);

        // §4.9, §5.5 — mobile storage at −20/−20: a docked pack is drawn from like anything else and is never
        // where a deposit lands first.
        this.tag(VSTags.Blocks.PRIORITY_DOCK).add(key(VSBlocks.BACKPACK_DOCK.get()));

        // §5.5 — shulkers are an archive, not working storage: happy to be read, reluctant to be filled.
        this.tag(VSTags.Blocks.PRIORITY_ARCHIVE)
                .addTag(BlockTags.SHULKER_BOXES);

        // §4.10 — the Tool Link is open-ended by rule: anything with a menu can be linked, beacons included.
        // So this ships empty and exists purely as the seam for pack authors who want exceptions.
        this.tag(VSTags.Blocks.UNLINKABLE_STATIONS);
    }
}
