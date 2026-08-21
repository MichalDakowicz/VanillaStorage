package vstorage.block;

import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.NetworkHubBlockEntity;
import vstorage.network.NetworkGraphData;
import vstorage.network.PlacementNotices;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.NodeKind;
import vstorage.network.graph.PackedPos;

/**
 * Network Hub — the anchor, and the only configuration surface (OVERVIEW §4.1, §6).
 *
 * <p>Exactly one per network. No hub and the graph is inert; two hubs and both flag a conflict and neither
 * works. That refusal is deliberate: a storage network that half-works after you accidentally bridged two of
 * them is far worse to diagnose than one that says what is wrong (§3.3).
 *
 * <p>Placing a second hub onto an existing network is the moment the mistake is made, so it is the moment the
 * player is told — in chat, with both positions, not as a silent state to be discovered later.
 */
public class NetworkHubBlock extends NetworkNodeBlock implements EntityBlock {
    public NetworkHubBlock(Properties properties) {
        super(NodeKind.HUB, properties);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NetworkHubBlockEntity(pos, state);
    }

    /**
     * Opens the configuration screen (OVERVIEW §6) — the only place anything in this mod is configured.
     *
     * <p>A conflicted network still opens the screen, which then says so and edits nothing: there is no
     * sensible answer to "which of these two hubs owns the settings", but the place to say that is the screen
     * the player just opened, not an actionbar line behind it. Every edit path is refused server-side while the
     * conflict stands, so an open screen cannot half-configure a network that has no single owner.
     */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }

        if (level.getBlockEntity(pos) instanceof NetworkHubBlockEntity hub) {
            serverPlayer.openMenu(hub, pos);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    @Override
    public void setPlacedBy(
            Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel serverLevel) || !(placer instanceof ServerPlayer player)) {
            return;
        }

        NetworkGraphData.get(serverLevel).notices().queue(player, pos, PlacementNotices.Kind.HUB);
    }

    /** Names every hub in the conflict, because there is no basis for picking one of them as the real owner. */
    private static void warnConflict(ServerPlayer player, NetworkGraphData data, int network) {
        LongList hubs = data.wiring().conflictingHubs(network);
        StringBuilder positions = new StringBuilder();
        for (int i = 0; i < hubs.size(); i++) {
            if (i > 0) {
                positions.append(", ");
            }
            positions.append(PackedPos.toShortString(hubs.getLong(i)));
        }
        player.sendSystemMessage(
                Component.translatable("warning.vstorage.hub_conflict", hubs.size(), positions.toString())
                        .withStyle(ChatFormatting.RED),
                false);
    }

    /**
     * A plain right-click here does this block's job; painting it needs the Tuner in hand.
     *
     * <p>See {@link NetworkNodeBlock#cosmeticsUnlocked}: carrying building blocks past your own network should
     * not repaint it, and reaching a screen should not depend on having empty hands.
     */
    @Override
    protected boolean cosmeticsUnlocked(net.minecraft.world.entity.player.Player player) {
        return holdingTuner(player);
    }

}
