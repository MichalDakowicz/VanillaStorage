package vstorage.item;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import vstorage.cosmetic.Painting;

/**
 * Paint Brush — appearance, and nothing else (OVERVIEW §8.3).
 *
 * <p>The item is thin on purpose: every decision lives in {@link Painting}, because the same four gestures have
 * to arrive by two different routes. A plain right-click reaches the block's item hook first and never gets here;
 * a <em>sneaking</em> right-click never reaches the block at all, because
 * {@code ServerPlayerGameMode.useItemOn} suppresses the block interaction whenever the player sneaks with
 * anything in either hand. Splitting the behaviour between the two would be two implementations of §8.3 that
 * could disagree about what sneak means.
 *
 * <p>It carries no state. There is no "currently selected colour" and no stored donor: what happens is decided by
 * what is in the player's other hand, which is visible without opening anything.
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
}
