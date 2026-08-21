package vstorage.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import vstorage.VanillaStorage;
import vstorage.salvage.UncraftRecipe;

/**
 * The mod's one datapack recipe type (OVERVIEW §4.15).
 *
 * <p>{@code vstorage:uncraft} is a recipe type on purpose rather than a bespoke JSON loader, and the reason is
 * the seam it buys: {@code /reload} works, {@code neoforge:conditions} works — so a chain naming a mod that is
 * not installed simply does not load — and deleting the data file deletes the behaviour, which §4.15 asks for
 * in as many words.
 *
 * <p>Nothing else in the mod registers a recipe type. Autocrafting reads vanilla's (§4.6): the planner's whole
 * argument is that it plans <em>the game's</em> recipes rather than a parallel set of its own.
 */
public final class VSRecipeTypes {
    public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES =
            DeferredRegister.create(Registries.RECIPE_TYPE, VanillaStorage.MOD_ID);

    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, VanillaStorage.MOD_ID);

    /** §4.15 — one step of an upgrade chain, backwards. */
    public static final DeferredHolder<RecipeType<?>, RecipeType<UncraftRecipe>> UNCRAFT =
            RECIPE_TYPES.register("uncraft", identifier -> RecipeType.simple(identifier));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<UncraftRecipe>> UNCRAFT_SERIALIZER =
            RECIPE_SERIALIZERS.register(
                    "uncraft",
                    () -> new RecipeSerializer<>(UncraftRecipe.MAP_CODEC, UncraftRecipe.STREAM_CODEC));

    private VSRecipeTypes() {}
}
