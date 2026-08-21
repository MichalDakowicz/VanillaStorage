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
import vstorage.config.VSConfig;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NodeKind;

/**
 * The Beacon Uplink — whole-dimension wireless range, for as long as its beacon stands (OVERVIEW §4.11).
 *
 * <p>Like the Resonator, it has no block entity, no ticker, no screen and no settings: its behaviour is
 * <em>being on the network beside a beacon</em>. Unlike the Resonator, half of that is a fact about the world
 * that can stop being true without anybody touching the block, so the answer is cached and rechecked on a slow
 * timer by {@code UplinkTracker} rather than read when asked.
 *
 * <p><b>Right-clicking it says whether it is working.</b> There is nothing to configure, so the gesture is free,
 * and it is the one thing a player actually wants from this block: a beacon that has been built over is
 * invisible from where the uplink is, and "Uplink offline — beacon obstructed" turns a mystery into an errand.
 * §4.11 promises that sentence; without a way to ask for it, a player would only ever see it as the reason a
 * terminal refused to open.
 */
public class BeaconUplinkBlock extends NetworkNodeBlock {
    public BeaconUplinkBlock(Properties properties) {
        super(NodeKind.UPLINK, properties);
    }

    /**
     * §11 — the two mistakes this block invites are placing it off the network and placing it too far from the
     * beacon, and neither is visible on the block. The network half is the standard notice; the beacon half is
     * answered by the recheck that the placement schedules, and read by right-clicking.
     */
    @Override
    public void setPlacedBy(
            Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        // Due immediately rather than in a hundred ticks: a block that starts working five seconds after you
        // place it reads as a block that was broken and then fixed itself.
        NetworkGraphData.get(serverLevel).uplinks().recheckSoon(pos.asLong());
        if (placer instanceof ServerPlayer player) {
            NetworkGraphData.get(serverLevel)
                    .notices()
                    .queue(player, pos, vstorage.network.PlacementNotices.Kind.TERMINAL);
        }
    }

    /**
     * Reports the beacon, or the lack of one.
     *
     * <p>Reads the tracker rather than the world, deliberately: the whole point of the cache is that this
     * question has one answer per uplink per timer period, and a player-facing report that went and looked
     * would be able to disagree with the terminal that refused to open a moment earlier. The report is at most
     * {@code uplinkCheckInterval} ticks stale and it says the same thing the network believes.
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

        NetworkGraphData data = NetworkGraphData.get(serverLevel);
        BlockPos beacon = data.uplinks().beaconOf(pos.asLong());
        if (beacon != null) {
            serverPlayer.sendSystemMessage(
                    Component.translatable(
                            "message.vstorage.uplink.active", beacon.getX(), beacon.getY(), beacon.getZ()),
                    true);
        } else if (!VSConfig.SERVER.wirelessUnlimited.get()) {
            serverPlayer.sendSystemMessage(Component.translatable("message.vstorage.uplink.disabled"), true);
        } else {
            serverPlayer.sendSystemMessage(
                    Component.translatable(
                            "message.vstorage.uplink.offline", VSConfig.SERVER.uplinkRadius.get()),
                    true);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * The uplink has a use on a plain right-click, so painting it needs the Tuner in hand — the same rule as
     * every other block of ours that does something when clicked (see {@link NetworkNodeBlock}).
     */
    @Override
    protected boolean cosmeticsUnlocked(Player player) {
        return holdingTuner(player);
    }
}
