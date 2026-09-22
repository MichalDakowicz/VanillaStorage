package vstorage.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * A cluster's whitelist or blacklist (OVERVIEW §5.4).
 *
 * <p>Three kinds of entry, matching the terminal's own search syntax (§7) so that "what you can search for" and
 * "what you can filter on" are the same vocabulary rather than two dialects: an item, a {@code #tag}, or an
 * {@code @modid}.
 *
 * <p><b>The component-sensitive toggle.</b> Item entries are stored as {@link ItemResource}s, which carry their
 * component patch. With {@code componentSensitive} off — the default — only the item type is compared, so a
 * filter authored from an enchanted pickaxe accepts every pickaxe. With it on, the whole resource must match,
 * which is what makes "this chest holds *named* shulker boxes" or "only undamaged tools" expressible. Storing
 * the resource either way means turning the toggle on later does not need the filter to be re-authored.
 *
 * <p>An <em>empty</em> filter is not a filter: a whitelist with no entries would accept nothing and quietly
 * make a cluster unusable, so emptiness means "no opinion" in both modes. Automation that must never act on an
 * empty filter (the Salvage Bench, §4.14) asks for that explicitly rather than relying on this class.
 */
public record ItemFilter(
        Mode mode, List<ItemResource> items, List<Identifier> tags, List<String> mods, boolean componentSensitive) {

    /** The empty filter: accepts everything, and the value every cluster starts at. */
    public static final ItemFilter NONE = new ItemFilter(Mode.WHITELIST, List.of(), List.of(), List.of(), false);

    public enum Mode implements StringRepresentable {
        /** Only listed items are accepted. */
        WHITELIST("whitelist"),
        /** Listed items are refused, everything else is accepted. */
        BLACKLIST("blacklist");

        public static final Codec<Mode> CODEC = StringRepresentable.fromEnum(Mode::values);

        private final String name;

        Mode(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    public static final Codec<ItemFilter> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Mode.CODEC.optionalFieldOf("mode", Mode.WHITELIST).forGetter(ItemFilter::mode),
                    ItemResource.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(ItemFilter::items),
                    Identifier.CODEC.listOf().optionalFieldOf("tags", List.of()).forGetter(ItemFilter::tags),
                    Codec.STRING.listOf().optionalFieldOf("mods", List.of()).forGetter(ItemFilter::mods),
                    Codec.BOOL.optionalFieldOf("component_sensitive", false).forGetter(ItemFilter::componentSensitive))
            .apply(instance, ItemFilter::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ItemFilter> STREAM_CODEC = StreamCodec.composite(
            NeoForgeStreamCodecs.enumCodec(Mode.class),
            ItemFilter::mode,
            ItemResource.STREAM_CODEC.apply(ByteBufCodecs.list()),
            ItemFilter::items,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()),
            ItemFilter::tags,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()),
            ItemFilter::mods,
            ByteBufCodecs.BOOL,
            ItemFilter::componentSensitive,
            ItemFilter::new);

    public ItemFilter {
        items = List.copyOf(items);
        tags = List.copyOf(tags);
        mods = List.copyOf(mods);
    }

    /** True when this filter expresses no opinion, whatever its mode says. */
    /**
     * How many entries this filter names, across all three kinds.
     *
     * <p>For the places that summarise a filter in one number — a Config Card slot, a node's header — where
     * "three items, one tag and a mod" is more detail than the space holds and "5 entries" is the right amount.
     */
    public int entryCount() {
        return this.items.size() + this.tags.size() + this.mods.size();
    }

    public boolean isEmpty() {
        return this.items.isEmpty() && this.tags.isEmpty() && this.mods.isEmpty();
    }

    /** Whether a cluster carrying this filter will handle {@code resource}. */
    public boolean accepts(ItemResource resource) {
        if (this.isEmpty()) {
            return true;
        }
        boolean listed = this.lists(resource);
        return this.mode == Mode.WHITELIST ? listed : !listed;
    }

    private boolean lists(ItemResource resource) {
        for (ItemResource entry : this.items) {
            if (this.componentSensitive ? entry.equals(resource) : entry.getItem() == resource.getItem()) {
                return true;
            }
        }
        for (Identifier tag : this.tags) {
            if (resource.typeHolder().is(TagKey.create(Registries.ITEM, tag))) {
                return true;
            }
        }
        if (!this.mods.isEmpty()) {
            String namespace = BuiltInRegistries.ITEM.getKey(resource.getItem()).getNamespace();
            for (String mod : this.mods) {
                if (namespace.equals(mod)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------ small edits
    // The Hub screen edits filters one entry at a time (§6, tab 2), so the record grows the handful of
    // copy-with methods that costs, rather than the screen rebuilding the whole record by hand each time.

    public ItemFilter withItems(List<ItemResource> items) {
        return new ItemFilter(this.mode, items, this.tags, this.mods, this.componentSensitive);
    }

    public ItemFilter withTags(List<Identifier> tags) {
        return new ItemFilter(this.mode, this.items, tags, this.mods, this.componentSensitive);
    }

    public ItemFilter withMods(List<String> mods) {
        return new ItemFilter(this.mode, this.items, this.tags, mods, this.componentSensitive);
    }

    public ItemFilter withMode(Mode mode) {
        return new ItemFilter(mode, this.items, this.tags, this.mods, this.componentSensitive);
    }

    public ItemFilter withComponentSensitive(boolean componentSensitive) {
        return new ItemFilter(this.mode, this.items, this.tags, this.mods, componentSensitive);
    }

    /** Adds an item entry, or removes it if it is already listed — the screen's click is a toggle. */
    public ItemFilter toggleItem(ItemResource resource) {
        List<ItemResource> updated = new ArrayList<>(this.items);
        if (!updated.removeIf(entry -> entry.equals(resource))) {
            updated.add(resource);
        }
        return new ItemFilter(this.mode, updated, this.tags, this.mods, this.componentSensitive);
    }

    public ItemFilter toggleTag(Identifier tag) {
        List<Identifier> updated = new ArrayList<>(this.tags);
        if (!updated.remove(tag)) {
            updated.add(tag);
        }
        return new ItemFilter(this.mode, this.items, updated, this.mods, this.componentSensitive);
    }

    public ItemFilter toggleMod(String modId) {
        List<String> updated = new ArrayList<>(this.mods);
        if (!updated.remove(modId)) {
            updated.add(modId);
        }
        return new ItemFilter(this.mode, this.items, this.tags, updated, this.componentSensitive);
    }
}
