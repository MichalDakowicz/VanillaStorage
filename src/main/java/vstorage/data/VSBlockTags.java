package vstorage.data;

import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.TagAppender;
import net.minecraft.resources.Identifier;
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
    /**
     * The materials Sophisticated Storage ships a limited barrel in (§9.2).
     *
     * <p>Written out rather than derived, because there is nothing to derive it from: the blocks belong to a mod
     * that may not be installed, so the only thing available at generation time is their names. A material this
     * list is missing costs a drawer its +20 and nothing else, and a material that does not exist costs nothing
     * at all — every entry is optional.
     */
    private static final String[] STORAGE_MATERIALS = {
        "oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "bamboo",
        "crimson", "warped"
    };

    /** A Sophisticated Storage block by name, unresolved, for an optional tag entry (API-NOTES §22). */
    private static ResourceKey<Block> storage(String name) {
        return ResourceKey.create(
                Registries.BLOCK, Identifier.fromNamespaceAndPath("sophisticatedstorage", name));
    }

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
                        key(VSBlocks.BASE_COAT_BLOCK.get()),
                        key(VSBlocks.BASE_COAT_SLAB.get()),
                        key(VSBlocks.BASE_COAT_STAIRS.get()),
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
                        key(VSBlocks.ECHO_ANCHOR.get()),
                        // §4.16 — every cable form, and this is not optional: they are all
                        // requiresCorrectToolForDrops like the blocks they are the thin form of, and a block
                        // that requires the correct tool while belonging to no mineable tag has no correct
                        // tool. That combination takes an age to break and drops nothing.
                        key(VSBlocks.CABLE.get()),
                        key(VSBlocks.LINK_CABLE.get()),
                        key(VSBlocks.TOOL_CABLE.get()),
                        key(VSBlocks.IMPORT_CABLE.get()),
                        key(VSBlocks.EXPORT_CABLE.get()),
                        key(VSBlocks.STOCK_CABLE.get()),
                        // §8 — copper is the shared housing material, including the access/storage blocks
                        // that used to retain wood-era axe tags. Keep their existing drop requirements.
                        key(VSBlocks.STORAGE_TERMINAL.get()),
                        key(VSBlocks.CRAFTING_TERMINAL.get()),
                        key(VSBlocks.ARMORY_RACK.get()),
                        key(VSBlocks.BACKPACK_DOCK.get()),
                        key(VSBlocks.STORAGE_MONITOR.get()));

        // Emit an empty contribution so regeneration removes every old axe entry without replacing vanilla's.
        this.tag(BlockTags.MINEABLE_WITH_AXE);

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

        // §5.5, §9.2 — the drawer tag, and the reason it is not empty any more.
        //
        // It used to ship empty, with a comment saying it "waits for Sophisticated Storage's limited barrels to
        // join it". They never would: Sophisticated has no reason to know our tag exists, so the wait was
        // indefinite and §5.5's headline row — limited barrel at +20/+20, "drawer-first out of the box" — simply
        // did not happen in a game with Sophisticated installed. A limited barrel sat at 0/0 like a chest, and
        // the whole zero-configuration promise of §5.1's top-up pass was carried by the top-up pass alone.
        //
        // Named optionally, so this is still one tag file in a game without Sophisticated rather than a load
        // error (see API-NOTES §22). Every wood family plus the metal tiers, because the limited barrel is one
        // block per material and a tag cannot say "all of these but by prefix".
        TagAppender<Block> drawers = this.tag(VSTags.Blocks.PRIORITY_DRAWER_LIKE);
        for (String material : STORAGE_MATERIALS) {
            drawers.addOptional(storage("limited_barrel_1_" + material));
            drawers.addOptional(storage("limited_barrel_2_" + material));
            drawers.addOptional(storage("limited_barrel_3_" + material));
            drawers.addOptional(storage("limited_barrel_4_" + material));
        }

        // §4.13, §5.5 — the rack ships pre-tuned at +25/+25, which is the whole of "zero configuration needed".
        this.tag(VSTags.Blocks.PRIORITY_RACK).add(key(VSBlocks.ARMORY_RACK.get()));

        // §5.5, §9.2 — the upgraded Sophisticated barrels and chests at +10/+10: high capacity, so routing
        // prefers them over a vanilla chest and under a drawer. Optional for the same reason as above. The
        // *vanilla-tier* Sophisticated barrel and chest are deliberately absent: they hold a chest's worth and
        // belong at the 0/0 baseline with the block they are a copy of.
        TagAppender<Block> bulk = this.tag(VSTags.Blocks.PRIORITY_BULK);
        for (String tier : new String[] {"iron", "gold", "diamond", "netherite"}) {
            bulk.addOptional(storage(tier + "_barrel"));
            bulk.addOptional(storage(tier + "_chest"));
            bulk.addOptional(storage(tier + "_shulker_box"));
        }

        // §4.9, §5.5 — mobile storage at −20/−20: a docked pack is drawn from like anything else and is never
        // where a deposit lands first.
        this.tag(VSTags.Blocks.PRIORITY_DOCK).add(key(VSBlocks.BACKPACK_DOCK.get()));

        // §5.5 — shulkers are an archive, not working storage: happy to be read, reluctant to be filled.
        this.tag(VSTags.Blocks.PRIORITY_ARCHIVE)
                .addTag(BlockTags.SHULKER_BOXES);

        // §4.10 — the Tool Link is open-ended by rule: anything with a menu can be linked, beacons included.
        // So this ships empty and exists purely as the seam for pack authors who want exceptions.
        this.tag(VSTags.Blocks.UNLINKABLE_STATIONS);

        // §4.10 — the one vanilla station that awards experience at its own block rather than at the player, so
        // the one that needs the Tool Link's bank. Checked against the decompiled sources rather than assumed:
        // GrindstoneMenu awards at Vec3.atCenterOf(pos), while FurnaceResultSlot hands its experience straight
        // to the player and both the anvil and the enchanting table spend levels rather than making them.
        this.tag(VSTags.Blocks.XP_STATIONS).add(key(net.minecraft.world.level.block.Blocks.GRINDSTONE));
    }
}
