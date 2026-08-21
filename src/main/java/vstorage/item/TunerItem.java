package vstorage.item;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import vstorage.network.NetworkGraphData;
import vstorage.registry.VSTags;

/**
 * Tuner — the only handheld, and it holds no settings (OVERVIEW §4.12).
 *
 * <p>Everything configurable about a network lives in the Hub screen (§6), so this item exists to do the one
 * thing a screen cannot: point at a specific block in the world. Right now that means container exclusion
 * (§3.1) — marking a chest as "not part of any cluster", which is also the only per-container state the mod
 * saves. Its other jobs, revealing facades and outlining cluster bounds while held, are rendering work rather
 * than state.
 *
 * <p>Excluding a container does not just remove it from routing: it stops propagating adjacency, so an excluded
 * chest in the middle of a wall splits the wall into two clusters. That is the point — it is how you carve a
 * private chest out of a mass without moving it.
 */
public class TunerItem extends Item {
    public TunerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (!(context.getLevel() instanceof ServerLevel level) || !(player instanceof ServerPlayer serverPlayer)) {
            // Let the client swing; the server decides what actually happened.
            return InteractionResult.SUCCESS;
        }

        BlockPos pos = context.getClickedPos();
        BlockState state = level.getBlockState(pos);

        if (state.is(VSTags.Blocks.BLACKLISTED_CONTAINERS)) {
            say(serverPlayer, "hint.vstorage.tuner_container_blacklisted");
            return InteractionResult.FAIL;
        }
        if (!isContainer(level, pos, state)) {
            say(serverPlayer, "hint.vstorage.tuner_not_a_container");
            return InteractionResult.FAIL;
        }

        NetworkGraphData data = NetworkGraphData.get(level);
        boolean nowExcluded = !data.isExcluded(pos);
        data.setExcluded(pos, nowExcluded);

        say(serverPlayer, nowExcluded ? "hint.vstorage.tuner_excluded" : "hint.vstorage.tuner_included");
        level.playSound(
                null,
                pos,
                nowExcluded ? SoundEvents.ITEM_FRAME_REMOVE_ITEM : SoundEvents.ITEM_FRAME_ADD_ITEM,
                SoundSource.BLOCKS,
                0.6F,
                nowExcluded ? 0.8F : 1.2F);

        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Whether this block is something a cluster could contain at all. The rule matches the cluster scanner's:
     * the membership tag, or anything exposing an item handler (§3.1, §4.2). Refusing on anything else keeps
     * the Tuner from silently accumulating exclusions on blocks that were never candidates.
     */
    private static boolean isContainer(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.is(VSTags.Blocks.CLUSTER_MEMBERS)) {
            return true;
        }
        return level.getCapability(Capabilities.Item.BLOCK, pos, null) != null;
    }

    private static void say(ServerPlayer player, String translationKey) {
        player.sendSystemMessage(Component.translatable(translationKey), true);
    }
}
