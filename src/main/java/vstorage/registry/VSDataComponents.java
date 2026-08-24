package vstorage.registry;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import vstorage.VanillaStorage;
import vstorage.cosmetic.WoodVariant;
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

    /** OVERVIEW §8 — the frame material of a block or its item form. Absent means {@link WoodVariant#DEFAULT}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WoodVariant>> WOOD_VARIANT =
            DATA_COMPONENTS.registerComponentType("wood_variant", builder -> builder
                    .persistent(WoodVariant.CODEC)
                    .networkSynchronized(WoodVariant.STREAM_CODEC));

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
     * OVERVIEW §9.1 — how wide the backpack terminal strip draws, in item columns. Zero means "decide from the
     * screen".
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

    private VSDataComponents() {}
}
