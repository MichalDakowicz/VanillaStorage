package vstorage.item;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import org.jspecify.annotations.Nullable;
import vstorage.cosmetic.PaintMode;
import vstorage.cosmetic.Painting;
import vstorage.registry.VSDataComponents;

/**
 * Paint Brush — appearance, and nothing else (OVERVIEW §8.3).
 *
 * <p>The item is thin on purpose: every decision lives in {@link Painting}, because the same gestures have to
 * arrive by two different routes. A plain right-click reaches the block's item hook first and never gets here;
 * a <em>sneaking</em> right-click never reaches the block at all, because
 * {@code ServerPlayerGameMode.useItemOn} suppresses the block interaction whenever the player sneaks with
 * anything in either hand. Splitting the behaviour between the two would be two implementations of §8.3 that
 * could disagree about what sneak means.
 *
 * <p>It carries two pieces of state, and both are visible on the item rather than remembered somewhere: the
 * {@link PaintMode} the wheel is on, and — while a "copy from the block I click next" is armed — the block it
 * is armed to copy. That is the round-4 lesson about the brush repeated: state you cannot see is state that
 * makes a tool feel haunted.
 */
public class PaintBrushItem extends Item {
    public PaintBrushItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() == null) {
            return InteractionResult.PASS;
        }
        return Painting.paint(
                context.getLevel().getBlockState(context.getClickedPos()),
                context.getLevel(),
                context.getClickedPos(),
                context.getPlayer(),
                context.getHand(),
                context.getClickedFace());
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay display,
            Consumer<Component> lines,
            TooltipFlag flag) {
        lines.accept(Component.translatable("tooltip.vstorage.paint_brush.mode",
                        Component.translatable(modeOf(stack).translationKey()))
                .withStyle(ChatFormatting.GRAY));

        GlobalPos source = copySourceOf(stack);
        if (source != null) {
            // Amber rather than grey: an armed copy changes what the next click does, so it is a warning about
            // the tool's state and not a description of it.
            lines.accept(Component.translatable(
                            "tooltip.vstorage.paint_brush.armed",
                            source.pos().getX(),
                            source.pos().getY(),
                            source.pos().getZ())
                    .withStyle(ChatFormatting.GOLD));
        }
    }

    /** The mode this brush is on. A brush written before §8.3 gained modes reads back as {@link PaintMode#DEFAULT}. */
    public static PaintMode modeOf(ItemStack stack) {
        PaintMode mode = stack.get(VSDataComponents.PAINT_MODE.get());
        return mode == null ? PaintMode.DEFAULT : mode;
    }

    /**
     * Turns the wheel, and disarms any pending copy.
     *
     * <p>Disarming is not tidiness: an armed copy makes the next click paste rather than do what the mode says,
     * and a player who has just changed mode is a player who is about to click expecting the new mode. Leaving
     * the arming on would make the wheel look broken exactly once, in the most confusing way available.
     *
     * @return the mode the brush is now on
     */
    public static PaintMode cycle(ItemStack stack, int step) {
        PaintMode next = modeOf(stack).cycle(step);
        stack.set(VSDataComponents.PAINT_MODE.get(), next);
        disarm(stack);
        return next;
    }

    /** The block a "copy onto the block I click next" is armed to copy from, or {@code null}. */
    public static @Nullable GlobalPos copySourceOf(ItemStack stack) {
        return stack.get(VSDataComponents.PAINT_COPY_SOURCE.get());
    }

    public static void arm(ItemStack stack, GlobalPos source) {
        stack.set(VSDataComponents.PAINT_COPY_SOURCE.get(), source);
    }

    public static void disarm(ItemStack stack) {
        stack.remove(VSDataComponents.PAINT_COPY_SOURCE.get());
    }
}
