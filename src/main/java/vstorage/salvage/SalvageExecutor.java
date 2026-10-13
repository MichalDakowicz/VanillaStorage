package vstorage.salvage;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.routing.NetworkRouter;

/**
 * The one code path that actually consumes an item at a Salvage Bench (OVERVIEW §4.14, §4.15).
 *
 * <p>Both the button and the automation pass come through here, which is the point: §4.14's promise that the
 * automated path is <em>stricter</em> than the manual one has to be a difference of one boolean argument rather
 * than of two implementations, or the strict one will eventually be the one that is out of date.
 *
 * <p><b>Nothing is destroyed unless something is returned.</b> The order is: resolve, take the item out, put the
 * yields back. A resolution that refuses takes nothing; an extraction that fails returns before anything is
 * created. And a yield the network will not accept goes to the player, then to the floor — the same "reject,
 * never void" rule §5.6 sets for routing, applied to the one part of the mod whose job is to remove items.
 */
public final class SalvageExecutor {
    private SalvageExecutor() {}

    /** What one call did, so the caller can report it and the screen can resync. */
    public record Result(int consumed, int refused) {
        public static final Result NOTHING = new Result(0, 0);

        public boolean didSomething() {
            return this.consumed > 0;
        }
    }

    /**
     * Salvages up to {@code count} of one resource.
     *
     * <p>The items come from the network first and from the player second, which is the order the screen's own
     * candidate list implies: a bench is a network block, and reaching into your own pockets is the fallback for
     * the thing you are carrying rather than the default. A player-less call — automation — only ever reads the
     * network.
     *
     * @param from     the bench's position, for {@link net.minecraft.world.item.ItemStack} routing distance and
     *                 for where a rejected yield lands
     * @param automated true for the §4.14 automation pass, which refuses far more (see {@link SalvageResolver})
     * @param player   the player who clicked, or {@code null} for automation
     */
    public static Result run(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            BlockPos from,
            ItemResource resource,
            int count,
            SalvageResolver.Mode mode,
            boolean automated,
            @Nullable ServerPlayer player) {
        var station = !automated && player != null ? SalvageGrindstone.find(level, data, network) : null;
        return runPrepared(level, data, network, from, resource, count, mode, automated, player,
                station, vstorage.config.VSConfig.SERVER.salvageThreshold.get());
    }

    /** Automation passes its cached station and per-block threshold, avoiding a Tool Link walk per attempt. */
    public static Result runAutomatic(ServerLevel level, NetworkGraphData data, int network, BlockPos from,
            ItemResource resource, int threshold, SalvageGrindstone.@Nullable Station station) {
        if (!SalvageGrindstone.linked(level, data, network, station)) station = null;
        ServerPlayer actor = station == null ? null
                : net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        return runPrepared(level, data, network, from, resource, 1, SalvageResolver.Mode.SALVAGE,
                true, actor, station, threshold);
    }

    private static Result runPrepared(ServerLevel level, NetworkGraphData data, int network, BlockPos from,
            ItemResource resource, int count, SalvageResolver.Mode mode, boolean automated,
            @Nullable ServerPlayer player, SalvageGrindstone.@Nullable Station grindstone, int threshold) {
        if (resource.isEmpty() || count <= 0) {
            return Result.NOTHING;
        }

        int consumed = 0;
        int refused = 0;
        for (int done = 0; done < count; done++) {
            // Re-resolved per item rather than once for the batch. The items are identical resources, so the
            // answer is too — but a datapack reload or a config change mid-batch would otherwise let the rest of
            // a queue run against a rule that no longer applies.
            var prepared = player != null
                    ? SalvageGrindstone.prepare(level, resource.toStack(1), mode, player, grindstone, automated, threshold) : null;
            SalvageOutcome outcome = prepared != null ? prepared.outcome()
                    : SalvageResolver.resolve(level, resource.toStack(1), mode, automated, threshold);
            if (!outcome.allowed()) {
                refused += count - done;
                break;
            }

            ItemStack taken = take(level, data, network, from, resource, automated ? null : player);
            if (taken.isEmpty()) {
                break;
            }
            if (prepared != null && player != null && !prepared.take(level, player, from, taken)) {
                give(level, data, network, from, ItemResource.of(taken), taken.getCount(), automated ? null : player);
                refused += count - done;
                break;
            }
            // Manual Uncraft owns this one physical item before touching its shared backpack storage.
            // Preview never clears it. Contents and upgrade stacks are returned intact, including components,
            // before the lower-tier backpack and materials; a full network falls back to inventory/the floor.
            if (mode == SalvageResolver.Mode.UNCRAFT && !automated && player != null) {
                for (ItemStack contents : vstorage.compat.sophisticated.SophisticatedSupport.emptySalvageBackpack(taken))
                    give(level, data, network, from, ItemResource.of(contents), contents.getCount(), player);
            }
            consumed++;
            for (SalvageYield yield : outcome.everything()) {
                give(level, data, network, from, yield.resource(), yield.amount(), automated ? null : player);
            }
        }

        return new Result(consumed, refused);
    }

    /**
     * Takes exactly one of the resource, from the network or from the player.
     *
     * <p>The reserve is always respected. §5.3 lets a player override a reserve with a confirmation, but that
     * confirmation is about withdrawing items to use; salvaging the last of a reserved item is not a thing to
     * offer a shortcut for.
     */
    private static ItemStack take(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            BlockPos from,
            ItemResource resource,
            @Nullable ServerPlayer player) {
        if (data.statusOf(network) == NetworkStatus.ACTIVE
                && NetworkRouter.extract(level, data, network, resource, 1, from.asLong(), true, false).moved()
                        > 0) {
            return resource.toStack(1);
        }
        return player != null ? takeFromPlayer(player, resource) : ItemStack.EMPTY;
    }

    /** One from the player's inventory, matching item and components. */
    private static ItemStack takeFromPlayer(ServerPlayer player, ItemResource resource) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty() && resource.matches(stack)) {
                ItemStack taken = stack.split(1);
                if (stack.isEmpty()) {
                    player.getInventory().setItem(slot, ItemStack.EMPTY);
                }
                return taken;
            }
        }
        return ItemStack.EMPTY;
    }

    /**
     * Delivers a yield: network, then player, then the floor (§4.14).
     *
     * <p>§4.14 says results go to the network "or to your inventory if the bench is offline", and the fall-through
     * is written as a chain rather than as a check of whether the bench is online, because those are not the same
     * condition: a network that is online and simply full needs the same answer.
     */
    private static void give(
            ServerLevel level,
            NetworkGraphData data,
            int network,
            BlockPos from,
            ItemResource resource,
            int amount,
            @Nullable ServerPlayer player) {
        int remaining = amount;
        if (remaining <= 0 || resource.isEmpty()) {
            return;
        }

        if (data.statusOf(network) == NetworkStatus.ACTIVE) {
            NetworkRouter.Result inserted = NetworkRouter.insert(level, data, network, resource, remaining, false, false);
            remaining -= inserted.moved() + inserted.voided();
        }
        if (remaining <= 0) {
            return;
        }

        if (player != null) {
            while (remaining > 0) {
                int stackSize = Math.min(remaining, resource.getMaxStackSize());
                ItemStack stack = resource.toStack(stackSize);
                player.getInventory().add(stack);
                // What is left in the stack is what would not fit. A full inventory places nothing, and that is
                // the loop's exit rather than a separate check.
                int placed = stackSize - stack.getCount();
                if (placed <= 0) {
                    break;
                }
                remaining -= placed;
            }
        }

        while (remaining > 0) {
            int stackSize = Math.min(remaining, resource.getMaxStackSize());
            Containers.dropItemStack(
                    level, from.getX() + 0.5, from.getY() + 1.0, from.getZ() + 0.5, resource.toStack(stackSize));
            remaining -= stackSize;
        }
    }
}
