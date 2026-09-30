package vstorage.compat.jei;

import java.util.List;
import java.util.Optional;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.runtime.IClickableIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;
import vstorage.client.screen.AutocraftTarget;
import vstorage.client.screen.SearchBridge;
import vstorage.client.screen.TerminalScreen;

/**
 * JEI integration (OVERVIEW §9.3).
 *
 * <p>A soft dependency in the strict sense: this is the only class in the mod that names a JEI type, it is
 * loaded by JEI's own plugin scan, and nothing else links to it. With JEI absent the class is never touched.
 *
 * <p>Phase 1 ships the two halves that make sense without a crafting grid:
 *
 * <ul>
 *   <li><b>Ingredient under mouse.</b> The terminal's grid is not made of slots (see {@code TerminalMenu}), so
 *       JEI cannot find what you are pointing at by itself. This handler tells it, which is what makes R and U
 *       work over a network item exactly as they do over a chest slot.</li>
 *   <li><b>Two-way search sync.</b> Typing in the terminal filters JEI and the other way round, through
 *       {@link SearchBridge} so the screen never names a JEI class.</li>
 * </ul>
 *
 * <p>Phase 3 added the third half: <b>recipe transfer</b> into the Crafting Terminal's 3×3 (§4.5). It lives in
 * {@link CraftingTransferHandler}, which is the only other class here that names a JEI type.
 *
 * <p>Round 4 added the fourth: <b>ghost dragging</b> an item out of JEI and into a filter, in
 * {@link GhostFilterHandler}. Asked for as "everywhere where an item can be selected allow dragging from jei" —
 * every filter in the mod was written by clicking an item in your own inventory, which cannot reach an item you
 * are not carrying, and a filter is exactly where you want one you have never held.
 */
@JeiPlugin
public class VSJeiPlugin implements IModPlugin {
    private static final Identifier UID = VanillaStorage.id("jei");
    private static @Nullable IJeiRuntime runtime;

    /** JEI temporarily replaces the container screen while a recipe is being selected. */
    static @Nullable AutocraftTarget autocraftTarget(AbstractContainerMenu menu) {
        Screen screen = runtime == null ? Minecraft.getInstance().gui.screen()
                : runtime.getRecipesGui().getParentScreen().orElse(Minecraft.getInstance().gui.screen());
        if (screen instanceof TerminalScreen terminal && terminal.getMenu() == menu) return terminal;
        if (vstorage.compat.sophisticated.SophisticatedSupport.loaded()) {
            return BackpackJeiHandlers.autocraftTarget(screen, menu);
        }
        return null;
    }

    @Override
    public Identifier getPluginUid() {
        return UID;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiContainerHandler(TerminalScreen.class, new TerminalGuiHandler());
        if (vstorage.compat.sophisticated.SophisticatedSupport.loaded()) BackpackJeiHandlers.gui(registration);

        // §9.3 — dragging an item out of JEI into one of our filters. Three screens, one handler: they agree on
        // vstorage.client.screen.ItemDropTarget, which names nothing of JEI's, so this file stays the only place
        // that knows a recipe viewer exists.
        registration.addGhostIngredientHandler(
                vstorage.client.screen.NodeScreen.class, new GhostFilterHandler<>());
        registration.addGhostIngredientHandler(
                vstorage.client.screen.HubScreen.class, new GhostFilterHandler<>());
        registration.addGhostIngredientHandler(
                vstorage.client.screen.SalvageScreen.class, new GhostFilterHandler<>());
        registration.addGhostIngredientHandler(TerminalScreen.class, new GhostFilterHandler<>());
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        // §4.5 — R and U already worked over the grid; this is the other half, filling the 3x3 from a recipe.
        // Craft mode opens the Artisan Bench planner, including on a plain Storage Terminal without a 3x3.
        // Outside that mode the handler fills the physical grid and requires a Crafting Terminal.
        registration.addRecipeTransferHandler(
                new CraftingTransferHandler(registration.getTransferHelper()),
                mezz.jei.api.constants.RecipeTypes.CRAFTING);
        if (vstorage.compat.sophisticated.SophisticatedSupport.loaded()) BackpackJeiHandlers.transfers(registration);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        VSJeiPlugin.runtime = runtime;
        SearchBridge.connect(
                query -> runtime.getIngredientFilter().setFilterText(query),
                () -> runtime.getIngredientFilter().getFilterText());
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
        SearchBridge.connect(null, null);
    }

    /**
     * Tells JEI what the terminal is showing where.
     *
     * <p>{@code getGuiExtraAreas} is the one thing the terminal draws outside its own frame: the second column of
     * workstation tabs (§4.10), which only appears once the first is full and so cannot be part of a width the
     * menu fixes before the station list has arrived. Without it JEI's ingredient list draws over those tabs.
     */
    private static final class TerminalGuiHandler implements IGuiContainerHandler<TerminalScreen> {
        @Override
        public List<Rect2i> getGuiExtraAreas(TerminalScreen screen) {
            return screen.sideTabOverflowAreas();
        }

        @Override
        public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
                IClickableIngredientFactory factory, TerminalScreen screen, double mouseX, double mouseY) {
            TerminalScreen.HoveredCell cell = screen.hoveredCell(mouseX, mouseY);
            if (cell == null) {
                return Optional.empty();
            }
            // A stack of one: JEI wants an identity to look recipes up by, and the network's count is not part
            // of that identity — showing "3,412 iron ingots" in a recipe lookup would be noise.
            ItemStack stack = cell.resource().toStack(1);
            return factory.createBuilder(stack).buildWithArea(cell.x(), cell.y(), 16, 16);
        }
    }
}
