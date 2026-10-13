package vstorage.salvage;

import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.config.VSConfig;
import vstorage.crafting.PlanIngredient;
import vstorage.crafting.RecipeOption;
import vstorage.crafting.VanillaRecipeIndex;
import vstorage.registry.VSTags;

/**
 * What the bench would give back for one item, and why it might refuse (OVERVIEW §4.14, §4.15).
 *
 * <p>The game-facing half of the Salvage Bench. {@link SalvageMath} holds the arithmetic and knows nothing about
 * Minecraft; this knows what a recipe, a trim and a tier are, and knows nothing about screens or networks. It is
 * the only place in the mod that decides whether an item may be scrapped, so the manual path and the automated
 * one cannot drift apart: automation is a boolean argument here, not a second implementation.
 *
 * <p><b>Every call is a preview.</b> §4.14 promises nothing is consumed before the player clicks, so the commit
 * path calls this and moves exactly what it returns. There is deliberately no "salvage for real" method: a
 * second code path would be a second answer to the same question.
 *
 * <p><b>Materials come from the item's own recipe</b>, which is what makes the bench work for a modded tool with
 * no per-item table anywhere. When several recipes make the same item, the first indexed one is used — the same
 * order {@link VanillaRecipeIndex} builds, which is the recipe set's own order. A stone pickaxe has one recipe;
 * an item with two is being asked an ambiguous question, and answering it deterministically is worth more than
 * answering it cleverly.
 */
public final class SalvageResolver {
    /** Which of the two things the screen's tabs do (§4.14, §4.15). */
    public enum Mode {
        /** Break the item down into its crafting materials, scaled by durability. */
        SALVAGE,

        /** Step it down exactly one tier along a {@code vstorage:uncraft} chain. */
        UNCRAFT
    }

    private SalvageResolver() {}

    /**
     * The whole decision for one item.
     *
     * @param automated true for the §4.14 automation pass, which refuses several things a player may choose to
     *                  do by hand — undamaged items, trimmed items, anything on {@code vstorage:never_deposit}
     */
    public static SalvageOutcome resolve(ServerLevel level, ItemStack stack, Mode mode, boolean automated) {
        return resolve(level, stack, mode, automated, VSConfig.SERVER.salvageThreshold.get());
    }

    /** Per-bench threshold is authoritative; the server config supplies the default, not a second hidden cap. */
    public static SalvageOutcome resolve(ServerLevel level, ItemStack stack, Mode mode, boolean automated, int threshold) {
        if (stack.isEmpty()) {
            return SalvageOutcome.refused(SalvageRefusal.NO_RECIPE, 100);
        }
        if (!VSConfig.SERVER.salvageEnabled.get()) {
            return SalvageOutcome.refused(SalvageRefusal.DISABLED, 100);
        }

        int percent = durabilityPercent(stack);
        var linkedStorage = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("sophisticatedcore", "linked_storage_endpoint"));
        if (linkedStorage != null && stack.has(linkedStorage)) {
            // A linked endpoint resolves a shared canonical inventory rather than owning these contents.
            // Downgrading it must not empty that whole group; require unlinking through the owning mod first.
            return SalvageOutcome.refused(SalvageRefusal.LINKED_STORAGE, percent);
        }
        SalvageRefusal shared = sharedRefusal(stack, percent, automated, threshold);
        if (!shared.allowed()) {
            return SalvageOutcome.refused(shared, percent);
        }

        SalvageOutcome outcome = mode == Mode.UNCRAFT
                ? uncraft(level, stack, percent, automated)
                : salvage(level, stack, percent);
        if (outcome.allowed() && !outcome.productive()) {
            // A perfectly acceptable item whose yield rounds to nothing. Refusing is the only honest answer:
            // consuming it for zero would be the bench eating gear, which is the one thing §4.14 forbids.
            return SalvageOutcome.refused(SalvageRefusal.NO_YIELD, percent);
        }
        return outcome;
    }

    /**
     * The refusals that apply whichever tab you are on.
     *
     * <p>Order matters only for which sentence the player reads, so it runs cheapest and most-absolute first: a
     * tagged item is never salvageable whatever else is true, and there is no point telling someone their elytra
     * is undamaged.
     */
    private static SalvageRefusal sharedRefusal(ItemStack stack, int percent, boolean automated, int threshold) {
        if (stack.is(VSTags.Items.UNSALVAGEABLE)) {
            return SalvageRefusal.UNSALVAGEABLE;
        }
        // §4.14 — the base resolver never strips enchantments. Confirmed manual salvage can invoke an adopted
        // native grindstone through SalvageGrindstone first; automation and unlinked benches still refuse.
        //
        // Curses are the exception, and the reason is that the refusal's own advice does not hold for them: a
        // grindstone strips every enchantment *except* curses, so "use a grindstone first" is impossible advice
        // for a cursed item and the refusal made it permanently unsalvageable. Nothing is destroyed by allowing
        // it either — a curse has no XP value at a grindstone and cannot be moved to another item, so there is
        // no version of it a player could have kept. An item carrying curses and nothing else is therefore
        // treated exactly as an unenchanted one; add a real enchantment to it and it is refused again.
        if (hasRemovableEnchantments(stack)) {
            return SalvageRefusal.ENCHANTED;
        }
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            return SalvageRefusal.RENAMED;
        }
        // §4.15's one hard rule, applied here rather than only in Uncraft mode: whatever is inside must not be
        // destroyed, and the bench cannot know a third-party container's capacity to check the shrink case
        // separately. Refusing anything holding items covers both, and the screen offers to empty it.
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents != null && contents.nonEmptyItems().iterator().hasNext()) {
            return SalvageRefusal.HAS_CONTENTS;
        }

        if (!automated) {
            return SalvageRefusal.NONE;
        }

        // §4.14's automation refusals, which no filter may override.
        //
        // The keep mark joined the tag here once it existed. §4.14 always said "anything pinned by your keep
        // list", and a pin could not be honoured: pins were item types on a player's attachment, and an automated
        // bench has no player to ask. A marked stack should never arrive — any move strips the mark, and the
        // network never stores one (KeepMarks) — so this is the backstop for a mod that moved one in by a path
        // no listener saw. Refusing is the side to err on: the other side is a kept item scrapped.
        if (stack.is(VSTags.Items.NEVER_DEPOSIT) || vstorage.settings.KeepList.marked(stack)) {
            return SalvageRefusal.KEPT;
        }
        if (stack.has(DataComponents.TRIM)) {
            return SalvageRefusal.TRIMMED;
        }
        if (!stack.isDamageableItem() || stack.getDamageValue() <= 0) {
            return SalvageRefusal.NOT_DAMAGED;
        }
        if (threshold < 100 && percent >= threshold) {
            return SalvageRefusal.ABOVE_THRESHOLD;
        }
        return SalvageRefusal.NONE;
    }

    /**
     * Whether the stack carries an enchantment a player could get back.
     *
     * <p>"Removable" rather than "any", because that is the question the refusal is really asking: the bench
     * refuses so that a grindstone can have the enchantment instead, and an enchantment no grindstone will
     * hand over is not one the bench is protecting. Both component slots are checked, so an enchanted book
     * of curses is treated the same way as a cursed tool.
     */
    private static boolean hasRemovableEnchantments(ItemStack stack) {
        return anyNonCurse(stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY))
                || anyNonCurse(stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY));
    }

    /**
     * Whether any of these enchantments is not a curse.
     *
     * <p>Driven by the {@code minecraft:curse} tag rather than by a list of the two vanilla curses, so a modded
     * or datapacked curse is covered without a change here — and so a pack that decides its own enchantment is
     * a curse gets the same treatment at the grindstone and at the bench.
     */
    private static boolean anyNonCurse(ItemEnchantments enchantments) {
        for (Holder<Enchantment> enchantment : enchantments.keySet()) {
            if (!enchantment.is(EnchantmentTags.CURSE)) {
                return true;
            }
        }
        return false;
    }

    // --------------------------------------------------------------- salvage

    /**
     * §4.14 — the materials, scaled.
     *
     * <p>Three parts, in the order the spec argues them. The <b>tier material</b> comes back whole, because
     * vanilla cannot recover it and scaling it would feel like a punishment; underneath it, the materials of the
     * <b>base-tier item</b> are what the durability multiplier applies to. The <b>trim</b> comes back whole for
     * the same reason, and its template does not unless a pack says otherwise.
     */
    private static SalvageOutcome salvage(ServerLevel level, ItemStack stack, int percent) {
        SalvageIndex index = SalvageIndex.of(level);
        float fraction = SalvageMath.durabilityFraction(stack.getDamageValue(), stack.getMaxDamage());
        double efficiency = VSConfig.SERVER.salvageEfficiency.get();
        Rounding rounding = VSConfig.SERVER.salvageRoundingMode();

        List<SalvageYield> yields = new ArrayList<>();

        // The tier materials, walking down the chain: a netherite item is one step, but a modded five-tier tool
        // is five, and each upgrade's material was paid for separately.
        Item current = stack.getItem();
        for (int depth = 0; depth < 8; depth++) {
            SalvageIndex.TierStep step = index.tierStep(current);
            if (step == null || step.base() == current) {
                break;
            }
            if (step.addition() != null) {
                add(yields, SalvageYield.whole(ItemResource.of(step.addition()), SalvageMath.fullReturn(1)));
            }
            current = step.base();
        }

        addTrim(level, index, stack, yields);
        boolean hasRecipe = addMaterials(level, current, fraction, efficiency, rounding, yields);
        if (!hasRecipe) {
            // Chainmail has no vanilla crafting recipe. An explicit base teardown supplies its material cost
            // to both manual Uncraft and farm automation; upgrade chains never turn into an automatic downgrade.
            UncraftRecipe teardown = index.chainFor(stack);
            if (teardown != null && teardown.result().isEmpty() && !teardown.blocked(stack)) {
                addTeardownReturns(level, teardown, fraction, yields);
                hasRecipe = !teardown.returns().isEmpty();
            }
        }

        if (yields.isEmpty()) {
            // Two failures that used to share one sentence, and telling them apart is most of what round 4
            // reported as "all items that arent netherite show as no recipe". A netherite pickaxe has a tier
            // step, so it always had a yield; an iron one below about two-thirds durability had every scaled
            // material round to zero and was told its recipe did not exist. It does — it just did not pay out.
            return SalvageOutcome.refused(
                    hasRecipe ? SalvageRefusal.NO_YIELD : SalvageRefusal.NO_RECIPE, percent);
        }
        return new SalvageOutcome(SalvageRefusal.NONE, yields, percent, List.of());
    }

    /**
     * The armour trim, if there is one (§4.14).
     *
     * <p>The material at 100%, always. The template only when {@code salvage.returnTemplates} says so, because a
     * template is duplicable in vanilla and handing one back for free would be the one genuinely profitable thing
     * in the feature.
     */
    private static void addTrim(
            ServerLevel level, SalvageIndex index, ItemStack stack, List<SalvageYield> yields) {
        ArmorTrim trim = stack.get(DataComponents.TRIM);
        if (trim == null) {
            return;
        }
        Item material = index.trimMaterialItem(trim.material());
        if (material != null) {
            add(yields, SalvageYield.whole(ItemResource.of(material), SalvageMath.fullReturn(1)));
        }
        if (VSConfig.SERVER.returnTemplates.get()) {
            Item template = index.trimTemplateItem(trim.pattern());
            if (template != null) {
                add(yields, SalvageYield.whole(ItemResource.of(template), SalvageMath.fullReturn(1)));
            }
        }
    }

    /**
     * The item's own crafting materials, scaled (§4.14).
     *
     * <p>The ingredient count is divided by the recipe's output count before the arithmetic, so an item that
     * comes four to a craft is understood to have cost a quarter of what the recipe named. Without that, a recipe
     * making eight of something would treat each one as having cost the whole ingredient list.
     *
     * <p>An ingredient with several alternatives returns its first one. "Any log" has to become a specific log,
     * and the planner already makes the same choice for the same reason (§4.6) — there is no way to know which
     * one was actually used, and inventing a preference here would be inventing information.
     *
     * <p><b>Returns are counted in parts.</b> Each material's smallest unit is worked out from the recipes
     * ({@link SalvageUnits}), the formula is rounded in that unit, and the answer is handed back as whole items
     * plus the remainder — "two iron ingots and two nuggets" where the whole-item rounding used to say "two"
     * and throw the rest away, or say "nothing" for a worn tool. That was the report: tools gave back so little
     * the bench looked like it refused them.
     *
     * <p><b>The scrap floor.</b> When every scaled material rounds to nothing, one part of one ingredient is
     * granted anyway — a nugget where there is one, otherwise the cheapest multi-count ingredient — see
     * {@link SalvageMath#scrapFloorIndex(double[], int[])} for why that is still a strict loss and why round 4
     * asked for it. It is applied here rather than inside the formula because the choice needs the whole
     * ingredient list in front of it, and {@code partsReturn} only ever sees one.
     *
     * @return whether the item has a crafting recipe at all, which is a different refusal from having one that
     *         pays nothing
     */
    private static boolean addMaterials(
            ServerLevel level,
            Item item,
            float fraction,
            double efficiency,
            Rounding rounding,
            List<SalvageYield> yields) {
        VanillaRecipeIndex recipes = VanillaRecipeIndex.of(level);
        List<RecipeOption> options = recipes.optionsFor(VanillaRecipeIndex.keyOf(item));
        if (options.isEmpty()) {
            return false;
        }

        RecipeOption option = options.get(0);
        int outputCount = Math.max(1, option.outputCount());

        // Collected rather than acted on one at a time, because the floor below cannot be decided until every
        // ingredient has been costed: "did the whole recipe pay nothing" is a question about all of them.
        List<Item> materials = new ArrayList<>();
        List<Double> costs = new ArrayList<>();
        List<SalvageUnits.Part> units = new ArrayList<>();
        boolean paid = false;
        for (PlanIngredient ingredient : option.ingredients()) {
            IntList alternatives = ingredient.alternatives();
            if (alternatives.isEmpty()) {
                continue;
            }
            int materialKey = alternatives.getInt(0);
            Item material = VanillaRecipeIndex.itemOf(materialKey);
            if (material == null) {
                continue;
            }
            double consumed = (double) ingredient.count() / outputCount;
            SalvageUnits.Part unit = unitOf(recipes, materialKey);
            materials.add(material);
            costs.add(consumed);
            units.add(unit);
            int parts = SalvageMath.partsReturn(consumed, fraction, efficiency, rounding, unit.perUnit());
            paid |= addParts(yields, material, unit, parts);
        }

        if (!paid && !materials.isEmpty()) {
            double[] consumed = new double[costs.size()];
            int[] perUnit = new int[costs.size()];
            for (int index = 0; index < costs.size(); index++) {
                consumed[index] = costs.get(index);
                perUnit[index] = units.get(index).perUnit();
            }
            int floor = SalvageMath.scrapFloorIndex(consumed, perUnit);
            if (floor >= 0) {
                addParts(yields, materials.get(floor), units.get(floor), 1);
            }
        }
        return true;
    }

    /**
     * A material's smallest unit, or the material itself when the part item is not a real item.
     *
     * <p>The key came out of the recipe index, so it should always name one; the fallback exists so that a part
     * the registry cannot resolve costs the player a finer rounding rather than an item handed over as nothing.
     */
    private static SalvageUnits.Part unitOf(VanillaRecipeIndex recipes, int materialKey) {
        SalvageUnits.Part unit = SalvageUnits.partOf(recipes, materialKey);
        if (unit.divides() && VanillaRecipeIndex.itemOf(unit.part()) == null) {
            return new SalvageUnits.Part(materialKey, 1);
        }
        return unit;
    }

    /**
     * Adds a return counted in parts as whole items plus the parts left over: 20 nuggets of iron are two
     * ingots and two nuggets, not twenty nuggets. Whole items first, because an ingot is the thing the player
     * will use, and nine nuggets they then have to craft back up is the bench making work for them.
     *
     * @return whether anything was added
     */
    private static boolean addParts(List<SalvageYield> yields, Item material, SalvageUnits.Part unit, int parts) {
        if (parts <= 0) {
            return false;
        }
        int whole = parts / unit.perUnit();
        int rest = parts % unit.perUnit();
        add(yields, SalvageYield.scaled(ItemResource.of(material), whole));
        if (rest > 0) {
            Item part = VanillaRecipeIndex.itemOf(unit.part());
            if (part != null) {
                add(yields, SalvageYield.scaled(ItemResource.of(part), rest));
            }
        }
        return true;
    }

    // --------------------------------------------------------------- uncraft

    /**
     * §4.15 — one tier down, and part of what that tier cost.
     *
     * <p>The stepped-down item is a {@link SalvageOutcome#successor}, not a yield, because the screen has a
     * different thing to say about it: a yield is materials, and this is "you get a diamond backpack back". The
     * chain's own efficiency wins over the config's when it names one, which is how a pack author makes one
     * particular chain harsher without touching the rest.
     */
    private static SalvageOutcome uncraft(
            ServerLevel level, ItemStack stack, int percent, boolean automated) {
        if (automated) {
            // §4.14: "any backpack (§4.15 is manual-only)". Rather than trying to recognise a backpack, the rule
            // is applied to the whole feature — an uncraft is a decision about a specific item you are looking
            // at, and there is no filter that expresses "step this down one tier and then stop".
            return SalvageOutcome.refused(SalvageRefusal.MANUAL_ONLY, percent);
        }

        SalvageIndex index = SalvageIndex.of(level);
        UncraftRecipe chain = index.chainFor(stack);
        if (chain == null) {
            return SalvageOutcome.refused(SalvageRefusal.NO_CHAIN, percent);
        }
        // §4.15's one hard rule, second half. The contents half is answered generically in sharedRefusal, but
        // "installed upgrades must be removed first" is not answerable generically: a Sophisticated backpack
        // keeps its upgrades in a component of Sophisticated's own, and naming that type here would put a
        // Sophisticated class on the classpath of a feature §4.15 promises works without it. So the chain names
        // the components it refuses to step past, and this asks it.
        //
        // Missing until the August audit found it: HAS_UPGRADES existed as a refusal and as a language string
        // and was returned by nothing, so an uncraft of a backpack with upgrades in it destroyed them — the one
        // thing §4.15 calls its hard rule.
        if (chain.blocked(stack)) {
            return SalvageOutcome.refused(SalvageRefusal.HAS_UPGRADES, percent);
        }

        float fraction = SalvageMath.durabilityFraction(stack.getDamageValue(), stack.getMaxDamage());
        List<SalvageYield> yields = new ArrayList<>();
        for (ItemStackTemplate tier : chain.tierMaterials()) {
            add(yields, SalvageYield.whole(resourceOf(tier), SalvageMath.fullReturn(tier.count())));
        }
        addTeardownReturns(level, chain, fraction, yields);

        List<SalvageYield> successor = chain.result()
                .map(result -> List.of(SalvageYield.whole(resourceOf(result), Math.max(1, result.count()))))
                .orElse(List.of());

        return new SalvageOutcome(SalvageRefusal.NONE, yields, percent, successor);
    }

    /** Explicit base teardowns share salvage's lossy arithmetic and one-part floor for nearly broken gear. */
    private static void addTeardownReturns(ServerLevel level, UncraftRecipe chain, float fraction, List<SalvageYield> yields) {
        double efficiency = chain.efficiency().orElseGet(() -> VSConfig.SERVER.salvageEfficiency.get());
        Rounding rounding = VSConfig.SERVER.salvageRoundingMode();
        VanillaRecipeIndex recipes = VanillaRecipeIndex.of(level);
        boolean paid = false;
        Item floorMaterial = null;
        SalvageUnits.Part floorUnit = null;
        var costs = new java.util.LinkedHashMap<ItemResource, Integer>();
        for (ItemStackTemplate returned : chain.returns()) {
            ItemResource resource = resourceOf(returned);
            costs.merge(resource, returned.count(), (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
        }
        for (var entry : costs.entrySet()) {
            ItemResource resource = entry.getKey();
            int consumed = entry.getValue();
            if (!ItemResource.of(resource.getItem()).equals(resource)) {
                // A return carrying components of its own is a specific stack the chain asked for, and a nugget
                // of it would not be one. Whole units only, which is the old behaviour.
                int amount = SalvageMath.materialReturn(consumed, fraction, efficiency, rounding);
                add(yields, SalvageYield.scaled(resource, amount));
                paid |= amount > 0;
                continue;
            }
            // In parts, the same as a salvage, so an uncraft step returning "four iron" does not round a worn
            // backpack's iron down to nothing when §4.14 would have paid it in nuggets.
            Item material = resource.getItem();
            SalvageUnits.Part unit = unitOf(recipes, VanillaRecipeIndex.keyOf(material));
            int parts = SalvageMath.partsReturn(consumed, fraction, efficiency, rounding, unit.perUnit());
            paid |= addParts(yields, material, unit, parts);
            if (floorMaterial == null && (long) consumed * unit.perUnit() > 1) {
                floorMaterial = material;
                floorUnit = unit;
            }
        }
        if (!paid && chain.result().isEmpty() && chain.tierMaterials().isEmpty() && floorMaterial != null)
            addParts(yields, floorMaterial, floorUnit, 1);
    }

    // ----------------------------------------------------------------- shared

    /**
     * A cheap "is this worth showing in the candidates pane" test.
     *
     * <p>Deliberately not the full resolution: the left pane lists everything the network holds that could
     * plausibly be salvaged, and running the whole resolver — two index lookups and a recipe walk — against a
     * network holding ten thousand distinct resources would make opening the screen expensive. The queue is
     * where the real answer is computed, one row at a time.
     */
    public static boolean candidate(ServerLevel level, ItemStack stack, Mode mode) {
        if (stack.isEmpty() || !VSConfig.SERVER.salvageEnabled.get()) {
            return false;
        }
        if (stack.is(VSTags.Items.UNSALVAGEABLE)) {
            return false;
        }
        if (mode == Mode.UNCRAFT) {
            return SalvageIndex.of(level).chainFor(stack) != null;
        }
        // Salvage's candidates are the damageable items: §4.14's whole framing is worn-out gear, and listing
        // every stack of cobblestone in a base as "salvageable" would bury the four swords you meant to scrap.
        return stack.isDamageableItem();
    }

    /** Remaining durability as a percentage, 0..100. An undamageable item is 100. */
    public static int durabilityPercent(ItemStack stack) {
        if (!stack.isDamageableItem()) {
            return 100;
        }
        return Math.round(
                SalvageMath.durabilityFraction(stack.getDamageValue(), stack.getMaxDamage()) * 100.0F);
    }

    private static ItemResource resourceOf(ItemStackTemplate template) {
        return ItemResource.of(template.create());
    }

    /** Merges a yield into the list, so "3 iron, 1 iron" is one row of four rather than two rows. */
    private static void add(List<SalvageYield> yields, SalvageYield yield) {
        if (yield.amount() <= 0 || yield.resource().isEmpty()) {
            return;
        }
        for (int index = 0; index < yields.size(); index++) {
            SalvageYield existing = yields.get(index);
            if (existing.scaled() == yield.scaled() && existing.resource().equals(yield.resource())) {
                yields.set(index, existing.plus(yield.amount()));
                return;
            }
        }
        yields.add(yield);
    }

    /** Merges a whole outcome's lines into a running total, for the outcome pane. */
    public static void accumulate(List<SalvageYield> totals, SalvageOutcome outcome) {
        for (SalvageYield yield : outcome.everything()) {
            add(totals, yield);
        }
    }

    /** The successor of an uncraft, or {@code null} when there is none. Used by the commit path. */
    public static @Nullable ItemResource successorOf(SalvageOutcome outcome) {
        return outcome.successor().isEmpty() ? null : outcome.successor().get(0).resource();
    }
}
