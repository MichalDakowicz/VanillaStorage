package vstorage.compat.jei;

import java.util.List;
import java.util.Optional;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.runtime.IClickableIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import net.p3pp3rf1y.sophisticatedcore.compat.recipeviewers.jei.JeiCraftingContainerRecipeTransferHandlerBase;
import org.jspecify.annotations.Nullable;
import vstorage.client.BackpackStripView;
import vstorage.client.screen.AutocraftTarget;
import vstorage.compat.sophisticated.BackpackRecipeTransfer;
import vstorage.compat.sophisticated.BackpackTerminalContainer;
import vstorage.compat.sophisticated.BackpackTerminalTab;

/** Loaded only with both JEI and Core. Exact owner classes matter: JEI does not walk menu superclasses (§9.3). */
final class BackpackJeiHandlers {
    private BackpackJeiHandlers() {}

    @SuppressWarnings("unchecked")
    static void transfers(IRecipeTransferRegistration registration) {
        for (String name : List.of("net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContainer",
                "net.p3pp3rf1y.sophisticatedstorage.common.gui.StorageContainerMenu")) {
            try {
                var type = (Class<StorageContainerMenuBase<?>>) Class.forName(name).asSubclass(StorageContainerMenuBase.class);
                var fallback = new JeiCraftingContainerRecipeTransferHandlerBase<StorageContainerMenuBase<?>,
                        RecipeHolder<CraftingRecipe>>(registration.getTransferHelper(),
                        registration.getJeiHelpers().getStackHelper()) {
                    @Override public Class<StorageContainerMenuBase<?>> getContainerClass() { return type; }
                    @Override public IRecipeType<RecipeHolder<CraftingRecipe>> getRecipeType() { return RecipeTypes.CRAFTING; }
                };
                registration.addRecipeTransferHandler(new Transfer(type, fallback,
                        new CraftingTransferHandler(registration.getTransferHelper())), RecipeTypes.CRAFTING);
            } catch (ClassNotFoundException absent) {
                // Backpacks and Storage are independently optional; neither becomes a runtime dependency.
            }
        }
    }

    @SuppressWarnings("unchecked")
    static void gui(IGuiHandlerRegistration registration) {
        Class<StorageScreenBase<?>> type = (Class<StorageScreenBase<?>>) (Class<?>) StorageScreenBase.class;
        registration.addGuiContainerHandler(type, new IGuiContainerHandler<StorageScreenBase<?>>() {
            @Override public List<Rect2i> getGuiExtraAreas(StorageScreenBase<?> screen) {
                var tab = tab(screen);
                return tab == null ? List.of() : List.of(new Rect2i(tab.getX(), tab.getY(), tab.getWidth(), tab.getHeight()));
            }
            @Override public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
                    IClickableIngredientFactory factory, StorageScreenBase<?> screen, double x, double y) {
                var tab = tab(screen);
                var cell = tab == null ? null : tab.hoveredCell(x, y);
                return cell == null ? Optional.empty()
                        : factory.createBuilder(cell.resource().toStack(1)).buildWithArea(cell.x(), cell.y(), 16, 16);
            }
        });
        registration.addGhostIngredientHandler(type, new GhostFilterHandler<>(screen -> {
            var tab = tab(screen);
            return tab == null ? List.of() : tab.itemDropZones();
        }));
    }

    static @Nullable AutocraftTarget autocraftTarget(@Nullable Screen screen, AbstractContainerMenu menu) {
        return screen instanceof StorageScreenBase<?> storage && storage.getMenu() == menu ? tab(storage) : null;
    }

    private static @Nullable BackpackTerminalTab tab(StorageScreenBase<?> screen) {
        if (screen.getUpgradeSettingsControl() == null) return null;
        return screen.getUpgradeSettingsControl().children().stream()
                .filter(BackpackTerminalTab.class::isInstance).map(BackpackTerminalTab.class::cast)
                .filter(BackpackTerminalTab::terminalOpen).findFirst().orElse(null);
    }

    private record Transfer(Class<StorageContainerMenuBase<?>> type,
            IRecipeTransferHandler<StorageContainerMenuBase<?>, RecipeHolder<CraftingRecipe>> fallback,
            CraftingTransferHandler network) implements IRecipeTransferHandler<StorageContainerMenuBase<?>, RecipeHolder<CraftingRecipe>> {
        @Override public Class<StorageContainerMenuBase<?>> getContainerClass() { return this.type; }
        @Override public Optional<MenuType<StorageContainerMenuBase<?>>> getMenuType() { return Optional.empty(); }
        @Override public IRecipeType<RecipeHolder<CraftingRecipe>> getRecipeType() { return RecipeTypes.CRAFTING; }

        @Override public @Nullable IRecipeTransferError transferRecipe(StorageContainerMenuBase<?> owner,
                RecipeHolder<CraftingRecipe> recipe, IRecipeSlotsView slots, Player player, boolean max, boolean transfer) {
            AutocraftTarget target = VSJeiPlugin.autocraftTarget(owner);
            if (target != null && target.autocraftActive()) {
                return this.network.transferAutocraft(target, recipe, slots, transfer);
            }
            var crafting = owner.getUpgradeContainers().values().stream()
                    .filter(BackpackTerminalContainer.class::isInstance).map(BackpackTerminalContainer.class::cast)
                    .filter(BackpackTerminalContainer::isOpen).findFirst().orElse(null);
            if (crafting == null) return this.fallback.transferRecipe(owner, recipe, slots, player, max, transfer);
            var budget = new Object2IntLinkedOpenHashMap<ItemResource>();
            for (var slot : crafting.getRecipeSlots()) if (!slot.getItem().isEmpty())
                CraftingTransferHandler.add(budget, ItemResource.of(slot.getItem()), slot.getItem().getCount());
            for (var slot : BackpackRecipeTransfer.sources(owner, crafting, player)) if (!slot.getItem().isEmpty())
                CraftingTransferHandler.add(budget, ItemResource.of(slot.getItem()), slot.getItem().getCount());
            if (BackpackStripView.connected()) for (var entry : BackpackStripView.entries())
                CraftingTransferHandler.add(budget, entry.resource(), Math.max(0, entry.count() - entry.offline()));
            return this.network.transfer(owner.containerId, budget, recipe, slots, max, transfer);
        }
    }

}
