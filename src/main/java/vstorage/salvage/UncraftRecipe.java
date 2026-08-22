package vstorage.salvage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import vstorage.registry.VSRecipeTypes;

/**
 * One step of an upgrade chain, backwards (OVERVIEW §4.15).
 *
 * <p>§4.15 asks for a {@code vstorage:uncraft} datapack recipe type — {@code {input, output, returns[],
 * efficiency?}} — and this is it, plus one field the prose implies without naming: {@code tier_material}, the
 * part that comes back <b>in full</b>. That split is the whole feature. A netherite backpack steps down to a
 * diamond backpack and hands back its netherite ingot whole, because vanilla cannot recover a tier material and
 * scaling it would read as a punishment; the diamond-tier materials underneath are lossy like everything else,
 * which is what keeps upgrade-then-downgrade from paying.
 *
 * <p><b>Why a real recipe type rather than a bespoke JSON loader.</b> Three things come free and all three
 * matter: {@code /reload} works, {@code neoforge:conditions} works — which is how a chain for a mod that is not
 * installed simply does not load rather than logging an error every start — and a pack author deleting the file
 * deletes the behaviour, which §4.15 asks for explicitly.
 *
 * <p>It is not placeable and produces no recipe book display. There is no grid this happens in: the Salvage
 * screen is the only place it is reachable from, and a recipe book entry for it would be an entry the player
 * could not act on.
 *
 * <p><b>{@code blocked_by} is §4.15's hard rule, expressed as data.</b> §4.15 says contents and installed
 * upgrades are never destroyed, and refuses an item carrying either. Contents are answerable generically —
 * vanilla has {@code minecraft:container} and {@code minecraft:bundle_contents} and every container item uses
 * one of them — but <em>upgrades</em> are not: a Sophisticated backpack keeps its installed upgrades in a
 * component of Sophisticated's own, reachable only through Sophisticated's wrapper API, and naming that type in
 * our code would put a Sophisticated class on the classpath of a mod that must work without it. So the chain
 * says which components must be absent, the same way it already says what the chain returns. A pack author
 * adding a chain for modded gear names that gear's own components, and nothing here has to know about them.
 *
 * @param input         what may be stepped down. An {@link Ingredient}, so a chain may name a tag
 * @param result        what it becomes, or empty for a base-tier teardown where the item is simply consumed
 * @param tierMaterials returned in full, whatever the durability
 * @param returns       returned scaled by durability and efficiency, like an ordinary salvage
 * @param blockedBy     data components that must be absent, or the step is refused (§4.15)
 * @param efficiency    a per-chain override of {@code salvageBench.efficiency}, still clamped below 1.0
 */
public record UncraftRecipe(
        Ingredient input,
        Optional<ItemStackTemplate> result,
        List<ItemStackTemplate> tierMaterials,
        List<ItemStackTemplate> returns,
        List<Identifier> blockedBy,
        Optional<Double> efficiency)
        implements Recipe<SingleRecipeInput> {

    public static final MapCodec<UncraftRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Ingredient.CODEC.fieldOf("input").forGetter(UncraftRecipe::input),
                    ItemStackTemplate.CODEC.optionalFieldOf("output").forGetter(UncraftRecipe::result),
                    ItemStackTemplate.CODEC
                            .listOf()
                            .optionalFieldOf("tier_material", List.of())
                            .forGetter(UncraftRecipe::tierMaterials),
                    ItemStackTemplate.CODEC
                            .listOf()
                            .optionalFieldOf("returns", List.of())
                            .forGetter(UncraftRecipe::returns),
                    Identifier.CODEC
                            .listOf()
                            .optionalFieldOf("blocked_by", List.of())
                            .forGetter(UncraftRecipe::blockedBy),
                    Codec.DOUBLE.optionalFieldOf("efficiency").forGetter(UncraftRecipe::efficiency))
            .apply(instance, UncraftRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, UncraftRecipe> STREAM_CODEC = StreamCodec.composite(
            Ingredient.CONTENTS_STREAM_CODEC,
            UncraftRecipe::input,
            ByteBufCodecs.optional(ItemStackTemplate.STREAM_CODEC),
            UncraftRecipe::result,
            ItemStackTemplate.STREAM_CODEC.apply(ByteBufCodecs.list()),
            UncraftRecipe::tierMaterials,
            ItemStackTemplate.STREAM_CODEC.apply(ByteBufCodecs.list()),
            UncraftRecipe::returns,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()),
            UncraftRecipe::blockedBy,
            ByteBufCodecs.optional(ByteBufCodecs.DOUBLE),
            UncraftRecipe::efficiency,
            UncraftRecipe::new);

    public UncraftRecipe {
        tierMaterials = List.copyOf(tierMaterials);
        returns = List.copyOf(returns);
        blockedBy = List.copyOf(blockedBy);
    }

    /**
     * Whether {@code stack} carries any component this chain refuses to step down past (§4.15).
     *
     * <p>Resolved against the component registry on every call rather than cached as
     * {@link net.minecraft.core.component.DataComponentType}s: a chain may name a component belonging to a mod
     * that is not installed, which is not an error — the id simply resolves to nothing and blocks nothing. The
     * list is a handful of entries at most and this is asked once per queued row, not per tick.
     */
    public boolean blocked(ItemStack stack) {
        for (Identifier id : this.blockedBy) {
            DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(id);
            if (type != null && stack.has(type)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean matches(SingleRecipeInput input, Level level) {
        return this.input.test(input.item());
    }

    /**
     * The stepped-down item.
     *
     * <p>An empty stack for a base-tier teardown, and that is the honest answer rather than a missing one: §4.15
     * is explicit that a leather backpack tears down into leather and string and is <em>gone</em>, so that a
     * pile of mob-dropped backpacks reduces all the way rather than leaving a floor of useless base tiers.
     */
    @Override
    public ItemStack assemble(SingleRecipeInput input) {
        return this.result.map(ItemStackTemplate::create).orElse(ItemStack.EMPTY);
    }

    @Override
    public boolean showNotification() {
        return false;
    }

    @Override
    public String group() {
        return "";
    }

    @Override
    public RecipeSerializer<UncraftRecipe> getSerializer() {
        return VSRecipeTypes.UNCRAFT_SERIALIZER.get();
    }

    @Override
    public RecipeType<UncraftRecipe> getType() {
        return VSRecipeTypes.UNCRAFT.get();
    }

    /** Not placeable in any grid, because there is no grid this happens in. */
    @Override
    public PlacementInfo placementInfo() {
        return PlacementInfo.NOT_PLACEABLE;
    }

    /**
     * Special, which here means "do not try to place me".
     *
     * <p>Not cosmetic: {@code RecipeManager#finalizeRecipeLoading} logs
     * {@code "Recipe {} can't be placed due to empty ingredients and will be ignored"} for every recipe that is
     * not special and has no placement, so vanilla's own chain of nine uncraft files put nine warnings in every
     * server log at every reload — the sort of noise that makes a player's log useless for finding a real fault,
     * and it was found in exactly that way. Being special also keeps the recipe out of the recipe book and out
     * of the ingredient property sets, both of which are right: an uncraft chain is read by the Salvage Bench
     * through {@code SalvageIndex}, and it is not a thing anybody lays out in a grid.
     */
    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeBookCategory recipeBookCategory() {
        // Never read: display() is empty, so nothing puts this in a recipe book. A registered vanilla category
        // rather than a new one, so the recipe cannot be the reason a category registry entry has to exist.
        return RecipeBookCategories.CRAFTING_MISC;
    }
}
