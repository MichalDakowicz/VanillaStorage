package vstorage.compat.jei;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.menu.TerminalMenu;
import vstorage.crafting.IngredientAssignment;
import vstorage.crafting.RecipeGridLayout;
import vstorage.client.screen.AutocraftTarget;
import vstorage.network.payload.RecipeTransferPayload;

/**
 * JEI recipe transfer into the Crafting Terminal (OVERVIEW §4.5, §9.3).
 *
 * <p><b>The client picks the items; the server moves them.</b> JEI hands over an ingredient per recipe slot —
 * "any log", "any plank" — and something has to choose which log. Choosing here rather than on the server is
 * deliberate: this side already knows what the network holds (the terminal's synced list) and what the player
 * is carrying, and it is the side that just showed the player a specific item in the recipe. The chosen items
 * travel as a {@link RecipeTransferPayload} and are re-validated there, so the choice is a request rather than
 * an instruction.
 *
 * <p><b>The shape comes from the recipe, not from JEI's layout.</b> A {@link ShapedRecipe} knows its own width,
 * height and pattern; anything else is placed row-major, which is what a shapeless recipe means. Reading the
 * grid position out of JEI's drawn slots would have coupled us to how JEI happens to lay a category out.
 *
 * <p>With no materials for a slot, JEI is told <em>which</em> slot is short rather than "cannot transfer": a
 * transfer that fails should point at the ingredient you are missing, which is usually the only thing you
 * wanted to know.
 *
 * <p>In Craft mode the same button selects an autocrafting preview instead. That path needs only the recipe's
 * output and id; ingredients and sub-recipes are resolved by the server planner rather than this grid fill.
 */
public class CraftingTransferHandler implements IRecipeTransferHandler<TerminalMenu, RecipeHolder<CraftingRecipe>> {
    private final IRecipeTransferHandlerHelper helper;

    public CraftingTransferHandler(IRecipeTransferHandlerHelper helper) {
        this.helper = helper;
    }

    @Override
    public Class<? extends TerminalMenu> getContainerClass() {
        return TerminalMenu.class;
    }

    @Override
    public Optional<MenuType<TerminalMenu>> getMenuType() {
        // One menu type covers both terminals (§4.5), so the grid's presence is what decides, not the type.
        return Optional.empty();
    }

    @Override
    public IRecipeType<RecipeHolder<CraftingRecipe>> getRecipeType() {
        return RecipeTypes.CRAFTING;
    }

    @Override
    public @Nullable IRecipeTransferError transferRecipe(
            TerminalMenu menu,
            RecipeHolder<CraftingRecipe> recipe,
            IRecipeSlotsView recipeSlots,
            Player player,
            boolean maxTransfer,
            boolean doTransfer) {
        AutocraftTarget target = VSJeiPlugin.autocraftTarget(menu);
        if (target != null && target.autocraftActive()) {
            return this.transferAutocraft(target, recipe, recipeSlots, doTransfer);
        }
        if (!menu.hasCraftingGrid()) {
            return this.helper.createUserErrorWithTooltip(
                    Component.translatable("gui.vstorage.jei.needs_crafting_terminal"));
        }

        return this.transfer(menu.containerId, availability(menu, player), recipe, recipeSlots, maxTransfer, doTransfer);
    }

    /** Plans the selected output without claiming any inputs from the physical crafting grid. */
    public @Nullable IRecipeTransferError transferAutocraft(AutocraftTarget target,
            RecipeHolder<CraftingRecipe> recipe, IRecipeSlotsView recipeSlots, boolean doTransfer) {
        ItemStack output = recipeSlots.getSlotViews(RecipeIngredientRole.OUTPUT).stream()
                .map(IRecipeSlotView::getDisplayedItemStack).flatMap(Optional::stream)
                .filter(stack -> !stack.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
        if (output.isEmpty()) {
            return this.helper.createUserErrorWithTooltip(Component.translatable("gui.vstorage.jei.no_output"));
        }
        if (doTransfer) {
            target.requestAutocraft(ItemResource.of(output), recipe.id().identifier());
            return null;
        }
        return new IRecipeTransferError() {
            @Override public Type getType() { return Type.COSMETIC; }
            @Override public void getTooltip(ITooltipBuilder tooltip) {
                tooltip.add(Component.translatable("gui.vstorage.jei.autocraft"));
            }
        };
    }

    /** Shared recipe placement for both terminal hosts; the host supplies its authenticated material view. */
    public @Nullable IRecipeTransferError transfer(int containerId, Object2IntMap<ItemResource> budget,
            RecipeHolder<CraftingRecipe> recipe, IRecipeSlotsView recipeSlots, boolean maxTransfer, boolean doTransfer) {
        CraftingRecipe value = recipe.value();
        PlacementInfo placement = value.placementInfo();
        if (placement.isImpossibleToPlace()) {
            return this.helper.createUserErrorWithTooltip(
                    Component.translatable("gui.vstorage.jei.not_placeable"));
        }

        // What the player and the network can supply between them, spent down as slots claim from it, so a
        // recipe needing three iron ingots is refused when only two exist rather than three times over.
        List<ItemResource> chosen = new ArrayList<>(RecipeTransferPayload.SLOT_COUNT);
        for (int slot = 0; slot < RecipeTransferPayload.SLOT_COUNT; slot++) {
            chosen.add(ItemResource.EMPTY);
        }

        List<IRecipeSlotView> inputViews = recipeSlots.getSlotViews(RecipeIngredientRole.INPUT);
        List<Missing> missing = new ArrayList<>();
        // Counts every non-empty recipe slot, supplied or not: a compact JEI slot list has a view for the
        // ingredient we could not find too, so skipping it here would shift every later index by one.
        int ordinal = 0;

        int width = value instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
        int displayWidth = value instanceof ShapedRecipe shaped ? shaped.getWidth() : 0;
        int displayHeight = value instanceof ShapedRecipe shaped ? shaped.getHeight() : 0;
        var slotsToIngredient = placement.slotsToIngredientIndex();
        List<Ingredient> ingredients = placement.ingredients();
        List<Integer> recipeIndexes = new ArrayList<>();
        List<List<ItemResource>> alternatives = new ArrayList<>();

        for (int index = 0; index < slotsToIngredient.size(); index++) {
            int ingredientIndex = slotsToIngredient.getInt(index);
            if (ingredientIndex == PlacementInfo.EMPTY_SLOT) {
                continue;
            }

            int gridSlot = RecipeGridLayout.terminalSlot(index, width);
            if (gridSlot < 0) {
                return this.helper.createUserErrorWithTooltip(
                        Component.translatable("gui.vstorage.jei.not_placeable"));
            }

            Ingredient ingredient = ingredients.get(ingredientIndex);
            recipeIndexes.add(index);
            alternatives.add(budget.object2IntEntrySet().stream()
                    .filter(entry -> entry.getIntValue() > 0 && ingredient.test(entry.getKey().toStack(1)))
                    .map(Object2IntMap.Entry::getKey).toList());
        }

        List<ItemResource> assigned = IngredientAssignment.choose(alternatives, budget);
        for (int index : recipeIndexes) {
            int gridSlot = RecipeGridLayout.terminalSlot(index, width);
            ItemResource picked = assigned.get(ordinal);
            if (picked == null) {
                // JEI centres narrow patterns and packs 3-4 shapeless ingredients into a 2×2. Reusing the
                // terminal's row-major index circled an empty top-right cell for the third ingredient.
                missing.add(new Missing(RecipeGridLayout.displaySlot(
                        index, displayWidth, displayHeight, slotsToIngredient.size()), ordinal));
            } else {
                chosen.set(gridSlot, picked);
            }
            ordinal++;
        }

        if (!missing.isEmpty()) {
            return this.helper.createUserErrorForMissingSlots(
                    Component.translatable("gui.vstorage.jei.missing_items"), viewsFor(inputViews, missing));
        }

        if (doTransfer) {
            ClientPacketDistributor.sendToServer(
                    new RecipeTransferPayload(containerId, chosen, maxTransfer, recipe.id().identifier().toString()));
        }
        return null;
    }

    /**
     * Everything the player could craft from right now: their own inventory plus what the terminal last heard
     * the network holds.
     *
     * <p>Counted rather than merely tested, because a slot claiming an item has to make it unavailable to the
     * next slot. Keep each resource's components: an ingredient may accept a renamed log, but the server must
     * ask for that actual log rather than a default-component copy that the inventory does not contain.
     */
    private static Object2IntMap<ItemResource> availability(TerminalMenu menu, Player player) {
        Object2IntMap<ItemResource> counts = new Object2IntLinkedOpenHashMap<>();
        // Existing inputs are real stock too. Using the menu's pickup gates also excludes the held wireless
        // terminal and armour the player cannot remove, matching the server transfer's material sources.
        for (var slot : menu.slots) {
            if (!menu.isCraftInputSlot(slot.index)) continue;
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty()) {
                add(counts, ItemResource.of(stack), stack.getCount());
            }
        }
        for (var slot : menu.slots) {
            if (!(slot.container instanceof Inventory) || !slot.mayPickup(player)) continue;
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty()) add(counts, ItemResource.of(stack), stack.getCount());
        }
        for (var entry : menu.entries()) {
            long available = entry.count() - entry.offline();
            if (available > 0) {
                add(counts, entry.resource(), available);
            }
        }
        return counts;
    }

    public static void add(Object2IntMap<ItemResource> budget, ItemResource resource, long count) {
        budget.put(resource, (int) Math.min(Integer.MAX_VALUE, count + budget.getInt(resource)));
    }

    /**
     * One slot we could not supply, addressed both ways.
     *
     * @param gridSlot the cell in the drawn 3×3, 0..8
     * @param ordinal  how many non-empty recipe slots came before it
     */
    private record Missing(int gridSlot, int ordinal) {}

    /**
     * The drawn slots for the ingredients we could not supply, so JEI can circle them in red.
     *
     * <p>A JEI crafting category with nine input views includes its empty cells. Its display cell is not
     * necessarily the terminal cell: narrow patterns are centred and small shapeless recipes use a 2×2.
     * Compact categories instead address only the non-empty ingredients, by ordinal.
     *
     * <p>An out-of-range index is dropped rather than clamped: a red circle round the wrong ingredient is worse
     * than one round the whole recipe, which is what the fallback below gives.
     */
    private static List<IRecipeSlotView> viewsFor(List<IRecipeSlotView> inputViews, List<Missing> missing) {
        boolean fullGrid = inputViews.size() >= RecipeTransferPayload.SLOT_COUNT;
        List<IRecipeSlotView> views = new ArrayList<>(missing.size());
        for (Missing entry : missing) {
            int index = fullGrid ? entry.gridSlot() : entry.ordinal();
            if (index >= 0 && index < inputViews.size()) {
                views.add(inputViews.get(index));
            }
        }
        // Never empty: JEI draws nothing at all for an empty collection, and "nothing happened" is the one
        // answer a failed transfer must not give.
        return views.isEmpty() ? inputViews : views;
    }
}
