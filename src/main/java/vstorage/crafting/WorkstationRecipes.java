package vstorage.crafting;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;
import vstorage.network.NetworkGraphData;
import vstorage.station.StationLinks;

/**
 * The recipe-driven stations promised by OVERVIEW §4.6, distinct from §4.10's open-ended remote menus.
 * A menu such as an anvil has no fixed-output recipe to plan. Cooking, stonecutting and smithing transforms
 * do; smithing trims are deliberately excluded because their result is the supplied armour, with components.
 * <b>Only adopted stations on the requesting network count.</b> A nearby unlinked furnace is no permission
 * to run a step, and an unloaded station is never a reason to load its chunk (§3.3).
 */
public final class WorkstationRecipes {
    private WorkstationRecipes() {}

    public static @Nullable Block blockFor(Recipe<?> recipe) {
        if (recipe.getType() == RecipeType.SMELTING) {
            return Blocks.FURNACE;
        }
        if (recipe.getType() == RecipeType.BLASTING) {
            return Blocks.BLAST_FURNACE;
        }
        if (recipe.getType() == RecipeType.SMOKING) {
            return Blocks.SMOKER;
        }
        if (recipe.getType() == RecipeType.STONECUTTING) {
            return Blocks.STONECUTTER;
        }
        if (recipe instanceof SmithingTransformRecipe) {
            return Blocks.SMITHING_TABLE;
        }
        return null;
    }

    public static Set<Block> availableOn(ServerLevel level, NetworkGraphData data, int network) {
        Set<Block> found = new HashSet<>();
        for (long packed : data.wiring().stationsIn(network)) {
            BlockPos station = StationLinks.stationOf(level, BlockPos.of(packed));
            if (station != null) {
                found.add(level.getBlockState(station).getBlock());
            }
        }
        return found;
    }
}
