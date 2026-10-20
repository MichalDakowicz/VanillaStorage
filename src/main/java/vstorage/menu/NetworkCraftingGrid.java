package vstorage.menu;

import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.network.NetworkGraphData;
import vstorage.settings.TerminalGeometry;
import vstorage.routing.NetworkRouter;

/**
 * The Crafting Terminal's 3×3, and the two things that make it "backed by the network" (OVERVIEW §4.5).
 *
 * <p><b>The grid holds real items.</b> It is a crafting table, not a pattern editor: what you see in the nine
 * slots is what will be consumed, which is the only version of this a player can reason about. What the network
 * adds is <em>refilling</em>:
 *
 * <ul>
 *   <li><b>After every craft, each emptied slot is topped back up from the network.</b> That is what turns one
 *       craft into a repeatable one — pull an iron ingot in once and the grid keeps finding more — and it is
 *       done per slot rather than per recipe so a recipe with two different ingredients refills both.</li>
 *   <li><b>Shift-click crafts one output stack; shift-double-click crafts to the material limit</b> (§4.5), using one
 *       craft in a loop with the refill in between. Bounded by how much the player can carry and by a hard
 *       iteration cap, because "to the limit" against a network holding a million logs is not a thing a server
 *       should do inside one click.</li>
 * </ul>
 *
 * <p><b>The grid keeps what is in it when the screen closes.</b> It used to tip everything back into the
 * network, on the grounds that a workbench is not a chest. That reasoning is fine and the behaviour was still
 * wrong: half a recipe laid out is work in progress, and closing the screen to fetch the ninth ingredient threw
 * away the eight already placed. The nine stacks now go to the block entity and come back when it is reopened;
 * {@link #clearToNetwork} is the button for when you really did want them back on the shelf, and breaking the
 * block drops them. A wireless terminal has no block to remember with, so it keeps the old behaviour — which is
 * also the only safe answer there.
 */
public final class NetworkCraftingGrid {
    /** How much taller a terminal is for having a crafting grid: the header, the well and three rows. */
    public static final int BLOCK_HEIGHT = TerminalGeometry.CRAFT_BLOCK_HEIGHT;

    /**
     * The result slot's column, measured from the 3×3's left edge.
     *
     * <p>Far enough right that it reads as an output rather than as a tenth input, and past the two small
     * buttons and the long arrow that now sit between the two — the arrow is what makes the gap mean
     * "and this comes out" instead of "and here is another grid".
     */
    private static final int RESULT_OFFSET_X = 3 * 18 + 46;

    /** Where the Refill and Clear buttons go: immediately right of the 3×3, stacked. */
    public static final int GRID_BUTTONS_OFFSET_X = 3 * 18 + 2;

    /** The long arrow between the 3×3's buttons and the result slot. */
    public static final int ARROW_OFFSET_X = 3 * 18 + 20;

    public static final int ARROW_WIDTH = 22;

    /**
     * The most crafts one shift-click may perform.
     *
     * <p>A cap rather than "until the materials run out", because the materials are a whole network: a shift
     * click against a million logs would be a million crafts inside one packet handler. Sixty-four crafts is
     * more than a stack of most results, which is what a player actually means by "craft as many as you can".
     */

    private static final int MAX_BULK_CRAFTS = 64;

    private final TerminalMenu menu;
    private final Player player;
    private final TransientCraftingContainer craftSlots;
    private final ResultContainer resultSlots = new ResultContainer();

    private final int firstGridSlot;
    private final int resultSlot;

    /**
     * Whether the client has been told this menu exists yet.
     *
     * <p>{@link #recipeChanged} pushes an explicit slot packet, and a packet naming a container the client has
     * not been given the open-screen packet for is a packet about nothing. The saved grid is written into the
     * slots inside the menu's constructor — which is before {@code openMenu} has sent anything — so the
     * result is resolved on the first broadcast instead. Everything after that is an ordinary edit.
     */
    private boolean live;

    NetworkCraftingGrid(TerminalMenu menu, Player player, int top) {
        this.menu = menu;
        this.player = player;
        this.craftSlots = new TransientCraftingContainer(menu, 3, 3);

        this.firstGridSlot = menu.slots.size();
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                menu.addCraftSlot(new Slot(
                        this.craftSlots,
                        row * 3 + column,
                        TerminalMenu.GRID_LEFT + column * 18,
                        top + row * 18) {
                    @Override
                    public boolean isActive() {
                        return NetworkCraftingGrid.this.menu.inlineStation() == null;
                    }
                });
            }
        }

        this.resultSlot = menu.slots.size();
        menu.addCraftSlot(new NetworkResultSlot(
                player,
                this.craftSlots,
                this.resultSlots,
                TerminalMenu.GRID_LEFT + RESULT_OFFSET_X,
                top + 18));
    }

    // ------------------------------------------------------------------ ranges

    /** Whether a menu slot index is one of the nine inputs. */
    public boolean isGridSlot(int index) {
        return index >= this.firstGridSlot && index < this.firstGridSlot + 9;
    }

    public boolean isResultSlot(int index) {
        return index == this.resultSlot;
    }

    public int firstGridSlot() {
        return this.firstGridSlot;
    }

    // ------------------------------------------------------------------ recipe

    /**
     * Re-resolves the recipe and writes the result slot.
     *
     * <p>Deliberately the same shape as vanilla's {@code CraftingMenu.slotChangedCraftingGrid}, including the
     * explicit slot packet: the result slot's contents are decided on the server and pushed, because the client
     * has no recipe manager answer it is allowed to trust.
     */
    public void recipeChanged(ServerLevel level) {
        if (!this.live || !(this.player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        CraftingInput input = this.craftSlots.asCraftInput();
        ItemStack result = ItemStack.EMPTY;
        RecipeHolder<CraftingRecipe> holder = level.recipeAccess()
                .getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElse(null);
        if (holder != null && this.resultSlots.setRecipeUsed(serverPlayer, holder)) {
            ItemStack assembled = holder.value().assemble(input);
            if (assembled.isItemEnabled(level.enabledFeatures())) {
                result = assembled;
            }
        }

        this.resultSlots.setItem(0, result);
        this.menu.setRemoteSlot(this.resultSlot, result);
        serverPlayer.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket(
                this.menu.containerId, this.menu.incrementStateId(), this.resultSlot, result));
    }

    public boolean hasResult() {
        return !this.resultSlots.getItem(0).isEmpty();
    }

    // ------------------------------------------------------------- the network

    /**
     * Tops every partly-emptied input slot back up from the network.
     *
     * <p>One item at a time per slot, and only into a slot that still holds something: a slot the player emptied
     * deliberately should stay empty, and a slot that is down to its last ingredient is the one a repeated craft
     * needs refilled. A slot the craft cleared entirely is refilled from what it <em>was</em>, which is why the
     * caller hands over the grid as it looked before the craft.
     */
    public void refillFromNetwork(ServerLevel level, NetworkGraphData data, int network, NonNullList<ItemStack> before) {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack previous = before.get(slot);
            if (previous.isEmpty()) {
                continue;
            }
            ItemStack now = this.craftSlots.getItem(slot);
            if (!now.isEmpty() && !ItemStack.isSameItemSameComponents(now, previous)) {
                // The craft left a container item behind — an empty bucket, a bottle. Not ours to replace.
                continue;
            }
            if (now.getCount() >= previous.getCount()) {
                continue;
            }

            int wanted = previous.getCount() - now.getCount();
            ItemResource resource = ItemResource.of(previous);
            // Automation-style respect for the reserve is wrong here: this is a player crafting, and §5.3 says a
            // player may always spend a reserve. It is the planner's automated jobs that have to ask.
            NetworkRouter.Result taken = NetworkRouter.extract(
                    level, data, network, resource, wanted, this.menu.pos().asLong(), false, false);
            if (taken.moved() <= 0) {
                continue;
            }
            this.craftSlots.setItem(
                    slot,
                    now.isEmpty()
                            ? resource.toStack(taken.moved())
                            : now.copyWithCount(now.getCount() + taken.moved()));
        }
    }

    /**
     * Tops every occupied input slot up to a full stack from the network — the Refill button (§4.5).
     *
     * <p>A different verb from {@link #refillFromNetwork}, which restores a grid to what it held before a
     * craft. This one asks for more than there ever was, and it exists for the gesture the reference screen
     * puts next to Clear: you have laid out a recipe with one of each and you want to shift-craft it forty
     * times, and the alternative is dragging each ingredient in from the grid by hand.
     *
     * <p>Only occupied slots, for the reason the automatic refill gives: an empty slot is a slot the player
     * emptied deliberately, and filling it would rewrite their pattern rather than stock it.
     *
     * <p>A player spending a reserve is allowed (§5.3) — it is the planner's automated jobs that have to ask.
     */
    public void topUpFromNetwork(ServerLevel level, NetworkGraphData data, int network) {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack now = this.craftSlots.getItem(slot);
            if (now.isEmpty()) {
                continue;
            }
            int wanted = now.getMaxStackSize() - now.getCount();
            if (wanted <= 0) {
                continue;
            }
            NetworkRouter.Result taken = NetworkRouter.extract(
                    level,
                    data,
                    network,
                    ItemResource.of(now),
                    wanted,
                    this.menu.pos().asLong(),
                    false,
                    false);
            if (taken.moved() > 0) {
                this.craftSlots.setItem(slot, now.copyWithCount(now.getCount() + taken.moved()));
            }
        }
    }

    /** The grid as it stands, for handing to {@link #refillFromNetwork} after a craft has changed it. */
    public NonNullList<ItemStack> snapshot() {
        NonNullList<ItemStack> copy = NonNullList.withSize(9, ItemStack.EMPTY);
        for (int slot = 0; slot < 9; slot++) {
            copy.set(slot, this.craftSlots.getItem(slot).copy());
        }
        return copy;
    }

    /**
     * Crafts one output stack, or a bounded maximum for shift-double-click (§4.5).
     *
     * <p>Each iteration is one ordinary craft — the same {@code ResultSlot#onTake} path a single click takes,
     * so remainders, {@code onCraftedBy} and the recipe-unlock bookkeeping cannot drift between the two — with
     * a refill in between. The original limit counted recipe runs, so a four-plank recipe crafted four stacks
     * on one shift-click. The shared limit counts output items and never splits a recipe across gestures.
     *
     * @return how many crafts happened
     */
    public int craftBulk(ServerLevel level, NetworkGraphData data, int network, boolean maximum) {
        ItemStack expected = this.resultSlots.getItem(0).copy();
        int limit = vstorage.crafting.ShiftCrafting.limit(expected.getCount(), expected.getMaxStackSize(), maximum);
        int crafted = 0;
        for (int iteration = 0; iteration < limit; iteration++) {
            if (!this.hasResult() || !ItemStack.isSameItemSameComponents(expected, this.resultSlots.getItem(0))) {
                break;
            }

            ItemStack result = this.resultSlots.getItem(0).copy();
            // Room is checked before the craft, not after the add. Vanilla's Inventory#add reports "something
            // went in" and keeps the remainder in the stack it was handed, so adding first and breaking on a
            // false answer both stopped early *and* silently dropped whatever did not fit. Asking first means
            // a shift-click crafts every set that actually fits and stops cleanly at the one that does not,
            // which is what the third round asked for.
            if (!this.hasRoomFor(result)) {
                break;
            }
            this.player.getInventory().add(result.copy());

            Slot slot = this.menu.slots.get(this.resultSlot);
            NonNullList<ItemStack> before = this.snapshot();
            this.resultSlots.removeItemNoUpdate(0);
            slot.onTake(this.player, result);
            this.refillFromNetwork(level, data, network, before);
            this.recipeChanged(level);
            crafted++;
        }
        return crafted;
    }

    /**
     * Whether the player's pack could take a whole stack of this result.
     *
     * <p>Counted rather than attempted, because attempting is destructive: the only honest way to ask vanilla
     * "would this fit" is to work it out. Creative players always have room, which is vanilla's own rule for
     * {@code Inventory#add} and not a special case of ours.
     */
    private boolean hasRoomFor(ItemStack result) {
        if (result.isEmpty() || this.player.hasInfiniteMaterials()) {
            return true;
        }

        var inventory = this.player.getInventory();
        int room = 0;
        for (int slot = 0; slot < inventory.getContainerSize() && room < result.getCount(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty()) {
                room += result.getMaxStackSize();
            } else if (ItemStack.isSameItemSameComponents(stack, result) && result.isStackable()) {
                room += Math.max(0, stack.getMaxStackSize() - stack.getCount());
            }
        }
        return room >= result.getCount();
    }

    /**
     * Empties the grid when the screen closes: into the network, then the player, then the floor.
     *
     * <p>Vanilla's {@code clearContainer} drops a crafting table's contents on the ground. A terminal has a
     * network right there, and the items came out of it as often as not, so putting them back is both tidier
     * and what a player expects.
     */
    public void returnContents(@Nullable ServerLevel level, @Nullable NetworkGraphData data, int network) {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = this.craftSlots.removeItemNoUpdate(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (level != null && data != null) {
                NetworkRouter.Result result = NetworkRouter.insert(
                        level, data, network, ItemResource.of(stack), stack.getCount(), false);
                int consumed = result.moved() + result.voided();
                stack = stack.copyWithCount(stack.getCount() - consumed);
            }
            if (!stack.isEmpty() && !this.player.getInventory().add(stack)) {
                this.player.drop(stack, false);
            }
        }
        this.resultSlots.clearContent();
    }

    /** The grid, for a JEI transfer handler that has to write into it. */
    public Container inputs() {
        return this.craftSlots;
    }

    /**
     * Loads a saved grid back into the slots, and resolves whatever recipe it makes.
     *
     * <p>Called once as the menu opens. The result slot has to be re-resolved rather than left empty: the
     * player closed the screen on a finished recipe and expects to find it finished.
     */
    public void loadFrom(NonNullList<ItemStack> saved) {
        for (int slot = 0; slot < 9 && slot < saved.size(); slot++) {
            this.craftSlots.setItem(slot, saved.get(slot).copy());
        }
    }

    /**
     * The client now has this menu, so the result slot can be written.
     *
     * <p>Called from every broadcast and does its work on the first one only. It has to be a one-shot: the
     * broadcast runs every tick, and re-pushing the result slot every tick would be a packet per tick per open
     * crafting terminal for no change at all.
     */
    public void markLive(ServerLevel level) {
        if (this.live) {
            return;
        }
        this.live = true;
        this.recipeChanged(level);
    }

    /**
     * Empties the slots without giving the items anywhere.
     *
     * <p>Only correct after {@code storeGrid} has copied them onto the block: the items still exist, they are
     * just the block's now. Called on close so the transient container does not also hand them to the player.
     */
    public void forget() {
        for (int slot = 0; slot < 9; slot++) {
            this.craftSlots.setItem(slot, ItemStack.EMPTY);
        }
        this.resultSlots.clearContent();
    }

    /**
     * Tips the grid into the network on demand — the Clear button (§4.5).
     *
     * <p>The same route the close used to take: network first, the player second, the floor only if both refuse
     * (§5.6). It is a button rather than a gesture because it is destructive to a laid-out recipe, and one
     * labelled cross is easier to not press by accident than a modifier is.
     *
     * @return true when anything moved, which is what the caller turns into a sound
     */
    public boolean clearToNetwork(ServerLevel level, NetworkGraphData data, int network) {
        boolean moved = false;
        for (int slot = 0; slot < 9; slot++) {
            if (!this.craftSlots.getItem(slot).isEmpty()) {
                moved = true;
            }
        }
        if (!moved) {
            return false;
        }
        this.returnContents(level, data, network);
        this.recipeChanged(level);
        return true;
    }

    // -------------------------------------------------------- recipe transfer

    /**
     * Replaces the grid for a JEI recipe transfer (§9.3), reusing its existing inputs before borrowing items.
     *
     * <p><b>Whole sets or nothing.</b> The old grid remains live until a complete replacement is staged. A
     * failed round restores every borrowed item to its source; a successful transfer returns unused old inputs
     * to the network (§5.6). Previously this only appended into compatible occupied cells, so switching recipes
     * retained unrelated ingredients and could never rearrange the items already visible in the grid.
     *
     * @param wanted nine entries in row-major order, {@link ItemResource#EMPTY} where the recipe is blank
     * @param sets   how many sets to try for. One for an ordinary transfer, more for shift-transfer
     * @return how many complete sets were placed
     */
    public int fillForTransfer(
            ServerLevel level, NetworkGraphData data, int network, java.util.List<ItemResource> wanted, int sets) {
        if (wanted.size() != 9 || wanted.stream().allMatch(ItemResource::isEmpty)) return 0;
        NonNullList<ItemStack> remaining = this.snapshot();
        NonNullList<ItemStack> prepared = NonNullList.withSize(9, ItemStack.EMPTY);
        int placed = 0;
        for (int round = 0; round < Math.min(sets, MAX_BULK_CRAFTS); round++) {
            java.util.List<Taken> taken = new java.util.ArrayList<>(9);
            boolean complete = true;

            for (int slot = 0; slot < 9 && complete; slot++) {
                ItemResource resource = wanted.get(slot);
                if (resource.isEmpty()) {
                    continue;
                }
                if (prepared.get(slot).getCount() >= resource.toStack(1).getMaxStackSize()) {
                    complete = false;
                    break;
                }
                Taken source = this.takeOne(level, data, network, resource, remaining);
                if (source == null) {
                    complete = false;
                } else {
                    taken.add(source);
                }
            }

            if (!complete) {
                this.undo(level, data, network, remaining, taken);
                break;
            }
            for (int slot = 0; slot < 9; slot++) {
                ItemResource resource = wanted.get(slot);
                if (!resource.isEmpty()) prepared.set(slot, resource.toStack(round + 1));
            }
            placed++;
        }

        if (placed > 0) {
            for (int slot = 0; slot < 9; slot++) this.craftSlots.setItem(slot, prepared.get(slot));
            for (ItemStack stack : remaining) this.returnStack(level, data, network, stack);
            this.recipeChanged(level);
        }
        return placed;
    }

    /** Where one transferred item came from, so an incomplete round can be put back where it was. */
    private record Taken(ItemResource resource, int oldSlot, @Nullable Slot source) {}

    private @Nullable Taken takeOne(ServerLevel level, NetworkGraphData data, int network,
            ItemResource resource, NonNullList<ItemStack> remaining) {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = remaining.get(slot);
            if (!stack.isEmpty() && resource.matches(stack)) {
                stack.shrink(1);
                return new Taken(resource, slot, null);
            }
        }
        for (Slot slot : this.menu.slots) {
            if (slot.container == this.player.getInventory() && slot.mayPickup(this.player)
                    && !slot.getItem().isEmpty() && resource.matches(slot.getItem())) {
                ItemStack removed = slot.remove(1);
                if (!removed.isEmpty()) {
                    slot.setChanged();
                    return new Taken(resource, -1, slot);
                }
            }
        }
        // A player crafting may always spend a reserve (§5.3); automated jobs are the path that must ask.
        return NetworkRouter.extract(level, data, network, resource, 1, this.menu.pos().asLong(), false, false)
                .moved() == 1 ? new Taken(resource, -1, null) : null;
    }

    /** Rolls one incomplete round back to where each item came from. */
    private void undo(ServerLevel level, NetworkGraphData data, int network,
            NonNullList<ItemStack> remaining, java.util.List<Taken> taken) {
        for (Taken entry : taken) {
            if (entry.oldSlot() >= 0) {
                ItemStack stack = remaining.get(entry.oldSlot());
                remaining.set(entry.oldSlot(), entry.resource().toStack(stack.getCount() + 1));
            } else if (entry.source() != null) {
                Slot slot = entry.source();
                slot.set(entry.resource().toStack(slot.getItem().getCount() + 1));
            } else {
                this.returnStack(level, data, network, entry.resource().toStack(1));
            }
        }
    }

    private void returnStack(ServerLevel level, NetworkGraphData data, int network, ItemStack stack) {
        if (stack.isEmpty()) return;
        NetworkRouter.Result back = NetworkRouter.insert(level, data, network,
                ItemResource.of(stack), stack.getCount(), false, false);
        stack.shrink(back.moved() + back.voided());
        // Both the network and inventory refused this already-owned remainder; the floor preserves it (§5.6).
        if (!stack.isEmpty() && !this.player.getInventory().add(stack)) this.player.drop(stack, false);
    }

    /**
     * The result slot, which refills the grid from the network the moment a craft takes from it.
     *
     * <p>Subclassing {@link ResultSlot} rather than reimplementing it: everything about consuming the inputs,
     * returning container items and awarding the recipe is vanilla's, and only the refill afterwards is ours.
     */
    private final class NetworkResultSlot extends ResultSlot {
        private NetworkResultSlot(
                Player player, TransientCraftingContainer craftSlots, ResultContainer result, int x, int y) {
            super(player, craftSlots, result, 0, x, y);
        }

        @Override
        public boolean isActive() {
            return NetworkCraftingGrid.this.menu.inlineStation() == null;
        }

        @Override
        public void onTake(Player taker, ItemStack carried) {
            NonNullList<ItemStack> before = NetworkCraftingGrid.this.snapshot();
            super.onTake(taker, carried);

            ServerLevel level = NetworkCraftingGrid.this.menu.serverLevel();
            NetworkGraphData data = NetworkCraftingGrid.this.menu.data();
            if (level != null && data != null) {
                NetworkCraftingGrid.this.refillFromNetwork(
                        level, data, NetworkCraftingGrid.this.menu.network(), before);
            }
        }
    }
}
