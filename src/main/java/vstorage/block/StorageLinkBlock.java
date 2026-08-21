package vstorage.block;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.config.VSConfig;
import vstorage.network.NetworkGraphData;
import vstorage.network.PlacementNotices;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.NodeKind;

/**
 * Storage Link — one per cluster, and the block that puts real containers on the network (OVERVIEW §4.2).
 *
 * <p>It adopts the <em>whole</em> cluster it is placed against, not the single container it touches: touching
 * containers are already one mass (§3.1), so a link on a forty-chest wall networks all forty. Nothing about
 * that is configured on the block — priorities, filters and mode are all edited in the Hub screen (§6), which
 * is why this class holds no settings.
 *
 * <p>The cluster itself is never stored here. It is derived on demand from the world and cached with a dirty
 * flag, keyed by this block's position, so the cluster can grow and shrink as you build without the link
 * needing to notice (§10).
 */
public class StorageLinkBlock extends NetworkNodeBlock {
    public StorageLinkBlock(Properties properties) {
        super(NodeKind.LINK, properties);
    }

    /**
     * OVERVIEW §11 — the in-world hints. A link that adopted nothing, or one on a network with no hub, is the
     * single most likely way to be confused by this mod, so it says so at the moment it happens rather than
     * leaving you to wonder why the terminal is empty.
     */
    @Override
    public void setPlacedBy(
            Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel serverLevel) || !(placer instanceof ServerPlayer player)) {
            return;
        }

        // Queued rather than answered: this runs in the same tick the placement was queued in, so the graph
        // here still predates the block in the player's hand (see PlacementNotices).
        NetworkGraphData.get(serverLevel).notices().queue(player, pos, PlacementNotices.Kind.LINK);
    }

    /** An actionbar line: present enough to read while building, gone before it becomes noise. */
    static void hint(ServerPlayer player, String translationKey) {
        player.sendSystemMessage(Component.translatable(translationKey), true);
    }
}
