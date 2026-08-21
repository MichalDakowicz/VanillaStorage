package vstorage.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.network.IContainerFactory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import vstorage.VanillaStorage;
import vstorage.menu.ArmoryRackMenu;
import vstorage.menu.ArtisanBenchMenu;
import vstorage.menu.HubMenu;
import vstorage.menu.NodeMenu;
import vstorage.menu.SalvageMenu;
import vstorage.menu.TerminalMenu;

/**
 * Menu type registry.
 *
 * <p>Every menu in this mod is created through {@link IMenuTypeExtension#create(IContainerFactory)}
 * rather than plain {@code MenuType::new}, because opening a terminal has to carry which network and
 * which access block it was opened from — the extra-data buffer is how the client learns that before
 * the first snapshot arrives (OVERVIEW §6, §7).
 */
public final class VSMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, VanillaStorage.MOD_ID);

    /** OVERVIEW §7 — the item grid, search and withdraw/deposit surface. */
    public static final DeferredHolder<MenuType<?>, MenuType<TerminalMenu>> TERMINAL =
            register("terminal", TerminalMenu::new);

    /** OVERVIEW §6 — the one place a network is configured. */
    public static final DeferredHolder<MenuType<?>, MenuType<HubMenu>> HUB = register("hub", HubMenu::new);

    /**
     * OVERVIEW §4.13 — the rack's 54 gear slots.
     *
     * <p>Its own type rather than vanilla's {@code GENERIC_9x6}, because a vanilla {@code Slot} never asks the
     * container whether an item may be placed and the rack's whole point is that it only holds gear.
     */
    public static final DeferredHolder<MenuType<?>, MenuType<ArmoryRackMenu>> ARMORY_RACK =
            register("armory_rack", ArmoryRackMenu::new);

    /** OVERVIEW §4.6 — the Artisan Bench's four upgrade slots. */
    public static final DeferredHolder<MenuType<?>, MenuType<ArtisanBenchMenu>> ARTISAN_BENCH =
            register("artisan_bench", ArtisanBenchMenu::new);

    /**
     * OVERVIEW §4.14 — the Salvage Bench's three panes.
     *
     * <p>Its own type rather than the terminal's, and it is the one place in the mod where a second menu was the
     * right answer: a terminal is a view of everything with actions on it, and this is a queue you are building
     * before you press a button. Sharing a menu would have meant sharing a delta stream a salvage queue has no
     * use for.
     */
    public static final DeferredHolder<MenuType<?>, MenuType<SalvageMenu>> SALVAGE =
            register("salvage", SalvageMenu::new);

    /** OVERVIEW §4.7 — one automation node's filter, redstone mode and rate. */
    public static final DeferredHolder<MenuType<?>, MenuType<NodeMenu>> NODE = register("node", NodeMenu::new);

    private VSMenus() {}

    public static <T extends AbstractContainerMenu> DeferredHolder<MenuType<?>, MenuType<T>> register(
            String name, IContainerFactory<T> factory) {
        return MENUS.register(name, () -> IMenuTypeExtension.create(factory));
    }
}
