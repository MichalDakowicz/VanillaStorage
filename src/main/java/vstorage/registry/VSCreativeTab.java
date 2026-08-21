package vstorage.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import vstorage.VanillaStorage;

/**
 * The mod's single creative tab.
 *
 * <p>Its contents come straight from {@link VSItems#ITEMS}, so an item cannot be registered and then
 * forgotten here. Wood variants and dyes are data components (OVERVIEW §8) rather than separate
 * items, which is what keeps this one tab from becoming a wall of near-identical entries.
 */
public final class VSCreativeTab {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, VanillaStorage.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN =
            CREATIVE_MODE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + VanillaStorage.MOD_ID))
                    .icon(() -> new ItemStack(VSItems.STORAGE_CHIP.get()))
                    .displayItems(VSItems.ITEMS.getEntries())
                    .build());

    private VSCreativeTab() {}
}
