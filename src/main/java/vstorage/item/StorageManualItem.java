package vstorage.item;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * The Storage Manual (OVERVIEW §11).
 *
 * <p>A guide book with no dependency behind it: Patchouli and Modonomicon are both good and neither is worth
 * making a hard requirement for a mod whose first promise is that it feels like vanilla. The pages are
 * translation keys and the screen is ours, which also means a resource pack can rewrite the whole book.
 *
 * <p>The item itself does nothing but say "open me". The screen is client-only and is opened from the client's
 * own interaction handler, so no client class is ever named from common code.
 */
public class StorageManualItem extends Item {
    public StorageManualItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        // Succeeds on both sides: the server consumes the interaction so no block gets used through the book,
        // and the client opens the screen from its own handler.
        return InteractionResult.SUCCESS;
    }
}
