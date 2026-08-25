package vstorage.item;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import vstorage.block.CableBlock;
import vstorage.cosmetic.FaceMask;
import vstorage.cosmetic.FaceOverlay;
import vstorage.network.NetworkGraphData;
import vstorage.registry.VSTags;

/**
 * Tuner — the only handheld, and it holds no settings (OVERVIEW §4.12).
 *
 * <p>Everything configurable about a network lives in the Hub screen (§6), so this item exists to do the two
 * things a screen cannot, both of which are "point at a specific block in the world":
 *
 * <ul>
 *   <li><b>Container exclusion</b> (§3.1) — marking a chest as "not part of any cluster".</li>
 *   <li><b>Cutting a cable's connections</b> (§4.16) — the one thing in the mod a handheld configures, and the
 *       reason §1's non-goal against wrench-walking is qualified rather than absolute.</li>
 * </ul>
 *
 * <p>Its other jobs, revealing facades and outlining cluster bounds while held, are rendering work rather than
 * state. It no longer paints anything: §8.3 moved that to the Paint Brush, so each item does one nameable job.
 *
 * <p>Excluding a container does not just remove it from routing: it stops propagating adjacency, so an excluded
 * chest in the middle of a wall splits the wall into two clusters. That is the point — it is how you carve a
 * private chest out of a mass without moving it.
 */
public class TunerItem extends Item {
    /**
     * Fast enough that a cable comes away in one swing at any hardness the cable forms use.
     *
     * <p>Vanilla's break time is {@code hardness * 30 / speed} ticks for a correct tool, so a hardness-3 cable at
     * this speed is under a tick. A plain large number rather than a tier's worth of speed: the Tuner is not a
     * pickaxe and the point is "instant", not "fast".
     */
    private static final float CABLE_MINING_SPEED = 100.0F;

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

        if (state.getBlock() instanceof CableBlock) {
            return toggleCut(level, pos, serverPlayer, context);
        }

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
     * A cable comes apart in the Tuner's hand (§4.16).
     *
     * <p>Round 4 asked for this in the same breath as the cables themselves: <em>"add a wrench that could unlink
     * and break them instant with a right click, normanlly breakable too but needs time"</em>. Both halves are
     * here — by hand a cable takes as long as the block it is the thin form of, and with the Tuner it comes away
     * at once.
     *
     * <p><b>Left-click rather than right-click, and that is a deviation worth naming.</b> Right-click is the cut
     * gesture, decided later in the same round and load-bearing enough to qualify §1's non-goal; one button
     * cannot mean both "sever this join" and "take the whole block". Mining is what left-click already means
     * everywhere in the game, and a wrench that takes a cable off in one swing is the thing that was asked for.
     *
     * <p>Only cables. A trim is the block you place hundreds of and mine with a pickaxe; making the Tuner a
     * universal instant-miner for our blocks would be a tool that empties a base by accident.
     */
    @Override
    public float getDestroySpeed(ItemStack stack, BlockState state) {
        return state.getBlock() instanceof CableBlock ? CABLE_MINING_SPEED : super.getDestroySpeed(stack, state);
    }

    /**
     * And it drops what it broke.
     *
     * <p>Needed because every cable form is {@code requiresCorrectToolForDrops}, inherited from the block it is
     * the thin form of. Without this the Tuner would break a cable instantly and destroy it, which is the exact
     * shape of §5.6's one rule — reject, never void — applied to a block instead of an item.
     */
    @Override
    public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        return state.getBlock() instanceof CableBlock || super.isCorrectToolForDrops(stack, state);
    }

    /**
     * Cuts or restores one of a cable's connections (OVERVIEW §4.16).
     *
     * <p>This is the one thing in the mod a handheld tool configures, and §1's non-goal is qualified rather than
     * deleted to allow it: what is being configured is a <em>place</em>. "These two runs must not join" is not a
     * sentence the Hub's list of clusters can express, because the answer is a position and neither run is a
     * cluster.
     *
     * <p><b>There is no restore-all-six gesture</b>, at the user's explicit request in round 4: <em>"no restore
     * all six, it will be annoying because sometimes you need to be shifting to access the pipe"</em>. Sneak is
     * how you reach a cable you are standing on top of, so sneak cannot also mean something else here — which is
     * also why this gesture is a plain right-click and cares nothing about the modifier.
     */
    private static InteractionResult toggleCut(
            ServerLevel level, BlockPos pos, ServerPlayer player, UseOnContext context) {
        Direction face = clickedSide(pos, context);
        NetworkGraphData data = NetworkGraphData.get(level);
        boolean wasCut = FaceMask.shows(data.cutMaskAt(pos.asLong()), FaceOverlay.index(face));
        data.setCut(level, pos, face, !wasCut);

        say(player, wasCut ? "hint.vstorage.cable_restored" : "hint.vstorage.cable_cut");
        level.playSound(
                null,
                pos,
                wasCut ? SoundEvents.COPPER_BULB_TURN_ON : SoundEvents.COPPER_BULB_TURN_OFF,
                SoundSource.BLOCKS,
                0.6F,
                wasCut ? 1.2F : 0.8F);
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Which of a cable's six sides the click meant.
     *
     * <p>Not simply the clicked face, and this is the part that decides whether the gesture feels right. A cable
     * is a core with arms, so clicking the <em>side</em> of an arm reports a face perpendicular to the arm you
     * were obviously aiming at — clicking the top of the north arm reports UP. So: if the hit point lies beyond
     * the core in some direction, that direction is the answer; otherwise the click landed on the core and the
     * clicked face is the answer.
     *
     * <p>Both halves are needed. Cutting is aiming at an arm, and restoring cannot be — the arm is not drawn any
     * more — so restoring is always a click on the core face pointing that way.
     */
    private static Direction clickedSide(BlockPos pos, UseOnContext context) {
        Vec3 offset = context.getClickLocation().subtract(Vec3.atCenterOf(pos));
        double armStart = (CableBlock.CORE_MAX - 8.0) / 16.0;
        for (Direction direction : Direction.values()) {
            double along = offset.x * direction.getStepX()
                    + offset.y * direction.getStepY()
                    + offset.z * direction.getStepZ();
            if (along > armStart + 1.0E-4) {
                return direction;
            }
        }
        return context.getClickedFace();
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
