package vstorage.registry;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import vstorage.VanillaStorage;
import vstorage.settings.NodeSettings;
import vstorage.wireless.WirelessLink;

/**
 * Item data component registry.
 *
 * <p>Cosmetic and configuration state rides on components rather than on separate registry entries
 * (OVERVIEW §8), so one Storage Trim item covers every frame material instead of fifteen.
 */
public final class VSDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, VanillaStorage.MOD_ID);

    /**
     * OVERVIEW §4.7 — a Config Card's payload: one automation node's whole setup.
     *
     * <p>The same record the node stores, so a card is a copy rather than a translation. Network-synchronised
     * because the card's tooltip describes what it holds, and a tooltip that had to ask the server would be
     * blank for the first frame every time.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<NodeSettings>> NODE_SETTINGS =
            DATA_COMPONENTS.registerComponentType("node_settings", builder -> builder
                    .persistent(NodeSettings.CODEC)
                    .networkSynchronized(NodeSettings.STREAM_CODEC));

    /**
     * OVERVIEW §4.7 — the several setups one Config Card carries, and which is live.
     *
     * <p>This is what {@link #NODE_SETTINGS} became when round 4 asked for a card that holds a few setups rather
     * than one. The old component is still read — see {@code ConfigCardItem#slotsOn} — so a card written before
     * this existed keeps working; it is simply never written any more.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<vstorage.settings.CardSlots>>
            CARD_SLOTS = DATA_COMPONENTS.registerComponentType("card_slots", builder -> builder
                    .persistent(vstorage.settings.CardSlots.CODEC)
                    .networkSynchronized(vstorage.settings.CardSlots.STREAM_CODEC));

    /**
     * OVERVIEW §4.11, §4.12 — which network a Wireless Terminal is linked to.
     *
     * <p>A hub position rather than a network id, because ids renumber whenever wiring changes and an item cannot
     * be handed a fresh one every tick (see {@link WirelessLink}). Network-synchronised so the tooltip can say
     * where the link points without a round trip for the first frame.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WirelessLink>> WIRELESS_LINK =
            DATA_COMPONENTS.registerComponentType("wireless_link", builder -> builder
                    .persistent(WirelessLink.CODEC)
                    .networkSynchronized(WirelessLink.STREAM_CODEC));

    /**
     * OVERVIEW §9.1 — the backpack terminal's requested grid width. Zero uses the screen-fitting nine-column
     * default. The registered id stays stable for upgrades saved with the earlier strip layout.
     *
     * <p>On the upgrade rather than on the player, unlike the terminal's own layout (§14 2.4), because the strip
     * belongs to a backpack: two packs with two different jobs — a mining pack and a building pack — are the case
     * this is for, and a per-player number could not tell them apart. It also means the preference travels with
     * the pack when it changes hands, which is the same thing every other setting on an item does.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> STRIP_COLUMNS =
            DATA_COMPONENTS.registerComponentType("strip_columns", builder -> builder
                    .persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    /** The full side terminal's independent grid height; zero uses the screen-fitting ten-row default (§9.1). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> STRIP_ROWS =
            DATA_COMPONENTS.registerComponentType("strip_rows", builder -> builder
                    .persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    /**
     * OVERVIEW §8.3 — which of the three edits a Paint Brush click makes.
     *
     * <p>On the item rather than on the player, because a player may carry two brushes and "this one paints
     * faces, that one wears blocks" is a thing somebody will do the moment it is possible. Network-synchronised
     * so the tooltip and the actionbar say the mode without a round trip — the gesture that changes it is a
     * scroll, and a mode that took a tick to catch up would read as a scroll that missed.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<vstorage.cosmetic.PaintMode>>
            PAINT_MODE = DATA_COMPONENTS.registerComponentType("paint_mode", builder -> builder
                    .persistent(vstorage.cosmetic.PaintMode.CODEC)
                    .networkSynchronized(vstorage.cosmetic.PaintMode.STREAM_CODEC));

    /**
     * OVERVIEW §8.3 — the block a "copy from … the block I click next" is armed to copy.
     *
     * <p>A {@link net.minecraft.core.GlobalPos} rather than a bare position: a copy armed in the Overworld and
     * used in the Nether would otherwise read whatever happens to stand at those coordinates in the wrong world,
     * which is the same class of bug as round 4's row 64.
     *
     * <p>On the brush rather than in a server-side map keyed by player, for the reason that made round 4 split
     * the two tools apart: state you cannot see is state you cannot reason about. Here it is one line of the
     * item's tooltip, and putting the brush down puts the arming down with it.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<net.minecraft.core.GlobalPos>>
            PAINT_COPY_SOURCE = DATA_COMPONENTS.registerComponentType("paint_copy_source", builder -> builder
                    .persistent(net.minecraft.core.GlobalPos.CODEC)
                    .networkSynchronized(net.minecraft.core.GlobalPos.STREAM_CODEC));

    /**
     * OVERVIEW §7 — this one stack is on the keep list: quick deposit leaves it with the player.
     *
     * <p><b>On the stack, not on the player, and that is the fix for a reported bug.</b> The keep list used to
     * pin item <em>types</em> — a {@code Set<Item>} on the player's attachment — so shift-right-clicking your
     * enchanted sword locked every diamond sword you would ever pick up, and "keep this one" was not a thing the
     * list could say. Two other shapes lost. Matching the stack's full component patch breaks the first time the
     * item takes damage, because durability is a component, and a lock that falls off a pickaxe mid-dig is worse
     * than none. Locking the inventory <em>slot</em> alone protects a place rather than a thing: whatever you
     * later put there would be kept too. A marker on the stack names the thing, and the index below pins it to
     * the place, so what is kept is exactly "this stack, where I left it".
     *
     * <p><b>The value is the player-inventory index the mark was made in, and the mark is only true there.</b> The
     * first version was a bare {@code Unit} that went wherever the stack went, and that is what was reported
     * next: a kept sword put in a chest stayed a different item from every other sword, would not stack with its
     * twin, and sat in the terminal as a second row. So any move strips it — {@link vstorage.settings.KeepMarks}
     * is where, and why there are three places rather than one. While it sits still, a marked stack still does
     * not stack with unmarked copies; that is the cost of a lock on one thing rather than on a type.
     *
     * <p>Network-synchronised because the terminal draws its lock corner and the tooltip names the mark, and both
     * are read on the client from the stack the slot already holds.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> KEPT =
            DATA_COMPONENTS.registerComponentType("kept", builder -> builder
                    .persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    private VSDataComponents() {}
}
