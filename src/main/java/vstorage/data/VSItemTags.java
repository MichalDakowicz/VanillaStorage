package vstorage.data;

import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.data.ItemTagsProvider;
import vstorage.VanillaStorage;
import vstorage.registry.VSTags;

/**
 * Item tags.
 *
 * <p>Two of these ship empty on purpose. {@link VSTags.Items#NEVER_DEPOSIT} and
 * {@link VSTags.Items#ARMORY_RACK_DENIED} back rules that are already expressed in code — the player's own keep
 * list (OVERVIEW §7) and the rack's inherent "max stack size 1 and carries no container contents" (§4.13) — so
 * pre-filling them would be duplicating a rule in a place a player cannot see. They exist as the seam for pack
 * authors, and an empty seam is the correct default.
 *
 * <p>{@link VSTags.Items#UNSALVAGEABLE} does ship populated, because there the default matters: it is what stops
 * the Salvage Bench from eating things vanilla cannot give back (§4.14).
 */
public class VSItemTags extends ItemTagsProvider {
    public VSItemTags(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries, VanillaStorage.MOD_ID);
    }

    private static ResourceKey<Item> key(Item item) {
        return item.builtInRegistryHolder().key();
    }

    /**
     * A key for an item that may not exist.
     *
     * <p>{@code addOptional} takes a {@link ResourceKey} rather than an {@link Identifier}, which reads oddly
     * for an entry whose whole point is that the item might be absent — the key is just a namespaced id with a
     * registry attached, and nothing resolves it at generation time.
     */
    private static ResourceKey<Item> foreign(String namespace, String path) {
        return ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(namespace, path));
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        // §4.14 — irreplaceables and the obvious abuse cases. Shulker boxes are excluded because salvaging a
        // container would destroy whatever is inside it, which is the one thing the bench must never do.
        this.tag(VSTags.Items.UNSALVAGEABLE)
                .addTag(ItemTags.SHULKER_BOXES)
                .add(
                        key(Items.ELYTRA),
                        key(Items.TOTEM_OF_UNDYING),
                        key(Items.BUNDLE),
                        key(Items.SHULKER_SHELL));

        this.tag(VSTags.Items.NEVER_DEPOSIT);
        this.tag(VSTags.Items.ARMORY_RACK_DENIED);

        // §4.9 — the dock takes anything whose item exposes an item handler, which is what makes Sophisticated's
        // packs and a vanilla shulker box work with no code either side. Ships empty and exists as the seam.
        this.tag(VSTags.Items.UNDOCKABLE);

        // §9.1 — both Sophisticated modules' blank upgrades, optionally: a required entry for a mod that is not
        // installed makes the whole tag fail to load, which would take the four tags above down with it.
        this.tag(VSTags.Items.UPGRADE_BASE)
                .addOptional(foreign("sophisticatedbackpacks", "upgrade_base"))
                .addOptional(foreign("sophisticatedstorage", "upgrade_base"));
    }
}
