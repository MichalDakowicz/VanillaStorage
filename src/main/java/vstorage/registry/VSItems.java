package vstorage.registry;

import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import vstorage.VanillaStorage;
import vstorage.crafting.CraftingUpgrade;
import vstorage.item.ConfigCardItem;
import vstorage.item.CraftingUpgradeItem;
import vstorage.item.PaintBrushItem;
import vstorage.item.StorageManualItem;
import vstorage.item.TunerItem;
import vstorage.item.WirelessTerminalItem;

/**
 * Item registry.
 *
 * <p>Everything registered here shows up in the mod's creative tab automatically, because
 * {@link VSCreativeTab} is fed from {@link #ITEMS}'s entry list rather than from a hand-maintained
 * second list.
 */
public final class VSItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(VanillaStorage.MOD_ID);

    /**
     * OVERVIEW §4.12 — the shared crafting component (amethyst shard + copper ingot + redstone) that
     * makes the whole family read as one set. It has no behaviour of its own; it exists so that every
     * recipe in §12 can point at the same intermediate.
     */
    public static final DeferredItem<Item> STORAGE_CHIP = ITEMS.registerSimpleItem("storage_chip");

    /**
     * OVERVIEW §4.12 — the only handheld, and it carries no settings of its own. Single-stack because it is a
     * tool, not a resource.
     */
    public static final DeferredItem<TunerItem> TUNER =
            ITEMS.registerItem("tuner", TunerItem::new, properties -> properties.stacksTo(1));

    /**
     * OVERVIEW §8.3 — appearance is one item's job, and it is not the Tuner's.
     *
     * <p>Round 4 split the two tools apart: the Tuner is the cable wrench (§4.16) and this is the paint. Before
     * the split, applying a facade was "right-click one of our blocks while holding any block", which meant a
     * player ferrying oak planks past their own network facaded a Hub instead of opening it — and the workaround
     * was a gate saying "only with the Tuner in your other hand", which is a rule nobody could guess. Requiring
     * the brush is the same protection stated as a tool instead of as an exception.
     *
     * <p>Single-stack because it is a tool. Not damageable: §8 pays for appearance in nothing at all, and a
     * brush that wore out would make a wall of two hundred trims a supply problem.
     */
    public static final DeferredItem<PaintBrushItem> PAINT_BRUSH =
            ITEMS.registerItem("paint_brush", PaintBrushItem::new, properties -> properties.stacksTo(1));

    /** OVERVIEW §11 — the guide book, with no third-party book mod behind it. */
    public static final DeferredItem<Item> STORAGE_MANUAL =
            ITEMS.registerItem("storage_manual", StorageManualItem::new, properties -> properties.stacksTo(1));

    /**
     * OVERVIEW §4.7 — a node's setup, copyable. Stacks to sixteen: it is a template you make several of, not
     * a tool, and a wall of export nodes wants one card per pattern rather than one card per node.
     */
    public static final DeferredItem<ConfigCardItem> CONFIG_CARD =
            ITEMS.registerItem("config_card", ConfigCardItem::new, properties -> properties.stacksTo(16));

    /**
     * OVERVIEW §4.11, §4.12 — a full terminal in your hand.
     *
     * <p>Single-stack, because it holds a link: two of them in one slot would be two links in one stack, and
     * vanilla would let you split them into two identical terminals pointing at the same hub. Not damageable —
     * §4.11 pays for wireless in build cost, never in charge.
     */
    public static final DeferredItem<WirelessTerminalItem> WIRELESS_TERMINAL = ITEMS.registerItem(
            "wireless_terminal", WirelessTerminalItem::new, properties -> properties.stacksTo(1));

    /**
     * OVERVIEW §4.12 — the same terminal with §4.5's grid under it.
     *
     * <p>Asked for in round 4 ("there is no wireless crafting terminal, it should be added"), and it is one
     * boolean rather than a second class: the link, the reach rules, the resize and every refusal are identical.
     * The javadoc on {@code WirelessTerminalItem#open} explains why the objection that used to stand against it
     * — nowhere to put the grid's contents when the screen closes — was already answered by
     * {@code NetworkCraftingGrid.returnContents}.
     */
    public static final DeferredItem<WirelessTerminalItem> WIRELESS_CRAFTING_TERMINAL = ITEMS.registerItem(
            "wireless_crafting_terminal",
            properties -> new WirelessTerminalItem(properties, true),
            properties -> properties.stacksTo(1));

    /**
     * OVERVIEW §9.1 — the Backpack Terminal Upgrade: slot it into a Sophisticated backpack, point it at a hub,
     * and the pack's screen grows a terminal strip beside it.
     *
     * <p><b>Registered whether or not Sophisticated is installed</b>, and only the class behind the id changes.
     * The alternative — a conditional registration — would make the model, the language line and the creative
     * tab entry conditional too, and data generation runs with no Sophisticated on the classpath; worse, an id
     * that exists in one install and not another is a world that cannot be opened in the other. See
     * {@link vstorage.item.InertUpgradeItem}. The recipe carries a {@code mod_loaded} condition, so the inert
     * form is never craftable.
     *
     * <p>Single-stack because it holds a link, exactly as the Wireless Terminal does: two in one slot would be
     * two links in one stack that vanilla would happily let you split into two identical upgrades.
     */
    public static final DeferredItem<Item> BACKPACK_TERMINAL_UPGRADE = ITEMS.registerItem(
            "backpack_terminal_upgrade",
            vstorage.compat.sophisticated.SophisticatedSupport::upgradeItem,
            properties -> properties.stacksTo(1));

    /**
     * OVERVIEW §4.6 — the five Artisan Bench upgrades.
     *
     * <p>Registered from the enum rather than one field each, so an upgrade cannot exist in
     * {@link CraftingUpgrade} without an item or the other way round. {@link #upgrade} looks one up when the
     * recipe and model providers need it by name.
     */
    private static final java.util.Map<CraftingUpgrade, DeferredItem<CraftingUpgradeItem>> UPGRADES =
            registerUpgrades();

    private VSItems() {}

    private static java.util.Map<CraftingUpgrade, DeferredItem<CraftingUpgradeItem>> registerUpgrades() {
        java.util.EnumMap<CraftingUpgrade, DeferredItem<CraftingUpgradeItem>> map =
                new java.util.EnumMap<>(CraftingUpgrade.class);
        for (CraftingUpgrade upgrade : CraftingUpgrade.all()) {
            map.put(
                    upgrade,
                    ITEMS.registerItem(
                            upgrade.itemName(),
                            properties -> new CraftingUpgradeItem(upgrade, properties),
                            properties -> properties.stacksTo(16)));
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    /** The item carrying one upgrade. */
    public static DeferredItem<CraftingUpgradeItem> upgrade(CraftingUpgrade upgrade) {
        return UPGRADES.get(upgrade);
    }
}
