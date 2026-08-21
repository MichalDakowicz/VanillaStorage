package vstorage.station;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.resources.Identifier;
import vstorage.VanillaStorage;

/**
 * Lets a player operate a workstation they are standing away from (OVERVIEW §4.10).
 *
 * <p><b>Every vanilla workstation menu closes itself when the player walks away from its block.</b> That check
 * is a distance, and it is not a distance we can intercept: {@code AbstractContainerMenu#stillValid} and
 * {@code Container#stillValidBlockEntity} both end at {@code Player#isWithinBlockInteractionRange}, which reads
 * the {@code block_interaction_range} attribute and nothing else. So a remote menu opened naively opens and
 * shuts again on the next tick — which is worse than refusing, because it looks like a bug rather than a rule.
 *
 * <p>The way through, without a mixin and without reimplementing every station's menu, is to raise the
 * attribute for as long as the remote menu is open. It is a transient modifier, added when a station is opened
 * from a terminal and removed when that menu closes, the player dies, or they log out.
 *
 * <p><b>The ceiling is the attribute's, and it is 64 blocks.</b> {@code BLOCK_INTERACTION_RANGE} is a
 * {@code RangedAttribute} capped at 64, so a station further away than that cannot be opened this way at all —
 * the row says so instead of opening a screen that would shut itself. That is the one place this implementation
 * falls short of §4.10's "from anywhere": a Resonator's 32-block radius fits inside it comfortably, an uplinked
 * network reaching across a dimension does not. Recorded rather than hidden, and the fix — if it is worth it —
 * is a mixin on those two methods, which is a bigger decision than this block.
 */
public final class StationSession {
    private StationSession() {}

    /** One id, so a second remote open replaces the first modifier rather than stacking with it. */
    private static final Identifier MODIFIER_ID = VanillaStorage.id("remote_station");

    /**
     * The attribute's own ceiling. Duplicated here as a constant because the refusal has to be decided
     * <em>before</em> the menu opens, and the attribute would silently clamp instead of refusing.
     */
    public static final double MAX_REACH = 64.0;

    /** A little slack, so a station right on the boundary does not close itself when the player steps back. */
    private static final double SLACK = 3.0;

    /**
     * Grants enough reach to keep {@code station}'s menu open, or returns false when it is out of reach.
     *
     * <p>Measured from the eye to the block's own box, exactly as the checks this is defeating measure it, so
     * "granted" and "the menu stays open" cannot disagree.
     */
    public static boolean grant(ServerPlayer player, BlockPos station) {
        double needed = Math.sqrt(new AABB(station).distanceToSqr(player.getEyePosition())) + SLACK;
        if (needed > MAX_REACH) {
            return false;
        }

        AttributeInstance reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        if (reach == null) {
            return false;
        }
        // Replaced rather than added to: the modifier is keyed by id, and a player who opens one station after
        // another must not accumulate reach.
        reach.removeModifier(MODIFIER_ID);
        reach.addTransientModifier(
                new AttributeModifier(MODIFIER_ID, needed, AttributeModifier.Operation.ADD_VALUE));
        return true;
    }

    /**
     * Takes the granted reach back.
     *
     * <p>Called from the container-close hook, which fires for every way a menu can end — the screen being
     * shut, the player dying, a disconnect, another menu opening on top. Idempotent, because most of those
     * calls are for menus that never had a grant in the first place.
     */
    public static void revoke(ServerPlayer player) {
        AttributeInstance reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        if (reach != null) {
            reach.removeModifier(MODIFIER_ID);
        }
    }
}
