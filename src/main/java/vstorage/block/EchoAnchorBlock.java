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
 * The Echo Anchor — lets an uplinked network be reached from another dimension (OVERVIEW §4.11).
 *
 * <p>The plainest block in the mod: no block entity, no ticker, no screen, no click behaviour, and nothing to
 * check about the world. Its whole contribution is <em>existing on a network</em>, and the tier arithmetic that
 * turns that into cross-dimension access lives in {@link vstorage.wireless.WirelessTier#granted} where it can be
 * unit-tested.
 *
 * <p><b>An anchor alone grants nothing.</b> It raises an uplink's reach from one dimension to all of them, so a
 * network with an anchor and no Beacon Uplink is exactly as wireless as one with neither. That is §4.11's table
 * read literally, and it is also the only reading that keeps the beacon as the real price of long range — an
 * anchor is four echo shards, and four echo shards should not buy what a hundred and sixty-four mineral blocks
 * buys. It is deliberately <em>not</em> reported as an error: a player who builds the anchor first has built
 * half of a working thing, and the terminal's own tier line already says which half is missing.
 */
public class EchoAnchorBlock extends NetworkNodeBlock {
    public EchoAnchorBlock(Properties properties) {
        super(NodeKind.ANCHOR, properties);
    }

    /** §11 — same as the Resonator: an anchor placed onto nothing looks identical to one that is working. */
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
