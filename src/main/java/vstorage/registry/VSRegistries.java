package vstorage.registry;

import net.neoforged.bus.api.IEventBus;

/**
 * The one place the mod's deferred registers are attached to the mod bus.
 *
 * <p>Class-loading order matters here: each {@code VS*} holder registers its contents in a static
 * initialiser, so touching the holder is what fills the register. Listing them all in one method keeps
 * that implicit dependency from being spread across the entry point.
 */
public final class VSRegistries {
    private VSRegistries() {}

    public static void register(IEventBus modBus) {
        VSBlocks.BLOCKS.register(modBus);
        VSItems.ITEMS.register(modBus);
        VSBlockEntities.BLOCK_ENTITIES.register(modBus);
        VSMenus.MENUS.register(modBus);
        VSRecipeTypes.RECIPE_TYPES.register(modBus);
        VSRecipeTypes.RECIPE_SERIALIZERS.register(modBus);
        VSConditions.CONDITION_CODECS.register(modBus);
        VSDataComponents.DATA_COMPONENTS.register(modBus);
        VSLootFunctions.LOOT_FUNCTIONS.register(modBus);
        VSAttachments.ATTACHMENTS.register(modBus);
        VSCapabilities.register(modBus);
        // Registered last: its display items are a live view of VSItems.ITEMS, so every item holder has
        // to exist before the tab is built.
        VSCreativeTab.CREATIVE_MODE_TABS.register(modBus);
    }
}
