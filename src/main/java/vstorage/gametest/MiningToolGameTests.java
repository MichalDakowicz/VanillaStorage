package vstorage.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import vstorage.registry.VSBlocks;

/** Verify loaded mining tags through actual vanilla tools, including the old wood-era exceptions (§8). */
final class MiningToolGameTests {
    private MiningToolGameTests() {}

    static void run(GameTestHelper helper) {
        var pickaxe = new ItemStack(Items.WOODEN_PICKAXE);
        var axe = new ItemStack(Items.WOODEN_AXE);
        for (var entry : VSBlocks.BLOCKS.getEntries()) {
            var state = entry.get().defaultBlockState();
            if (!state.is(BlockTags.MINEABLE_WITH_PICKAXE) || state.is(BlockTags.MINEABLE_WITH_AXE)
                    || pickaxe.getDestroySpeed(state) <= axe.getDestroySpeed(state)
                    || !pickaxe.isCorrectToolForDrops(state)) {
                helper.fail("block does not use an entry-level pickaxe as its mining tool: " + entry.getId()); return;
            }
        }
        helper.succeed();
    }
}
