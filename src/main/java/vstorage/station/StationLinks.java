package vstorage.station;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;
import vstorage.block.NetworkNodeBlock;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NodeKind;
import vstorage.network.graph.WiringGraph;
import vstorage.network.sync.StationEntry;
import vstorage.registry.VSTags;

/**
 * What a Tool Link has adopted, derived from the world every time it is asked (OVERVIEW §4.10).
 *
 * <p><b>Nothing here is stored and nothing here is cached.</b> A Tool Link has no block entity, and that is a
 * deliberate echo of §3.1's reasoning about clusters: the adopted block belongs to somebody else — vanilla, or
 * another mod — so any saved mirror of it eventually lies. The furnace beside a Tool Link can be mined, replaced
 * with an anvil, or have its chunk unloaded, and none of those events reach us. Asking the world is the only
 * answer that cannot be stale.
 *
 * <p>Asking is also rare by construction, which is what makes it affordable (§10): the list is built when a
 * player opens the Workstations view and when a row is clicked, never on a tick. Six block reads per Tool Link,
 * and only for the Tool Links on one network.
 *
 * <p><b>The eligibility rule is §4.10's, verbatim: a block qualifies when it provides a menu.</b> Not a list of
 * supported stations — that is the one design decision in this file, and it is the spec's. A modded workstation
 * works with no compatibility patch, a campfire cannot be linked because it has no screen, and
 * {@code vstorage:unlinkable_stations} is the exception list for pack authors. Our own network blocks are the
 * single hard refusal, because a terminal that could open a terminal is a loop rather than a feature.
 */
public final class StationLinks {
    private StationLinks() {}

    /** The faces, in a fixed order, because {@link StationRules#adoptedFace} needs one that never changes. */
    private static final Direction[] FACES = Direction.values();

    /**
     * The workstation this Tool Link has adopted, or {@code null}.
     *
     * <p>Returns null for three different reasons — nothing beside it qualifies, its chunk is not loaded, or
     * another Tool Link with a lower position owns the station it touches — and the row a terminal draws tells
     * them apart, because "move this block one over" and "walk closer" are different errands.
     */
    public static @Nullable BlockPos stationOf(ServerLevel level, BlockPos linkPos) {
        if (!level.isLoaded(linkPos)) {
            return null;
        }

        boolean[] qualifies = new boolean[FACES.length];
        for (int face = 0; face < FACES.length; face++) {
            qualifies[face] = linkable(level, linkPos.relative(FACES[face]));
        }

        int adopted = StationRules.adoptedFace(qualifies);
        if (adopted == StationRules.NO_FACE) {
            return null;
        }

        BlockPos station = linkPos.relative(FACES[adopted]);
        return StationRules.claims(linkPos.asLong(), competitorsFor(level, station)) ? station : null;
    }

    /**
     * Whether a block may be adopted as a workstation (§4.10).
     *
     * <p>Reads the state's menu provider, which is the same question vanilla asks when you right-click the
     * block, so "if it has a UI it can be linked" is true by construction rather than by a list we maintain.
     */
    public static boolean linkable(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.getBlock() instanceof NetworkNodeBlock) {
            return false;
        }
        if (state.is(VSTags.Blocks.UNLINKABLE_STATIONS)) {
            return false;
        }
        return state.getMenuProvider(level, pos) != null;
    }

    /**
     * A station that may be opened, and the Tool Link that owns it.
     *
     * <p>Both halves travel together because the caller needs both: the provider opens the screen, and the link
     * is what banks the experience the screen produces (§4.10).
     */
    public record Adopted(BlockPos link, MenuProvider provider) {}

    /**
     * The station a click names, if a Tool Link on this network really does adopt it.
     *
     * <p>Re-derived rather than trusted from the client: the packet says which station was clicked, and this
     * checks it against the network the terminal is really on. A client that names a chest across the base gets
     * nothing.
     */
    public static @Nullable Adopted resolve(
            ServerLevel level, NetworkGraphData data, int network, BlockPos station) {
        if (network == WiringGraph.NO_NETWORK || !level.isLoaded(station)) {
            return null;
        }
        LongList links = data.wiring().stationsIn(network);
        for (int i = 0; i < links.size(); i++) {
            BlockPos linkPos = BlockPos.of(links.getLong(i));
            BlockPos adopted = stationOf(level, linkPos);
            if (adopted != null && adopted.equals(station)) {
                MenuProvider provider = level.getBlockState(station).getMenuProvider(level, station);
                return provider == null ? null : new Adopted(linkPos, provider);
            }
        }
        return null;
    }

    /** Whether this network offers anything at all, which is what puts the button on a terminal (§4.10). */
    public static boolean anyOn(ServerLevel level, NetworkGraphData data, int network) {
        if (network == WiringGraph.NO_NETWORK) {
            return false;
        }
        LongList links = data.wiring().stationsIn(network);
        for (int i = 0; i < links.size(); i++) {
            if (stationOf(level, BlockPos.of(links.getLong(i))) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Every station on a network, as the Workstations view lists them (§4.10).
     *
     * <p>A Tool Link whose station is missing is listed too, as a row with no station: "this block is not doing
     * anything" is the most useful thing a player can be told about it, and it is exactly the mistake the block
     * invites — a Tool Link placed one block too far from the furnace looks identical to a working one.
     */
    public static List<StationEntry> listOn(ServerLevel level, NetworkGraphData data, int network) {
        if (network == WiringGraph.NO_NETWORK) {
            return List.of();
        }

        LongList links = data.wiring().stationsIn(network);
        List<StationEntry> entries = new ArrayList<>(links.size());
        for (int i = 0; i < links.size(); i++) {
            entries.add(describe(level, BlockPos.of(links.getLong(i))));
        }
        // Sorted by the Tool Link's position, so a list a player has learned the shape of keeps that shape: the
        // graph holds its Tool Links in a hash set, which would otherwise reorder the rows between openings.
        entries.sort((left, right) -> Long.compare(left.linkPos(), right.linkPos()));
        return entries;
    }

    /**
     * One Tool Link, as a row.
     *
     * <p>The icon is the station block's own item, which is what makes a row recognisable at a glance and costs
     * nothing to send. When the station's chunk is not loaded there is no block to ask, so the row carries the
     * position and says so — §4.10 promises a greyed row rather than one that silently vanishes.
     */
    private static StationEntry describe(ServerLevel level, BlockPos linkPos) {
        BlockPos station = stationOf(level, linkPos);
        if (station == null) {
            // An unloaded Tool Link is a station we cannot describe rather than a Tool Link with no station, so
            // the row is greyed instead of accusing the player of having placed it wrong.
            boolean loaded = level.isLoaded(linkPos);
            return new StationEntry(linkPos.asLong(), linkPos.asLong(), ItemResource.EMPTY, loaded, false);
        }
        BlockState state = level.getBlockState(station);
        ItemStack icon = state.getBlock().asItem().getDefaultInstance();
        return new StationEntry(linkPos.asLong(), station.asLong(), ItemResource.of(icon), true, true);
    }

    /**
     * Every Tool Link touching {@code station}, for the 1:1 tie-break.
     *
     * <p>Read from the world rather than from the graph on purpose: a Tool Link is a Tool Link whether or not it
     * has been wired to anything, so a link on a different network — or on none — still competes for the
     * furnace. Otherwise which network you happened to be standing on would decide who owned it, and moving a
     * trim two rooms away could hand your furnace to a different link.
     */
    private static long[] competitorsFor(ServerLevel level, BlockPos station) {
        LongArrayList found = new LongArrayList(2);
        for (Direction face : FACES) {
            BlockPos neighbour = station.relative(face);
            if (!level.isLoaded(neighbour)) {
                continue;
            }
            BlockState state = level.getBlockState(neighbour);
            if (state.getBlock() instanceof NetworkNodeBlock node && node.nodeKind() == NodeKind.STATION) {
                found.add(neighbour.asLong());
            }
        }
        return found.toLongArray();
    }
}
