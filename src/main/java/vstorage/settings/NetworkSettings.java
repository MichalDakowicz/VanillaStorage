package vstorage.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * Everything a player authored about a network, and the only part of the network that nothing can re-derive.
 *
 * <p>Two tables, keyed differently on purpose:
 *
 * <ul>
 *   <li><b>Cluster settings by link position</b> (OVERVIEW §5.4). Link positions are stable while the cluster
 *       grows and shrinks and while network ids renumber, so settings stay attached to the chest wall you
 *       configured rather than to a number that changes when you extend a trim run.</li>
 *   <li><b>Item reserves by hub position</b> (§5.3). A reserve is network-wide, and the hub <em>is</em> the
 *       network's identity — there is exactly one, and a graph without one is inert anyway. Keying by position
 *       rather than by network id means a table survives the network being split and rejoined; it also means
 *       breaking and replacing a hub in the same spot restores the table, which is the friendly outcome.</li>
 * </ul>
 *
 * <p>This lives in the level's saved data next to the wiring graph rather than in the hub's block entity. One
 * persistence surface is easier to keep correct than two, and cluster settings genuinely must not depend on a
 * hub existing: a chest wall configured before the hub was placed keeps its configuration.
 *
 * <p><b>Editing a cluster freezes its container defaults into it.</b> The Hub screen always sends a complete
 * record, built from the settings it was showing — which include the tag-driven defaults of §5.5. So an
 * untouched drawer bank tracks {@code vstorage:priority/drawer_like} forever, and one you have edited keeps
 * exactly the numbers you saw when you edited it. Both halves of that are what a player would predict; a
 * partially-authored record that silently moved underneath them would not be.
 */
public final class NetworkSettings {
    private final Long2ObjectMap<ClusterSettings> byLink = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<Object2IntMap<ItemResource>> reservesByHub = new Long2ObjectOpenHashMap<>();

    /**
     * Named Cluster Groups (§6, tab 5) — one set of settings that many clusters follow.
     *
     * <p>The fifty-drawer problem: a player with fifty drawer clusters should say "drawers are +20, whitelist
     * these tags" once, not fifty times. A group is therefore a settings <em>template</em>, and a cluster that
     * belongs to one follows it live: editing the group moves every member at once, which is the whole reason
     * the feature exists. A per-cluster copy made at assignment time would drift the moment the group changed.
     *
     * <p>Keyed by name because the name is what the player typed and what they see; renaming is delete-then-add
     * rather than a rename operation, which keeps membership honest — a cluster follows a name that exists.
     */
    private final Map<String, ClusterSettings> groups = new java.util.LinkedHashMap<>();

    /** One cluster's authored settings, as stored. */
    private record ClusterEntry(long link, ClusterSettings settings) {
        static final Codec<ClusterEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.LONG.fieldOf("link").forGetter(ClusterEntry::link),
                        ClusterSettings.CODEC.fieldOf("settings").forGetter(ClusterEntry::settings))
                .apply(instance, ClusterEntry::new));
    }

    /** One item's reserve on one network. */
    private record ReserveEntry(ItemResource item, int amount) {
        static final Codec<ReserveEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        ItemResource.CODEC.fieldOf("item").forGetter(ReserveEntry::item),
                        Codec.INT.fieldOf("amount").forGetter(ReserveEntry::amount))
                .apply(instance, ReserveEntry::new));
    }

    /** One hub's reserve table. */
    private record HubReserves(long hub, List<ReserveEntry> reserves) {
        static final Codec<HubReserves> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.LONG.fieldOf("hub").forGetter(HubReserves::hub),
                        ReserveEntry.CODEC.listOf().fieldOf("reserves").forGetter(HubReserves::reserves))
                .apply(instance, HubReserves::new));
    }

    /** One named Cluster Group, as stored. */
    private record GroupEntry(String name, ClusterSettings settings) {
        static final Codec<GroupEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.STRING.fieldOf("name").forGetter(GroupEntry::name),
                        ClusterSettings.CODEC.fieldOf("settings").forGetter(GroupEntry::settings))
                .apply(instance, GroupEntry::new));
    }

    /** The persisted form, as lists rather than maps so an unreadable entry fails at itself. */
    public record Saved(List<ClusterEntry> clusters, List<HubReserves> hubs, List<GroupEntry> groups) {
        public static final Codec<Saved> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        ClusterEntry.CODEC.listOf().optionalFieldOf("clusters", List.of()).forGetter(Saved::clusters),
                        HubReserves.CODEC.listOf().optionalFieldOf("hubs", List.of()).forGetter(Saved::hubs),
                        // Optional, so a world saved before groups existed loads without a migration step.
                        GroupEntry.CODEC.listOf().optionalFieldOf("groups", List.of()).forGetter(Saved::groups))
                .apply(instance, Saved::new));

        public static final Saved EMPTY = new Saved(List.of(), List.of(), List.of());
    }

    // ------------------------------------------------------------ persistence

    public Saved save() {
        List<ClusterEntry> clusters = new ArrayList<>(this.byLink.size());
        for (Long2ObjectMap.Entry<ClusterSettings> entry : this.byLink.long2ObjectEntrySet()) {
            clusters.add(new ClusterEntry(entry.getLongKey(), entry.getValue()));
        }

        List<HubReserves> hubs = new ArrayList<>(this.reservesByHub.size());
        for (Long2ObjectMap.Entry<Object2IntMap<ItemResource>> entry : this.reservesByHub.long2ObjectEntrySet()) {
            List<ReserveEntry> reserves = new ArrayList<>(entry.getValue().size());
            for (Object2IntMap.Entry<ItemResource> reserve : entry.getValue().object2IntEntrySet()) {
                reserves.add(new ReserveEntry(reserve.getKey(), reserve.getIntValue()));
            }
            if (!reserves.isEmpty()) {
                hubs.add(new HubReserves(entry.getLongKey(), reserves));
            }
        }

        List<GroupEntry> groups = new ArrayList<>(this.groups.size());
        for (Map.Entry<String, ClusterSettings> entry : this.groups.entrySet()) {
            groups.add(new GroupEntry(entry.getKey(), entry.getValue()));
        }

        return new Saved(clusters, hubs, groups);
    }

    public void load(Saved saved) {
        this.byLink.clear();
        this.reservesByHub.clear();
        this.groups.clear();
        for (GroupEntry entry : saved.groups()) {
            this.groups.put(entry.name(), entry.settings());
        }
        for (ClusterEntry entry : saved.clusters()) {
            this.byLink.put(entry.link(), entry.settings());
        }
        for (HubReserves hub : saved.hubs()) {
            Object2IntMap<ItemResource> table = new Object2IntOpenHashMap<>(hub.reserves().size());
            for (ReserveEntry reserve : hub.reserves()) {
                table.put(reserve.item(), reserve.amount());
            }
            this.reservesByHub.put(hub.hub(), table);
        }
    }

    // -------------------------------------------------------- cluster settings

    /** The authored settings for a cluster, or {@code null} when nobody has touched it. */
    public ClusterSettings authored(long linkPos) {
        return this.byLink.get(linkPos);
    }

    public boolean isAuthored(long linkPos) {
        return this.byLink.containsKey(linkPos);
    }

    /**
     * The settings routing should actually use, in the order a player would predict.
     *
     * <ol>
     *   <li>The cluster's <b>group</b>, if it is in one that still exists (§6, tab 5). Membership is the
     *       stronger statement: "this is one of my drawers" outranks whatever the row happened to say before
     *       it joined, and editing the group has to move every member or the feature is pointless.</li>
     *   <li>What the player <b>authored</b> on this cluster (§5.4).</li>
     *   <li>The <b>container-type defaults</b> resolved from tags (§5.5), for a cluster nobody has touched.</li>
     * </ol>
     *
     * <p>The group's own record carries the group name back out, so the screen can show which group a row
     * follows without a second lookup, and a cluster whose group was deleted quietly falls back to its own
     * settings rather than to nothing.
     */
    public ClusterSettings effectiveFor(ServerLevel level, long linkPos, LongSet members) {
        ClusterSettings authored = this.byLink.get(linkPos);
        if (authored != null) {
            ClusterSettings group = this.groups.get(authored.group());
            if (group != null) {
                return group.withGroup(authored.group());
            }
            return authored;
        }
        return ContainerDefaults.forCluster(level, members);
    }

    /**
     * Records a player's edit.
     *
     * @return {@code true} when something changed, so the caller knows whether to mark the save dirty
     */
    public boolean setAuthored(long linkPos, ClusterSettings settings) {
        ClusterSettings previous = this.byLink.put(linkPos, settings);
        return !settings.equals(previous);
    }

    /** Forgets a cluster's settings — for when its link is gone for good. */
    public boolean forgetCluster(long linkPos) {
        return this.byLink.remove(linkPos) != null;
    }

    public int authoredClusterCount() {
        return this.byLink.size();
    }

    // ------------------------------------------------------------------ groups

    /** Every named group and its template, in creation order. */
    public Map<String, ClusterSettings> groups() {
        return java.util.Collections.unmodifiableMap(this.groups);
    }

    public ClusterSettings group(String name) {
        return this.groups.get(name);
    }

    /** Creates or updates a group. Editing one moves every cluster that follows it, by design (§6, tab 5). */
    public boolean setGroup(String name, ClusterSettings settings) {
        if (name == null || name.isBlank()) {
            return false;
        }
        // Stored with its own name cleared: a group that belonged to a group would be a loop waiting to happen,
        // and the name is already the key.
        ClusterSettings previous = this.groups.put(name, settings.withGroup(ClusterSettings.NO_GROUP));
        return !settings.withGroup(ClusterSettings.NO_GROUP).equals(previous);
    }

    /**
     * Deletes a group and releases its members.
     *
     * <p>Membership is cleared rather than left dangling: a cluster pointing at a group that no longer exists
     * would look configured in the ladder and behave as if it were not, and "why is this chest ignoring its
     * priority" is exactly the kind of mystery §6 exists to prevent.
     */
    public boolean deleteGroup(String name) {
        ClusterSettings template = this.groups.remove(name);
        if (template == null) {
            return false;
        }
        for (Long2ObjectMap.Entry<ClusterSettings> entry : this.byLink.long2ObjectEntrySet()) {
            if (entry.getValue().group().equals(name)) {
                // The group's values are baked in on the way out, rather than the member falling back to
                // whatever it happened to hold before it joined. While it followed the group, the group's
                // priorities *were* its priorities (see effectiveFor), so releasing it any other way silently
                // renumbers the network the moment a group is deleted — which the first test round found as
                // "priority sometimes resets to 5,5". §6 tab 5 says members are released and keep working;
                // keeping working means keeping the numbers they were working with.
                entry.setValue(template.withGroup(ClusterSettings.NO_GROUP)
                        .withFilter(entry.getValue().filter()));
            }
        }
        return true;
    }

    /** How many clusters follow a group, for the tab's row summary. */
    public int membersOf(String name) {
        int count = 0;
        for (ClusterSettings settings : this.byLink.values()) {
            if (settings.group().equals(name)) {
                count++;
            }
        }
        return count;
    }

    // ---------------------------------------------------------------- reserves

    /** The reserve table for a network, keyed by its hub. Empty map when the hub has none; never null. */
    public Object2IntMap<ItemResource> reserves(long hubPos) {
        Object2IntMap<ItemResource> table = this.reservesByHub.get(hubPos);
        return table == null ? Object2IntMaps.emptyMap() : table;
    }

    /** How much of an item this network refuses to go below (§5.3). Zero when there is no reserve. */
    public int reserveOf(long hubPos, ItemResource item) {
        return this.reserves(hubPos).getInt(item);
    }

    /**
     * Sets or clears a reserve.
     *
     * @param amount the floor; zero or less removes the entry rather than storing a reserve that means nothing
     * @return {@code true} when something changed
     */
    public boolean setReserve(long hubPos, ItemResource item, int amount) {
        if (amount <= 0) {
            Object2IntMap<ItemResource> table = this.reservesByHub.get(hubPos);
            if (table == null) {
                return false;
            }
            boolean removed = table.removeInt(item) != 0;
            if (table.isEmpty()) {
                this.reservesByHub.remove(hubPos);
            }
            return removed;
        }

        Object2IntMap<ItemResource> table = this.reservesByHub.get(hubPos);
        if (table == null) {
            table = new Object2IntOpenHashMap<>(4);
            this.reservesByHub.put(hubPos, table);
        }
        return table.put(item, amount) != amount;
    }

    /** Every reserve on one network, for the Reserves tab (§6, tab 4). */
    public Map<ItemResource, Integer> reserveView(long hubPos) {
        return Map.copyOf(this.reserves(hubPos));
    }

    /**
     * How much of {@code available} may be taken without breaking the reserve.
     *
     * <p>The single arithmetic both callers share (§5.3): automation asks for the capped figure and silently
     * routes around the rest, while a player is offered the same number as "this would leave you below your
     * reserve" and may confirm past it. Two code paths for one rule is how they drift.
     */
    public static int allowedByReserve(int available, int reserve, int requested) {
        int spare = Math.max(0, available - Math.max(0, reserve));
        return Math.min(requested, spare);
    }
}
