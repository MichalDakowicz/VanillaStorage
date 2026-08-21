package vstorage.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.menu.HubMenu;
import vstorage.registry.VSBlockEntities;

/**
 * The hub's block entity, and the {@link MenuProvider} the configuration screen opens through.
 *
 * <p><b>It does not tick, and it does not hold the graph.</b> Topology is per-level saved data
 * ({@code NetworkGraphData}) because it has to survive chunk unloads, and the item index is derived. The
 * authored state a player cannot re-derive — per-cluster priorities, modes and filters (OVERVIEW §5.4) and the
 * item reserve table (§5.3) — lives beside the graph in that same saved data, keyed by link position and by
 * this hub's position respectively. One persistence surface is easier to keep correct than two, and cluster
 * settings must not depend on a hub existing: a chest wall configured before the hub was placed keeps its
 * configuration.
 */
public class NetworkHubBlockEntity extends BlockEntity implements MenuProvider {
    public NetworkHubBlockEntity(BlockPos pos, BlockState state) {
        super(VSBlockEntities.NETWORK_HUB.get(), pos, state);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.vstorage.network_hub");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new HubMenu(containerId, inventory, this.getBlockPos());
    }
}
