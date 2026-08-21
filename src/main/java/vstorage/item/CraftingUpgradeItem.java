package vstorage.item;

import net.minecraft.world.item.Item;
import vstorage.crafting.CraftingUpgrade;

/**
 * One Artisan Bench upgrade, as an item (OVERVIEW §4.6).
 *
 * <p>One class for all five, carrying which upgrade it is, because the item has no behaviour of its own: it is
 * a thing you put in a slot, and the bench reads what it is. A class each would have been five files that each
 * said nothing.
 */
public class CraftingUpgradeItem extends Item {
    private final CraftingUpgrade upgrade;

    public CraftingUpgradeItem(CraftingUpgrade upgrade, Properties properties) {
        super(properties);
        this.upgrade = upgrade;
    }

    public CraftingUpgrade upgrade() {
        return this.upgrade;
    }
}
