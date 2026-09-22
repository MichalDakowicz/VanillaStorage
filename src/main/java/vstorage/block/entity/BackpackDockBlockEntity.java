package vstorage.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStackResourceHandler;
import org.jspecify.annotations.Nullable;
import vstorage.registry.VSBlockEntities;
import vstorage.registry.VSTags;
import vstorage.settings.ItemFilter;

/**
 * The one docked container item, and the stock list that fills it (OVERVIEW §4.9).
 *
 * <p><b>The dock is a container, not a network node.</b> What it exposes as its own item handler is the
 * <em>docked item's</em> handler, so the pack's slots are the pack's slots and the network reads them exactly as
 * it reads a chest's — the Storage Link that adopted the wall adopts this too, and
 * {@code vstorage:priority/dock} defaults it to −20/−20 so it is never a dump target (§5.5). Nothing here
 * copies, mirrors or caches the contents: a second copy of a pack's inventory is a second thing that can be
 * wrong about it.
 *
 * <p><b>Open-ended by rule, like the Tool Link (§4.10).</b> §4.9 names Sophisticated backpacks, but the thing
 * that makes a backpack dockable is that its <em>item</em> exposes an item handler
 * ({@link Capabilities.Item#ITEM}) — so Sophisticated's packs work with no compatibility patch, vanilla shulker
 * boxes and bundles work with no third-party mod installed at all, and any modded container item works the day
 * it ships. {@code vstorage:undockable} is the exception list rather than the allow list, for the same reason
 * {@code vstorage:unlinkable_stations} is.
 *
 * <p><b>Capacity one, deliberately.</b> An item-access handler multiplies its contents by the number of items
 * in the accessed slot ({@code ItemAccessResourceHandler#getAmountAsLong}), so two stacked packs in one slot
 * would report twice the contents of one and routing would act on a number that is not true. §4.9 says one
 * backpack; the slot enforces it, and the arithmetic trap goes away with it.
 */
public class BackpackDockBlockEntity extends BlockEntity {
    private ItemStack docked = ItemStack.EMPTY;

    /** §4.9 — the "stock from network" list, written with a Config Card. Empty means the dock does nothing. */
    private ItemFilter stockFilter = ItemFilter.NONE;

    /**
     * The dock's own single slot, as a handler, so the docked item can be addressed through an
     * {@link ItemAccess} — which is what lets writes into the pack land back in its data component instead of
     * in a copy of the stack.
     */
    private final DockSlot slot = new DockSlot();

    public BackpackDockBlockEntity(BlockPos pos, BlockState state) {
        super(VSBlockEntities.BACKPACK_DOCK.get(), pos, state);
    }

    /**
     * Whether this item may be docked at all.
     *
     * <p>The whole of the rule, in one place, so the gesture on the block and anything that asks later cannot
     * disagree. A copy is passed to {@link ItemAccess#forStack} because that access mutates what it is given,
     * and this method is a question rather than an action.
     */
    public static boolean accepts(ItemStack stack) {
        if (stack.isEmpty() || stack.is(VSTags.Items.UNDOCKABLE)) {
            return false;
        }
        return ItemAccess.forStack(stack.copy()).getCapability(Capabilities.Item.ITEM) != null;
    }

    public ItemStack docked() {
        return this.docked;
    }

    public boolean isEmpty() {
        return this.docked.isEmpty();
    }

    public ItemFilter stockFilter() {
        return this.stockFilter;
    }

    public void setStockFilter(ItemFilter filter) {
        this.stockFilter = filter;
        this.setChanged();
    }

    /**
     * Docks one item, and returns whether it went in.
     *
     * <p>One item, not the stack: the dock holds a single pack (§4.9), and a player holding several should keep
     * the rest.
     */
    public boolean dock(ItemStack from) {
        if (!this.docked.isEmpty() || !accepts(from)) {
            return false;
        }
        this.docked = from.split(1);
        this.changed();
        return true;
    }

    /** Takes the docked item back out, empty stack if there was none. */
    public ItemStack undock() {
        if (this.docked.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = this.docked;
        this.docked = ItemStack.EMPTY;
        this.changed();
        return taken;
    }

    /**
     * The docked item's inventory, or {@code null} when nothing is docked.
     *
     * <p>Resolved through the dock's own slot rather than from a bare stack, so an insert reaches the pack's
     * data component and the change is saved with this block entity.
     */
    public @Nullable ResourceHandler<ItemResource> contents() {
        if (this.docked.isEmpty()) {
            return null;
        }
        return ItemAccess.forHandlerIndexStrict(this.slot, 0).getCapability(Capabilities.Item.ITEM);
    }

    /**
     * Says the docked item changed identity.
     *
     * <p>{@link #invalidateCapabilities} is the load-bearing half: NeoForge caches the handler this block
     * entity returned until it is told not to, and a handler resolved for the pack that <em>was</em> here
     * reports the contents of a component the new item does not have. The index is told separately, through
     * {@code onContainerChanged}, by the block — this class has no business knowing about the graph.
     */
    private void changed() {
        this.setChanged();
        this.invalidateCapabilities();
        // §4.9 — and the client, because the dock draws the pack it is holding (see BackpackDockRenderer).
        // setChanged alone marks the chunk for saving and tells nobody; without this a docked pack appeared
        // only after something else in the section forced a block update, which is the same class of mistake
        // the facade sync made in round 4.
        if (this.level != null && !this.level.isClientSide()) {
            this.level.sendBlockUpdated(
                    this.worldPosition,
                    this.getBlockState(),
                    this.getBlockState(),
                    net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    /**
     * The renderer draws from the block entity, so the client needs to know what is docked (§4.9).
     *
     * <p>The whole custom tag rather than a bespoke one: the only other thing in it is the stock filter, which
     * is a handful of item ids and changes about as often as a player edits it. Sending a second, narrower
     * packet shape to save that would be a second thing to keep in step for no measurable gain.
     */
    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener>
            getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(
            net.minecraft.core.HolderLookup.Provider registries) {
        return this.saveCustomOnly(registries);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!this.docked.isEmpty()) {
            output.store("docked", ItemStack.CODEC, this.docked);
        }
        output.store("stock_filter", ItemFilter.CODEC, this.stockFilter);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.docked = input.read("docked", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        this.stockFilter = input.read("stock_filter", ItemFilter.CODEC).orElse(ItemFilter.NONE);
    }

    /**
     * The dock's single slot.
     *
     * <p>{@code isValid} repeats the docking rule so that the slot cannot be filled with something the gesture
     * would have refused, even though nothing outside this class can currently reach it. One rule, one answer,
     * whichever way in is found later.
     */
    private final class DockSlot extends ItemStackResourceHandler {
        @Override
        protected ItemStack getStack() {
            return BackpackDockBlockEntity.this.docked;
        }

        @Override
        protected void setStack(ItemStack stack) {
            BackpackDockBlockEntity.this.docked = stack;
        }

        @Override
        protected boolean isValid(ItemResource resource) {
            return accepts(resource.toStack(1));
        }

        @Override
        protected int getCapacity(ItemResource resource) {
            return 1;
        }

        /**
         * A committed write, which for this slot means items moved <em>inside</em> the docked pack.
         *
         * <p>Deliberately not {@link BackpackDockBlockEntity#changed()}: filling a pack replaces its stack with
         * one carrying a new component, but never with a different item, and the handler resolved from this slot
         * reads the component live. Invalidating the capability on every item moved would throw away a valid
         * handler in the middle of the operation that is using it.
         */
        @Override
        protected void onRootCommit(ItemStack originalState) {
            BackpackDockBlockEntity.this.setChanged();
        }
    }
}
