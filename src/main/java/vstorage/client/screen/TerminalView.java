package vstorage.client.screen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.network.sync.NetworkItemEntry;

/**
 * The client's view of the network list: search, sort, and nothing else (OVERVIEW §7, §10).
 *
 * <p>All of this runs on the client against the synced index, which is the point — typing in the search box has
 * to stay instant regardless of what the server tick is doing, and it cannot be if every keystroke is a round
 * trip. The server never sends a filtered or ordered list for the same reason.
 *
 * <p>The full §7 vocabulary lives here: plain text, {@code @modid}, {@code #tag}, {@code $tooltip},
 * {@code *enchantment}, {@code >count} / {@code <count}, {@code >50%} durability, the {@code damaged} keyword,
 * and {@code !} to negate any of them. Terms are ANDed, which is what a player expects from typing two words.
 *
 * <p><b>Tooltips are cached, and that is not an optimisation detail.</b> Building an item's tooltip means
 * assembling components and running every component's tooltip provider; doing that for a thousand rows on every
 * keystroke would undo the whole reason search is client-side. The cache is keyed by the resource, which is
 * exactly the identity a tooltip depends on, so it can never go stale for a row that did not change.
 */
public final class TerminalView {
    /** How the grid is ordered (§7). */
    public enum Sort {
        NAME("gui.vstorage.sort.name"),
        COUNT("gui.vstorage.sort.count"),
        MOD("gui.vstorage.sort.mod");

        // Durability and Recently added were here and are gone, at the user's request in round 4: "remove
        // recently added and durability sorting". Both were spec'd in §7 and both had earned their place badly.
        //
        // Recently added never worked in the way the name promises and could not: the ordinals come from the
        // deltas *this screen* has watched arrive, so a terminal you just opened has one bucket for everything
        // that was already there. Round 4 reported it as "recently added doesnt work but its also unneded",
        // which is the accurate reading of both halves.
        //
        // Durability worked, but it answered a question the Salvage Bench answers better and in the place you
        // act on it (§4.14's candidates pane is that sort, permanently). Five entries on a button you cycle is
        // also four presses to get back to Name, and cycling past two orders nobody wanted is a real cost to
        // the one gesture the sort control has.
        //
        // §7 is updated to match. Reversal covers the a-z / z-a half of the same request and already existed;
        // what it needed was to be visible, which is why the direction arrow is now on the button's label.

        private static final Sort[] VALUES = values();

        private final String translationKey;

        Sort(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return this.translationKey;
        }

        public Sort next() {
            return VALUES[(this.ordinal() + 1) % VALUES.length];
        }
    }

    /**
     * Rendered tooltip text per resource, lowercased, for {@code $} searches.
     *
     * <p>Bounded and insertion-ordered: a player who has browsed a very large network should not carry every
     * tooltip they ever scrolled past for the rest of the session.
     */
    private static final Map<ItemResource, String> TOOLTIP_CACHE =
            new java.util.LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<ItemResource, String> eldest) {
                    return this.size() > 2048;
                }
            };

    private TerminalView() {}

    /**
     * Filters, groups and orders the synced rows into the cells the grid should draw.
     *
     * <p>Grouping happens after filtering, deliberately: a search for {@code >50%} should collapse the swords
     * it <em>found</em>, not show a group whose count includes members the search excluded. A group's count is
     * always the count of what is on screen.
     *
     * @param expanded item ids whose group is currently open, so the state survives a rebuild
     */
    public static List<TerminalCell> build(
            List<NetworkItemEntry> entries,
            String query,
            Sort sort,
            boolean descending,
            Set<Item> expanded) {
        return build(entries, query, sort, descending, expanded, new vstorage.crafting.RecentCrafts<>());
    }

    public static List<TerminalCell> build(List<NetworkItemEntry> entries, String query, Sort sort,
            boolean descending, Set<Item> expanded, vstorage.crafting.RecentCrafts<Item> recent) {
        return build(entries, query, sort, descending, expanded, recent, heldOrder(), false);
    }

    public static vstorage.settings.HeldGrid<NetworkItemEntry, ItemResource> heldOrder() {
        return new vstorage.settings.HeldGrid<>(NetworkItemEntry::resource,
                row -> new NetworkItemEntry(row.resource(), 0, 0, 0));
    }

    public static List<TerminalCell> build(List<NetworkItemEntry> entries, String query, Sort sort,
            boolean descending, Set<Item> expanded, vstorage.crafting.RecentCrafts<Item> recent,
            vstorage.settings.HeldGrid<NetworkItemEntry, ItemResource> heldOrder, boolean hold) {
        List<NetworkItemEntry> visible = new ArrayList<>(entries.size());
        String[] terms = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        for (NetworkItemEntry entry : entries) {
            if (matches(entry, terms)) {
                visible.add(entry);
            }
        }

        Comparator<NetworkItemEntry> comparator = switch (sort) {
            case NAME -> Comparator.comparing(TerminalView::displayName, String.CASE_INSENSITIVE_ORDER);
            case COUNT -> Comparator.comparingLong(NetworkItemEntry::count).reversed();
            case MOD -> Comparator.comparing(TerminalView::namespace)
                    .thenComparing(TerminalView::displayName, String.CASE_INSENSITIVE_ORDER);
        };
        // Name is the final tiebreak under every sort, so two items with the same count do not swap places
        // between packets — the same stability rule the routing sorts follow, for the same reason.
        visible.sort(descending
                ? comparator.reversed().thenComparing(TerminalView::displayName)
                : comparator.thenComparing(TerminalView::displayName));

        // Stable promotion keeps the chosen direction and tie-breaks intact within ordinary rows. Pins are
        // session state, independent of full resyncs; a fresh menu on reopen restores the selected sort (§4.6).
        visible.sort(Comparator.comparingLong((NetworkItemEntry entry) -> recent.rank(entry.resource().getItem()))
                .reversed());

        // Hold before grouping: a depleted variant must not collapse its group and slide later cells up.
        // Placeholders retain exact resource identity but no stock; release applies current filtering and pins.
        return group(heldOrder.update(visible, entries, hold), expanded);
    }

    /**
     * The same search, flat: every entry a query matches, most-held first (§6).
     *
     * <p>For {@link NetworkItemPicker}, and here rather than in it so that there is exactly one implementation
     * of §7's search vocabulary. The picker's box has to understand {@code @mod} and {@code #tag} for the same
     * reason the terminal's does — a player who has learnt the syntax once should not find it missing on the
     * screen where they are naming an item — and a second matcher would be a second place for the two to
     * disagree about what {@code >64} means.
     *
     * <p>No grouping, unlike {@link #build}: a picker writes one filter entry per click, and a pile of six
     * pickaxes collapsed into one row would be a row that cannot say which pickaxe it would write. Sorted by
     * count rather than by name because the item you are most likely to be naming is the one the network is
     * full of, and because the list is cut to a handful of rows — "most of these" belongs at the top of a list
     * that shows six of forty.
     */
    public static List<NetworkItemEntry> matching(List<NetworkItemEntry> entries, String query) {
        String[] terms = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<NetworkItemEntry> hits = new ArrayList<>();
        for (NetworkItemEntry entry : entries) {
            if (matches(entry, terms)) {
                hits.add(entry);
            }
        }
        hits.sort(Comparator.comparingLong(NetworkItemEntry::count)
                .reversed()
                .thenComparing(TerminalView::displayName, String.CASE_INSENSITIVE_ORDER));
        return hits;
    }

    /**
     * Collapses runs of non-stackables of the same item into one cell each (§4.13).
     *
     * <p>Only non-stackables, and only when there is more than one: a single diamond sword is a sword, and
     * hiding it behind a group header you have to open would be worse than the problem. Members keep the order
     * the sort put them in, so "sort by durability" orders inside a group as well as between groups.
     */
    private static List<TerminalCell> group(List<NetworkItemEntry> rows, Set<Item> expanded) {
        Map<Item, List<NetworkItemEntry>> byItem = new LinkedHashMap<>();
        List<TerminalCell> cells = new ArrayList<>(rows.size());

        for (NetworkItemEntry row : rows) {
            if (row.resource().getMaxStackSize() > 1) {
                continue;
            }
            byItem.computeIfAbsent(row.resource().getItem(), ignored -> new ArrayList<>()).add(row);
        }

        Set<Item> grouped = new HashSet<>();
        for (Map.Entry<Item, List<NetworkItemEntry>> entry : byItem.entrySet()) {
            if (entry.getValue().size() > 1) {
                grouped.add(entry.getKey());
            }
        }

        Set<Item> emitted = new HashSet<>();
        for (NetworkItemEntry row : rows) {
            Item item = row.resource().getItem();
            if (!grouped.contains(item)) {
                cells.add(TerminalCell.single(row));
                continue;
            }
            if (!emitted.add(item)) {
                // Its group already went out, in the position of its best-ranked member.
                continue;
            }

            List<NetworkItemEntry> members = byItem.get(item);
            boolean open = expanded.contains(item);
            cells.add(TerminalCell.group(members.get(0), members, open));
            if (open) {
                for (NetworkItemEntry member : members) {
                    cells.add(TerminalCell.single(member));
                }
            }
        }
        return cells;
    }

    /**
     * Remaining durability as a percentage, or 101 for something that has none.
     *
     * <p>Above every real percentage on purpose, so that {@code >50%} and {@code !damaged} treat something
     * that cannot wear out as whole rather than as broken. It backed the durability sort too until round 4
     * removed that; the search predicates are what keep it here.
     */
    static int durabilityPercent(NetworkItemEntry entry) {
        ItemStack stack = entry.resource().toStack(1);
        if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
            return 101;
        }
        return Math.round(100.0F * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
    }

    private static boolean matches(NetworkItemEntry entry, String[] terms) {
        for (String term : terms) {
            if (term.isEmpty()) {
                continue;
            }
            boolean negated = term.startsWith("!");
            String body = negated ? term.substring(1) : term;
            if (body.isEmpty() || isPrefixOnly(body)) {
                continue;
            }
            if (matchesTerm(entry, body) == negated) {
                return false;
            }
        }
        return true;
    }

    /** The prefixes of §7's search vocabulary, for {@link #isPrefixOnly}. */
    private static final String PREFIXES = "@#$*><";

    /**
     * Whether a term is a bare prefix with nothing after it yet — i.e. one keystroke into typing a real one.
     *
     * <p>Such a term contributes nothing rather than doing something, and the four prefixes used to disagree
     * about which nothing: {@code @} matched everything, because {@code "".contains("")} is true; {@code #}
     * matched anything carrying any tag at all; {@code $} and {@code *} matched nothing and emptied the grid.
     * A lone {@code >} fell through to a plain text match on the arrow and emptied it too — despite the comment
     * on {@link #compare} promising the opposite, which is what makes this the fix for that promise rather than
     * a new rule.
     *
     * <p>Skipping is the answer the surrounding loop already gives an empty term, and it is the one that keeps
     * the grid still while somebody types {@code @minecraft} a character at a time. Only the prefix alone is
     * treated this way: {@code >abc} is still a text match, as {@link #compare} documents.
     */
    private static boolean isPrefixOnly(String term) {
        return term.length() == 1 && PREFIXES.indexOf(term.charAt(0)) >= 0;
    }

    private static boolean matchesTerm(NetworkItemEntry entry, String term) {
        char prefix = term.charAt(0);
        String body = term.substring(1);
        switch (prefix) {
            case '@':
                return namespace(entry).contains(body);
            case '#':
                return hasTagMatching(entry.resource(), body);
            case '$':
                return !body.isEmpty() && tooltipText(entry.resource()).contains(body);
            case '*':
                return !body.isEmpty() && hasEnchantmentMatching(entry.resource(), body);
            case '>':
            case '<':
                Boolean comparison = compare(entry, prefix == '>', body);
                if (comparison != null) {
                    return comparison;
                }
                break;
            default:
                break;
        }

        // "damaged" is a keyword because §4.13 promises `!damaged`, but it still falls through to a name match,
        // so an item that genuinely has the word in its name is not lost to the keyword.
        if (term.equals("damaged") && isDamaged(entry.resource())) {
            return true;
        }
        return displayName(entry).toLowerCase(Locale.ROOT).contains(term);
    }

    /**
     * The numeric comparisons: {@code >64} on the stored count, {@code >50%} on remaining durability.
     *
     * <p>Returns {@code null} when the term was not actually a comparison — {@code >} followed by anything
     * else is then treated as ordinary text rather than silently matching nothing, because a player who typed
     * an arrow by accident should see their search behave, not see an empty grid.
     */
    private static Boolean compare(NetworkItemEntry entry, boolean greater, String body) {
        boolean percent = body.endsWith("%");
        String number = percent ? body.substring(0, body.length() - 1) : body;
        if (number.isEmpty()) {
            return null;
        }

        long value;
        try {
            value = Long.parseLong(number);
        } catch (NumberFormatException notANumber) {
            return null;
        }

        if (!percent) {
            return greater ? entry.count() > value : entry.count() < value;
        }

        ItemStack stack = entry.resource().toStack(1);
        if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
            // A non-damageable item has no durability to be above or below, so it matches neither direction.
            return false;
        }
        long remaining = Math.round(
                100.0 * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
        return greater ? remaining > value : remaining < value;
    }

    private static boolean isDamaged(ItemResource resource) {
        ItemStack stack = resource.toStack(1);
        return stack.isDamageableItem() && stack.getDamageValue() > 0;
    }

    /**
     * Whether any enchantment on the item — or stored in it, so enchanted books work — matches the fragment.
     *
     * <p>Matched against the enchantment's id path as well as its display name: {@code *mending} should work
     * whether or not the player has a resource pack that renames it.
     */
    private static boolean hasEnchantmentMatching(ItemResource resource, String fragment) {
        return matchesAnyEnchantment(resource.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY), fragment)
                || matchesAnyEnchantment(
                        resource.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY), fragment);
    }

    private static boolean matchesAnyEnchantment(ItemEnchantments enchantments, String fragment) {
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            String id = holder.getRegisteredName().toLowerCase(Locale.ROOT);
            if (id.contains(fragment)) {
                return true;
            }
            if (Enchantment.getFullname(holder, enchantments.getLevel(holder))
                    .getString()
                    .toLowerCase(Locale.ROOT)
                    .contains(fragment)) {
                return true;
            }
        }
        return false;
    }

    /** The item's whole tooltip as one lowercased string, cached (see the class comment). */
    private static String tooltipText(ItemResource resource) {
        String cached = TOOLTIP_CACHE.get(resource);
        if (cached != null) {
            return cached;
        }

        StringBuilder text = new StringBuilder();
        for (Component line : resource.toStack(1)
                .getTooltipLines(Item.TooltipContext.EMPTY, Minecraft.getInstance().player, TooltipFlag.NORMAL)) {
            text.append(line.getString().toLowerCase(Locale.ROOT)).append('\n');
        }
        String rendered = text.toString();
        TOOLTIP_CACHE.put(resource, rendered);
        return rendered;
    }

    /**
     * Whether any of the item's tags contains the fragment.
     *
     * <p>A substring match on the tag path rather than an exact id, because {@code #sword} should find
     * {@code minecraft:swords} without the player having to know the namespace or the plural.
     */
    private static boolean hasTagMatching(ItemResource resource, String fragment) {
        return resource.typeHolder()
                .tags()
                .anyMatch(tag -> tag.location().getPath().toLowerCase(Locale.ROOT).contains(fragment));
    }

    public static String displayName(NetworkItemEntry entry) {
        return entry.resource().getHoverName().getString();
    }

    public static String namespace(NetworkItemEntry entry) {
        return BuiltInRegistries.ITEM.getKey(entry.resource().getItem()).getNamespace();
    }
}
