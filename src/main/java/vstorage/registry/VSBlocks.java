package vstorage.registry;

import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import vstorage.VanillaStorage;
import vstorage.automation.NodeRole;
import vstorage.block.ArmoryRackBlock;
import vstorage.block.AutomationCableBlock;
import vstorage.block.LinkCableBlock;
import vstorage.block.StorageCableBlock;
import vstorage.block.ToolCableBlock;
import vstorage.block.BackpackDockBlock;
import vstorage.block.AutomationNodeBlock;
import vstorage.block.ArtisanBenchBlock;
import vstorage.block.CraftingTerminalBlock;
import vstorage.block.NetworkHubBlock;
import vstorage.block.BeaconUplinkBlock;
import vstorage.block.EchoAnchorBlock;
import vstorage.block.ResonatorBlock;
import vstorage.block.SalvageBenchBlock;
import vstorage.block.StorageMonitorBlock;
import vstorage.block.StorageLinkBlock;
import vstorage.block.StorageTerminalBlock;
import vstorage.block.StorageTrimBlock;
import vstorage.block.ToolLinkBlock;

/**
 * Block registry.
 *
 * <p>None of this mod's network-carrying blocks tick (OVERVIEW §10): connectivity is read off
 * blockstates and cached in per-level saved data, so a block only ever needs a block entity when it
 * holds state of its own — contents, settings, a facade donor.
 */
public final class VSBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(VanillaStorage.MOD_ID);

    /**
     * OVERVIEW §3.2 — the wiring. Cheap on purpose: trims are the block you place hundreds of, so they are
     * copper-tier to craft and, more importantly, a plain full block to compute.
     */
    public static final DeferredBlock<StorageTrimBlock> STORAGE_TRIM = registerWithItem(
            "storage_trim",
            StorageTrimBlock::new,
            properties -> properties
                    .mapColor(MapColor.TERRACOTTA_LIGHT_GRAY)
                    .strength(2.5F)
                    .sound(SoundType.COPPER)
                    .requiresCorrectToolForDrops());

    /** Decorative forms of the shared base material. They carry no network state or dye property. */
    public static final DeferredBlock<Block> BASE_COAT_BLOCK = registerWithItem(
            "base_coat_block", Block::new,
            properties -> properties.mapColor(MapColor.COLOR_ORANGE).strength(2.5F)
                    .sound(SoundType.COPPER).requiresCorrectToolForDrops());

    public static final DeferredBlock<SlabBlock> BASE_COAT_SLAB = registerWithItem(
            "base_coat_slab", SlabBlock::new,
            properties -> properties.mapColor(MapColor.COLOR_ORANGE).strength(2.5F)
                    .sound(SoundType.COPPER).requiresCorrectToolForDrops());

    public static final DeferredBlock<StairBlock> BASE_COAT_STAIRS = registerWithItem(
            "base_coat_stairs", properties -> new StairBlock(BASE_COAT_BLOCK.get().defaultBlockState(), properties),
            properties -> properties.mapColor(MapColor.COLOR_ORANGE).strength(2.5F)
                    .sound(SoundType.COPPER).requiresCorrectToolForDrops());

    /** OVERVIEW §4.2 — one per cluster; adopts the whole touching mass it is placed against. */
    public static final DeferredBlock<StorageLinkBlock> STORAGE_LINK = registerWithItem(
            "storage_link",
            StorageLinkBlock::new,
            properties -> properties
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(3.0F)
                    .sound(SoundType.COPPER)
                    .requiresCorrectToolForDrops());

    /** OVERVIEW §4.1 — the anchor, and the only configuration surface. Exactly one per network. */
    public static final DeferredBlock<NetworkHubBlock> NETWORK_HUB = registerWithItem(
            "network_hub",
            NetworkHubBlock::new,
            properties -> properties
                    .mapColor(MapColor.METAL)
                    .strength(3.5F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops());

    /** OVERVIEW §4.4 — the block you actually use the network from. */
    public static final DeferredBlock<StorageTerminalBlock> STORAGE_TERMINAL = registerWithItem(
            "storage_terminal",
            StorageTerminalBlock::new,
            properties -> properties
                    .mapColor(MapColor.WOOD)
                    .strength(2.5F)
                    .sound(SoundType.WOOD));

    /**
     * OVERVIEW §4.5 — the terminal with a 3x3 under it. Same wood family as the terminal, because it is one:
     * the recipe is a terminal plus a crafting table (§12), and the two should sit side by side in a wall.
     */
    public static final DeferredBlock<CraftingTerminalBlock> CRAFTING_TERMINAL = registerWithItem(
            "crafting_terminal",
            CraftingTerminalBlock::new,
            properties -> properties
                    .mapColor(MapColor.WOOD)
                    .strength(2.5F)
                    .sound(SoundType.WOOD));

    /**
     * OVERVIEW §4.6 — the block that lets a network craft, and the four slots that decide how cleverly.
     *
     * <p>Metal and heavier than the terminal beside it: this is the block a base is built around once, not one
     * you place a dozen of, and it should look like the expensive one.
     */
    public static final DeferredBlock<ArtisanBenchBlock> ARTISAN_BENCH = registerWithItem(
            "artisan_bench",
            ArtisanBenchBlock::new,
            properties -> properties
                    .mapColor(MapColor.METAL)
                    .strength(3.5F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops());

    /**
     * OVERVIEW §4.14 — get something back from worn-out gear, deliberately lossy.
     *
     * <p>Stone rather than metal, and heavy: §12 prices it as an iron block plus a grindstone, and it should read
     * as the workshop block it is rather than as more network hardware. It is the one block in the mod a server
     * can switch off entirely ({@code salvageBench.enabled}), which is also why it looks like something you could
     * choose not to build.
     */
    public static final DeferredBlock<SalvageBenchBlock> SALVAGE_BENCH = registerWithItem(
            "salvage_bench",
            SalvageBenchBlock::new,
            properties -> properties
                    .mapColor(MapColor.STONE)
                    .strength(3.5F)
                    .sound(SoundType.STONE)
                    .requiresCorrectToolForDrops());

    /**
     * OVERVIEW §4.11 — local wireless range, 32 blocks of it.
     *
     * <p>No block entity, no ticker, no screen: its whole behaviour is being on the network at a position, which
     * the graph already records. Amethyst-coloured, because the recipe is an amethyst block and the block should
     * say what it is from across a room.
     */
    public static final DeferredBlock<ResonatorBlock> RESONATOR = registerWithItem(
            "resonator",
            ResonatorBlock::new,
            properties -> properties
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(3.0F)
                    .sound(SoundType.AMETHYST)
                    .requiresCorrectToolForDrops());

    /**
     * OVERVIEW §4.11 — whole-dimension range, for as long as its beacon stands.
     *
     * <p>Diamond-coloured rather than amethyst: it is the tier above the Resonator, it costs a diamond block,
     * and two wireless blocks that looked alike would be the pair most worth telling apart at a glance — one of
     * them works anywhere and the other has a radius.
     */
    public static final DeferredBlock<BeaconUplinkBlock> BEACON_UPLINK = registerWithItem(
            "beacon_uplink",
            BeaconUplinkBlock::new,
            properties -> properties
                    .mapColor(MapColor.DIAMOND)
                    .strength(3.0F)
                    .sound(SoundType.AMETHYST)
                    .requiresCorrectToolForDrops());

    /** OVERVIEW §4.11 — echo shards, so the block that crosses dimensions is made of the deep dark. */
    public static final DeferredBlock<EchoAnchorBlock> ECHO_ANCHOR = registerWithItem(
            "echo_anchor",
            EchoAnchorBlock::new,
            properties -> properties
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(3.0F)
                    .sound(SoundType.AMETHYST)
                    .requiresCorrectToolForDrops());

    /**
     * OVERVIEW §4.10 — one adjacent workstation, opened from any terminal on the network.
     *
     * <p>Iron-coloured, because that is what it costs and because it should read as a tool rather than as
     * wireless kit: the three wireless blocks are the amethyst family, and a Tool Link is not one of them. No
     * block entity — what it has adopted is derived from the world (see {@code StationLinks}).
     */
    public static final DeferredBlock<ToolLinkBlock> TOOL_LINK = registerWithItem(
            "tool_link",
            ToolLinkBlock::new,
            properties -> properties
                    .mapColor(MapColor.METAL)
                    .strength(3.0F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops());

    /** OVERVIEW §4.8 — one item's count, on a wall. Thin, so a row of them reads as a label board. */
    public static final DeferredBlock<StorageMonitorBlock> STORAGE_MONITOR = registerWithItem(
            "storage_monitor",
            StorageMonitorBlock::new,
            properties -> properties
                    .mapColor(MapColor.WOOD)
                    .strength(1.5F)
                    .sound(SoundType.WOOD)
                    .noOcclusion());

    /**
     * OVERVIEW §4.13 — dense storage for the non-stackables. Wood rather than metal: it is furniture for a
     * gear room, and it should read as part of the same family as the terminal beside it.
     */
    public static final DeferredBlock<ArmoryRackBlock> ARMORY_RACK = registerWithItem(
            "armory_rack",
            ArmoryRackBlock::new,
            properties -> properties
                    .mapColor(MapColor.WOOD)
                    .strength(2.5F)
                    .sound(SoundType.WOOD));

    /**
     * OVERVIEW §4.9 — one container item, on the network. Wood like the rack beside it: it is furniture for a
     * kit room, and it holds somebody's backpack rather than being network hardware.
     */
    public static final DeferredBlock<BackpackDockBlock> BACKPACK_DOCK = registerWithItem(
            "backpack_dock",
            BackpackDockBlock::new,
            properties -> properties
                    .mapColor(MapColor.WOOD)
                    .strength(2.5F)
                    .sound(SoundType.WOOD)
                    // A bracket rather than a cube since round 4 (docs/TEXTURES.md §4.1), so it may not tell the
                    // light engine it fills its block.
                    .noOcclusion());

    /**
     * OVERVIEW §4.7 — the three automation nodes.
     *
     * <p>Metal rather than wood, and stronger than a trim: these are the only blocks in the mod that move items
     * on their own, and they should read as machinery in a wall of storage rather than as more wiring. One
     * block class covers all three; the role is the constructor argument (see {@link AutomationNodeBlock}).
     */
    public static final DeferredBlock<AutomationNodeBlock> IMPORT_NODE = node(NodeRole.IMPORT);

    public static final DeferredBlock<AutomationNodeBlock> EXPORT_NODE = node(NodeRole.EXPORT);

    public static final DeferredBlock<AutomationNodeBlock> STOCK_NODE = node(NodeRole.STOCK);

    // ---------------------------------------------------------------- §4.16 cables

    /**
     * OVERVIEW §4.16 — the slim forms.
     *
     * <p><b>Every functional linking or IO block has one, and nothing else does.</b> Not the hub, not either
     * terminal, not the benches, the rack, the monitor or the wireless blocks: those are things you stand at or
     * look at, and a cable is something a run passes through. That list is the user's own, from round 4.
     *
     * <p>Each is registered with the <em>same properties</em> as the block it is the thin form of, save for
     * {@code noOcclusion} — a six-pixel core is not a full cube, so it may not tell the light engine it is one.
     * Same strength, same sound, same tool: §4.16 says "same wiring, no new logic", and a cable that took twice
     * as long to break would be new logic nobody asked for.
     */
    public static final DeferredBlock<StorageCableBlock> CABLE = registerWithItem(
            "cable",
            StorageCableBlock::new,
            properties -> properties
                    .mapColor(MapColor.TERRACOTTA_LIGHT_GRAY)
                    .strength(2.5F)
                    .sound(SoundType.COPPER)
                    .requiresCorrectToolForDrops()
                    .noOcclusion());

    public static final DeferredBlock<LinkCableBlock> LINK_CABLE = registerWithItem(
            "link_cable",
            LinkCableBlock::new,
            properties -> properties
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(3.0F)
                    .sound(SoundType.COPPER)
                    .requiresCorrectToolForDrops()
                    .noOcclusion());

    public static final DeferredBlock<ToolCableBlock> TOOL_CABLE = registerWithItem(
            "tool_cable",
            ToolCableBlock::new,
            properties -> properties
                    .mapColor(MapColor.METAL)
                    .strength(3.0F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion());

    public static final DeferredBlock<AutomationCableBlock> IMPORT_CABLE = cable(NodeRole.IMPORT);

    public static final DeferredBlock<AutomationCableBlock> EXPORT_CABLE = cable(NodeRole.EXPORT);

    public static final DeferredBlock<AutomationCableBlock> STOCK_CABLE = cable(NodeRole.STOCK);

    /** Every cable form, for the generators that would otherwise each keep their own list of six. */
    public static java.util.List<DeferredBlock<? extends Block>> cables() {
        return java.util.List.of(CABLE, LINK_CABLE, TOOL_CABLE, IMPORT_CABLE, EXPORT_CABLE, STOCK_CABLE);
    }

    private VSBlocks() {}

    private static DeferredBlock<AutomationCableBlock> cable(NodeRole role) {
        return registerWithItem(
                role.cableName(),
                properties -> new AutomationCableBlock(role, properties),
                properties -> properties
                        .mapColor(MapColor.METAL)
                        .strength(3.0F)
                        .sound(SoundType.COPPER)
                        .requiresCorrectToolForDrops()
                        .noOcclusion());
    }

    private static DeferredBlock<AutomationNodeBlock> node(NodeRole role) {
        return registerWithItem(
                role.blockName(),
                properties -> new AutomationNodeBlock(role, properties),
                properties -> properties
                        .mapColor(MapColor.METAL)
                        .strength(3.0F)
                        .sound(SoundType.COPPER)
                        .requiresCorrectToolForDrops());
    }

    /**
     * Registers a block together with its {@link net.minecraft.world.item.BlockItem}, so the two can
     * never drift apart in name or existence.
     */
    public static <B extends Block> DeferredBlock<B> registerWithItem(
            String name,
            Function<BlockBehaviour.Properties, ? extends B> factory,
            UnaryOperator<BlockBehaviour.Properties> properties) {
        DeferredBlock<B> block = BLOCKS.registerBlock(name, factory, properties);
        VSItems.ITEMS.registerSimpleBlockItem(name, block);
        return block;
    }
}
