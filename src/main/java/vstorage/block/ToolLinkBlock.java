package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import vstorage.network.NetworkGraphData;
import vstorage.network.PlacementNotices;
import vstorage.network.graph.NodeKind;
import vstorage.station.StationLinks;

/**
 * The Tool Link — one adjacent workstation, reachable from every terminal on the network (OVERVIEW §4.10).
 *
 * <p><b>No block entity, and therefore no stored station.</b> Which block it has adopted is derived from the
 * world by {@link StationLinks} whenever anybody asks, for the same reason cluster membership is derived rather
 * than saved (§3.1): the adopted block is somebody else's — vanilla's, or another mod's — and a saved mirror of
 * it would eventually be wrong in a way nothing could correct. Deriving it also makes the 1:1 rules of §4.10
 * true by construction instead of by bookkeeping that has to be kept in step with the world.
 *
 * <p><b>Right-clicking asks what it adopted.</b> Like the Beacon Uplink, this block's whole behaviour is a fact
 * about its surroundings, and the mistake it invites — placed one block too far from the furnace, or beaten to
 * the furnace by another Tool Link — looks exactly like a working one. Nothing else on the block can say which
 * it is.
 */
public class ToolLinkBlock extends NetworkNodeBlock {
    public ToolLinkBlock(Properties properties) {
        super(NodeKind.STATION, properties);
    }

    /**
     * §11 — the two mistakes are placing it off the network and placing it beside nothing linkable, and both are
     * invisible on the block. The network half is the standard notice; the station half is answered here,
     * immediately, because it needs no graph and the answer would otherwise wait for a right-click.
     */
    @Override
    public void setPlacedBy(
            Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel serverLevel) || !(placer instanceof ServerPlayer player)) {
            return;
        }

        NetworkGraphData.get(serverLevel).notices().queue(player, pos, PlacementNotices.Kind.STATION);
    }

    /**
     * Reports the adopted station, or the lack of one.
     *
     * <p>Answered from the same call the terminal's list is built from, so the block and the screen cannot
     * disagree about which furnace this is.
     */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown()) {
            // Sneak still strips a facade, which is the base class's gesture and worth keeping uniform.
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }

        BlockPos station = StationLinks.stationOf(serverLevel, pos);
        if (station == null) {
            serverPlayer.sendSystemMessage(
                    Component.translatable("message.vstorage.tool_link.none"), true);
            return InteractionResult.SUCCESS_SERVER;
        }

        serverPlayer.sendSystemMessage(
                Component.translatable(
                        "message.vstorage.tool_link.adopted",
                        serverLevel.getBlockState(station).getBlock().getName(),
                        station.getX(),
                        station.getY(),
                        station.getZ()),
                true);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Banked experience comes back out when the block comes down (§4.10).
     *
     * <p>Orbs at the block rather than points into the breaker: the block can be broken by a creeper or by
     * somebody who never banked anything, so there is no player to hand them to. This is the same reasoning the
     * Crafting Terminal's grid follows — a block that holds something has to give it back when it is destroyed,
     * or the thing it holds becomes a way to lose what you earned.
     */
    @Override
    public net.minecraft.world.level.block.state.BlockState playerWillDestroy(
            Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel serverLevel) {
            vstorage.station.StationXp.dropOnBreak(serverLevel, pos);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /**
     * The other way a block leaves the world: an explosion, a piston, {@code /setblock}.
     *
     * <p>Both hooks are needed and neither is redundant — {@code playerWillDestroy} runs while the block is still
     * there for a player break, and this runs for everything else. Taking the bank is idempotent, so a break that
     * somehow fires both pays out once.
     */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        vstorage.station.StationXp.dropOnBreak(level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    /**
     * The Tool Link answers a plain right-click, so painting it needs the Tuner in hand — the same rule as every
     * other block of ours that does something when clicked (see {@link NetworkNodeBlock}).
     */
    @Override
    protected boolean cosmeticsUnlocked(Player player) {
        return holdingTuner(player);
    }
}
