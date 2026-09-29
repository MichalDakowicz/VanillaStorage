package vstorage.crafting;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.routing.NetworkRouter;

/**
 * The crafting jobs a level is running (OVERVIEW §4.6, roadmap 3.9).
 *
 * <p>One craft per step interval, driven from the level's single per-tick pass — the same place the automation
 * nodes and the monitors are driven from, and for the same reason (§10). A level with no jobs reads
 * {@code isEmpty} and stops.
 *
 * <p><b>A job holds no items.</b> Every craft takes its ingredients out of the network and puts its result back
 * in, so there is no buffer to lose and nothing to drop if the job is cancelled halfway. A craft that cannot get
 * its ingredients puts back whatever it already took and stalls; §5.6's "reject, never void" is the same rule
 * here as everywhere else, and the floor at the bench is the last resort rather than deletion.
 *
 * <p><b>Jobs are not persisted.</b> A Bulk Upgrade lets them run while you walk away (§4.6) and they do — a job
 * survives the chunk unloading, because it lives on the level rather than in a block — but a server restart
 * clears them. That is a deliberate limit rather than an oversight: a job's steps reference recipes by an id
 * derived from the loaded recipe set, and a plan restored across a datapack change would be a plan that no
 * longer means what it said. Re-requesting is one click.
 */
public final class CraftingJobs {
    /** How long a job may sit unable to get its ingredients before it gives up and says so. */
    private static final int STALL_LIMIT_TICKS = 600;

    /** One job in flight. */
    public static final class Job {
        private final UUID owner;
        private final long benchPos;
        private final int itemKey;
        private final int amount;
        private final List<CraftingSchedule.Step> steps;

        /** Whether the network's item reserves are a floor for this job (§5.3). False only if a player said so. */
        private final boolean respectReserve;

        private int stepIndex;
        private int doneInStep;
        private long nextCraftTick;
        private int stalledTicks;

        private Job(
                UUID owner,
                long benchPos,
                int itemKey,
                int amount,
                List<CraftingSchedule.Step> steps,
                boolean respectReserve,
                long startTick) {
            this.owner = owner;
            this.benchPos = benchPos;
            this.itemKey = itemKey;
            this.amount = amount;
            this.steps = steps;
            this.respectReserve = respectReserve;
            this.nextCraftTick = startTick;
        }

        public long benchPos() {
            return this.benchPos;
        }

        public int itemKey() {
            return this.itemKey;
        }

        public int amount() {
            return this.amount;
        }

        public UUID owner() {
            return this.owner;
        }

        /** Crafts still to run. */
        public int remaining() {
            int total = 0;
            for (int index = this.stepIndex; index < this.steps.size(); index++) {
                total += this.steps.get(index).times();
            }
            return total - this.doneInStep;
        }

        public boolean isStalled() {
            return this.stalledTicks > 0;
        }

        private boolean isFinished() {
            return this.stepIndex >= this.steps.size();
        }
    }

    private final List<Job> jobs = new ArrayList<>();

    public boolean isEmpty() {
        return this.jobs.isEmpty();
    }

    public int count() {
        return this.jobs.size();
    }

    /** The jobs anchored to benches on one network, for the screen and for the per-network cap. */
    public List<Job> jobsOn(NetworkGraphData data, int network) {
        List<Job> found = new ArrayList<>();
        for (Job job : this.jobs) {
            if (data.wiring().networkAt(job.benchPos) == network) {
                found.add(job);
            }
        }
        return found;
    }

    /**
     * Queues a plan.
     *
     * @param respectReserve false only when the player has confirmed the reserve dip of §5.3
     * @return the job, or {@code null} when the plan has no work in it
     */
    public @Nullable Job submit(
            UUID owner,
            long benchPos,
            int itemKey,
            int amount,
            PlanNode root,
            boolean respectReserve,
            long gameTime) {
        List<CraftingSchedule.Step> steps = CraftingSchedule.flatten(root);
        if (steps.isEmpty()) {
            return null;
        }
        Job job = new Job(owner, benchPos, itemKey, amount, steps, respectReserve, gameTime);
        this.jobs.add(job);
        return job;
    }

    /** Drops every job anchored to one bench, for when the bench is broken. */
    public void cancelAt(long benchPos) {
        this.jobs.removeIf(job -> job.benchPos == benchPos);
    }

    /** Drops a player's jobs on one network, which is what the screen's Cancel does. */
    public int cancelFor(NetworkGraphData data, int network, UUID owner) {
        int before = this.jobs.size();
        this.jobs.removeIf(job ->
                job.owner.equals(owner) && data.wiring().networkAt(job.benchPos) == network);
        return before - this.jobs.size();
    }

    // ------------------------------------------------------------------ ticking

    /**
     * Runs at most one craft per job, for the jobs whose interval has come round.
     *
     * <p>The step time is read from the bench each tick rather than remembered, so slotting a Speed Upgrade
     * while a job runs makes the rest of that job faster — which is what a player fitting one plainly expects.
     */
    public void tick(ServerLevel level, NetworkGraphData data, long gameTime) {
        if (this.jobs.isEmpty()) {
            return;
        }

        VanillaRecipeIndex index = VanillaRecipeIndex.of(level);
        for (Iterator<Job> iterator = this.jobs.iterator(); iterator.hasNext(); ) {
            Job job = iterator.next();
            if (gameTime < job.nextCraftTick) {
                continue;
            }

            BlockPos bench = BlockPos.of(job.benchPos);
            int network = data.wiring().networkAt(job.benchPos);
            if (data.statusOf(network) != NetworkStatus.ACTIVE || !level.isLoaded(bench)) {
                // Not a failure: an unloaded or broken network is a reason to wait, not to throw the job away.
                job.nextCraftTick = gameTime + 20;
                job.stalledTicks += 20;
                if (job.stalledTicks >= STALL_LIMIT_TICKS) {
                    this.finish(level, job, "hint.vstorage.craft_stalled");
                    iterator.remove();
                }
                continue;
            }

            int stepTicks = vstorage.block.entity.ArtisanBenchBlockEntity
                    .networkUpgrades(level, data, network)
                    .stepTicks();

            CraftingSchedule.Step step = job.steps.get(job.stepIndex);
            boolean crafted;
            try {
                crafted = this.craftOnce(level, data, network, index, step, job.respectReserve, bench);
            } catch (RuntimeException failed) {
                // This runs inside the level tick, so an exception here is not one job's problem: it is the
                // server's. A recipe that will not craft from the grid we built it is a job that must end, and
                // an ended job is a message on the actionbar rather than a crash in the tick loop.
                vstorage.VanillaStorage.LOGGER.error("Craft step failed; cancelling the job", failed);
                this.finish(level, job, "hint.vstorage.craft_stalled");
                iterator.remove();
                continue;
            }
            if (!crafted) {
                job.nextCraftTick = gameTime + stepTicks;
                job.stalledTicks += stepTicks;
                if (job.stalledTicks >= STALL_LIMIT_TICKS) {
                    this.finish(level, job, "hint.vstorage.craft_stalled");
                    iterator.remove();
                }
                continue;
            }

            job.stalledTicks = 0;
            job.nextCraftTick = gameTime + stepTicks;
            job.doneInStep++;
            if (job.doneInStep >= step.times()) {
                job.doneInStep = 0;
                job.stepIndex++;
            }
            if (job.isFinished()) {
                this.finish(level, job, "hint.vstorage.craft_done");
                iterator.remove();
            }
        }
    }

    /**
     * One craft: take the ingredients, run the recipe, put the result back.
     *
     * <p>The recipe is re-matched against the grid it is about to be given. That is not paranoia — it is what
     * catches a datapack change under a running job, and it is cheaper than the alternative of trusting a plan
     * that was made against a different recipe set.
     */
    private boolean craftOnce(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            VanillaRecipeIndex index,
            CraftingSchedule.Step step,
            boolean respectReserve,
            BlockPos bench) {
        RecipeHolder<CraftingRecipe> holder = index.recipeFor(step.optionId());
        if (holder == null) {
            return false;
        }

        CraftingRecipe recipe = holder.value();
        PlacementInfo placement = recipe.placementInfo();
        IntList slots = placement.slotsToIngredientIndex();
        int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : Math.min(3, Math.max(1, slots.size()));
        int height = recipe instanceof ShapedRecipe shaped
                ? shaped.getHeight()
                : Math.max(1, (slots.size() + width - 1) / width);

        // How much of each item one craft needs, and where each one goes.
        Int2IntMap needed = new Int2IntOpenHashMap();
        int cells = Math.max(slots.size(), width * height);
        List<ItemStack> grid = new ArrayList<>(cells);
        for (int cell = 0; cell < cells; cell++) {
            grid.add(ItemStack.EMPTY);
        }
        for (int slot = 0; slot < slots.size(); slot++) {
            int placementIndex = slots.getInt(slot);
            if (placementIndex == PlacementInfo.EMPTY_SLOT) {
                continue;
            }
            // Through the index rather than straight into the step: a step holds one item per planner
            // ingredient, and the eight plank slots of a chest are one ingredient now (see RecipeShape). Using
            // the placement index directly is what this did while the two lists happened to be the same length.
            int ingredientIndex = index.ingredientOf(step.optionId(), placementIndex);
            if (ingredientIndex < 0 || ingredientIndex >= step.ingredients().size()) {
                continue;
            }
            int itemKey = step.ingredients().getInt(ingredientIndex);
            var item = VanillaRecipeIndex.itemOf(itemKey);
            if (item == null) {
                return false;
            }
            grid.set(slot, new ItemStack(item));
            needed.mergeInt(itemKey, 1, Integer::sum);
        }

        // Take everything first, and put it all back if any of it is short: a half-taken craft would leave the
        // network minus its ingredients and plus nothing.
        Int2IntMap taken = new Int2IntOpenHashMap();
        boolean complete = true;
        for (Int2IntMap.Entry entry : needed.int2IntEntrySet()) {
            var item = VanillaRecipeIndex.itemOf(entry.getIntKey());
            if (item == null) {
                complete = false;
                break;
            }
            ItemResource resource = ItemResource.of(item);
            int moved = NetworkRouter.extract(
                            level,
                            data,
                            network,
                            resource,
                            entry.getIntValue(),
                            bench.asLong(),
                            respectReserve,
                            false)
                    .moved();
            taken.put(entry.getIntKey(), moved);
            if (moved < entry.getIntValue()) {
                complete = false;
                break;
            }
        }

        if (!complete) {
            this.returnAll(level, data, network, taken, bench);
            return false;
        }

        CraftingInput input = CraftingInput.of(width, height, grid);
        if (!recipe.matches(input, level)) {
            this.returnAll(level, data, network, taken, bench);
            return false;
        }

        ItemStack result = recipe.assemble(input);
        if (result.isEmpty()) {
            this.returnAll(level, data, network, taken, bench);
            return false;
        }

        this.give(level, data, network, ItemResource.of(result), result.getCount(), bench);
        for (ItemStack leftover : recipe.getRemainingItems(input)) {
            if (!leftover.isEmpty()) {
                // Buckets, bottles, and anything else a recipe hands back. They belong to the network too.
                this.give(level, data, network, ItemResource.of(leftover), leftover.getCount(), bench);
            }
        }
        return true;
    }

    private void returnAll(
            ServerLevel level, NetworkGraphData data, int network, Int2IntMap taken, BlockPos bench) {
        for (Int2IntMap.Entry entry : taken.int2IntEntrySet()) {
            if (entry.getIntValue() <= 0) {
                continue;
            }
            var item = VanillaRecipeIndex.itemOf(entry.getIntKey());
            if (item != null) {
                this.give(level, data, network, ItemResource.of(item), entry.getIntValue(), bench);
            }
        }
    }

    /** Network first, then the floor at the bench. There is no path here that destroys an item (§5.6). */
    private void give(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            ItemResource resource,
            int amount,
            BlockPos bench) {
        NetworkRouter.Result result = NetworkRouter.insert(level, data, network, resource, amount, false);
        int left = amount - result.moved() - result.voided();
        while (left > 0) {
            int stack = Math.min(left, resource.getMaxStackSize());
            Containers.dropItemStack(
                    level, bench.getX() + 0.5, bench.getY() + 1.0, bench.getZ() + 0.5, resource.toStack(stack));
            left -= stack;
        }
    }

    /** Tells the owner how it went, if they are still on the server to hear it. */
    private void finish(ServerLevel level, Job job, String messageKey) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(job.owner);
        if (player == null) {
            return;
        }
        var item = VanillaRecipeIndex.itemOf(job.itemKey);
        Component name = item == null ? Component.empty() : new ItemStack(item).getHoverName();
        player.sendSystemMessage(Component.translatable(messageKey, job.amount, name), true);
    }
}
