package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vstorage.network.NetworkGraphData;
import vstorage.network.PlacementNotices;
import vstorage.network.graph.NodeKind;

/**
 * The Resonator — local wireless range (OVERVIEW §4.11).
 *
 * <p>A block with no block entity, no ticker, no screen and no settings. Its entire behaviour is <em>being on the
 * network at a position</em>, and {@code WirelessReach} reads that position out of the graph. That is why it is
 * its own {@link NodeKind#RESONATOR} rather than another access block: the graph already keeps a set per kind, so
 * "which emitters does this network have" is a set the mod maintains for free rather than a scan.
 *
 * <p><b>Resonators do not add up.</b> Several on one network cover more ground; none of them extends another's
 * radius. §4.11 prices wireless in build cost, and "cover the base you want covered" is a build problem with an
 * obvious answer — where stacking radii would make one corner of a base a puzzle about placement order.
 */
public class ResonatorBlock extends NetworkNodeBlock {
    public ResonatorBlock(Properties properties) {
        super(NodeKind.RESONATOR, properties);
    }

    /**
     * §11 — a Resonator placed onto nothing is the easiest mistake to make with it, because it looks identical
     * either way: there is no screen to open and find empty.
     */
    @Override
    public void setPlacedBy(
            Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel serverLevel) || !(placer instanceof ServerPlayer player)) {
            return;
        }
        NetworkGraphData.get(serverLevel).notices().queue(player, pos, PlacementNotices.Kind.TERMINAL);
    }
}
