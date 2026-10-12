package vstorage.client.screen;

import java.util.List;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.network.sync.NetworkItemEntry;

/**
 * One drawable cell of the terminal grid (OVERVIEW §7, §4.13).
 *
 * <p>Most cells are one item, and for stackables that is the whole story. Non-stackables are the reason this
 * type exists: a hundred looted stone axes are a hundred distinct resources — different damage, different
 * enchantments, different names — and drawn one per cell they bury everything else in the network. So they
 * collapse into a <b>group</b>: one cell reading "Iron Pickaxe ×12", which expands in place into its members.
 *
 * <p>The grouping is presentation only. The network stores what it stores, the index counts what it counts,
 * and a withdrawal names one exact resource either way — a group header is not a thing you can take.
 *
 * @param entry    the row this cell draws. For a group, the member shown on the front of the pile
 * @param members  the group's rows, most interesting first; empty for an ordinary cell
 * @param total    how many items the cell stands for: the entry's count, or the group's sum
 * @param expanded whether a group is currently showing its members below it
 */
public record TerminalCell(NetworkItemEntry entry, List<NetworkItemEntry> members, long total, boolean expanded) {

    public static TerminalCell single(NetworkItemEntry entry) {
        return new TerminalCell(entry, List.of(), entry.count(), false);
    }

    public static TerminalCell group(NetworkItemEntry front, List<NetworkItemEntry> members, boolean expanded) {
        long total = 0;
        for (NetworkItemEntry member : members) {
            total += member.count();
        }
        // Held grids retain depleted variants as placeholders. Keep the header's icon and availability
        // based on a live member without moving any member cell or collapsing the group until release.
        if (front.count() <= 0) front = members.stream().filter(member -> member.count() > 0).findFirst().orElse(front);
        return new TerminalCell(front, members, total, expanded);
    }

    public boolean isGroup() {
        return !this.members.isEmpty();
    }

    public ItemResource resource() {
        return this.entry.resource();
    }
}
