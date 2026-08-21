package vstorage.settings;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.state.BlockState;
import vstorage.config.VSConfig;
import vstorage.network.graph.PackedPos;
import vstorage.registry.VSTags;
import vstorage.routing.ClusterMode;

/**
 * Container-type defaults (OVERVIEW §5.5) — the whole of "ships pre-tuned".
 *
 * <p>A cluster that nobody has configured does not sit at 0/0: it inherits a priority from what it is made of,
 * so a drawer bank outranks a chest wall and a shulker archive sits below both, with no setup at all. The
 * mapping is tag-driven, which is the point — a third-party drawer joins
 * {@code vstorage:priority/drawer_like} and gets drawer-first behaviour with no code change on either side.
 *
 * <p><b>Resolved at query time, not baked into stored settings.</b> If defaults were written into a cluster's
 * record when it was created, a mod adding its blocks to a priority tag later would only affect clusters built
 * afterwards, and two identical-looking drawer banks would behave differently because of when they were placed.
 * Resolving on read costs a tag lookup per member and keeps the answer honest.
 *
 * <p><b>Mixed clusters take the best default they contain.</b> A drawer bank with a chest on the end is a
 * drawer bank; ranking it as a chest because of one member would make the common build behave worse than its
 * parts. A player who disagrees sets a priority explicitly, which always wins.
 *
 * <p><b>Furnace-likes are never auto-touched</b> (§4.2, §5.5). They expose an item handler, so they do join
 * clusters and their contents are listed — a furnace full of iron is iron you own and should be able to find —
 * but {@link #isAutomationSafe} keeps insert and extract off them even inside a mixed cluster. Vanilla ships no
 * tag for "has a fuel slot", and inventing a tenth mod tag to describe a rule nobody would want to change is
 * worse than the two {@code instanceof} checks it saves.
 */
public final class ContainerDefaults {
    /** §5.5, §4.13 — racks outrank even drawers, because nothing else wants a hundred swords. */
    private static final int RACK_PRIORITY = 25;

    /** §5.5 — drawer-like storage. Drawer-first out of the box. */
    private static final int DRAWER_PRIORITY = 20;

    /** §5.5 — high-capacity bulk storage. */
    private static final int BULK_PRIORITY = 10;

    /** §5.5 — an archive: reluctant to be filled, and strongly reluctant to be drained. */
    private static final int ARCHIVE_INSERT_PRIORITY = -10;

    private static final int ARCHIVE_EXTRACT_PRIORITY = -50;

    /** §5.5, §4.9 — a docked backpack: on the network, but never the first place a deposit lands. */
    private static final int DOCK_PRIORITY = -20;

    private ContainerDefaults() {}

    /**
     * The settings a cluster has before any player edit, i.e. the baseline that
     * {@link NetworkSettings#effectiveFor} layers authored values over.
     *
     * @param members the cluster's container positions, as the cluster cache derived them
     */
    public static ClusterSettings forCluster(ServerLevel level, LongSet members) {
        if (VSConfig.SERVER.noContainerDefaults.get() || members.isEmpty()) {
            // §13.6 strict.noContainerDefaults: every cluster starts at 0/0 and nothing is ordered unless a
            // player ordered it.
            return ClusterSettings.DEFAULT;
        }

        int insert = 0;
        int extract = 0;
        boolean sawAnyMember = false;
        boolean allAutomationUnsafe = true;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (LongIterator it = members.iterator(); it.hasNext();) {
            long packed = it.nextLong();
            cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            if (!level.isLoaded(cursor)) {
                // Offline members are not readable and must not force a load; their tags are simply not part of
                // this answer until the chunk is back (§3.3).
                continue;
            }

            BlockState state = level.getBlockState(cursor);
            sawAnyMember = true;
            if (isAutomationSafe(state)) {
                allAutomationUnsafe = false;
            }

            if (state.is(VSTags.Blocks.PRIORITY_RACK)) {
                insert = Math.max(insert, RACK_PRIORITY);
                extract = Math.max(extract, RACK_PRIORITY);
            } else if (state.is(VSTags.Blocks.PRIORITY_DRAWER_LIKE)) {
                insert = Math.max(insert, DRAWER_PRIORITY);
                extract = Math.max(extract, DRAWER_PRIORITY);
            } else if (state.is(VSTags.Blocks.PRIORITY_BULK)) {
                insert = Math.max(insert, BULK_PRIORITY);
                extract = Math.max(extract, BULK_PRIORITY);
            } else if (state.is(VSTags.Blocks.PRIORITY_DOCK)) {
                // Lowers the answer only, like an archive: a dock sitting against a drawer bank must not drag
                // the bank down to mobile-storage priority.
                insert = Math.min(insert, DOCK_PRIORITY);
                extract = Math.min(extract, DOCK_PRIORITY);
            } else if (state.is(VSTags.Blocks.PRIORITY_ARCHIVE)) {
                // Archives only lower the answer, and only while nothing better is present — a shulker sitting
                // against a drawer bank must not drag the bank down to archive priority.
                insert = Math.min(insert, ARCHIVE_INSERT_PRIORITY);
                extract = Math.min(extract, ARCHIVE_EXTRACT_PRIORITY);
            }
        }

        ClusterSettings defaults = ClusterSettings.DEFAULT
                .withInsertPriority(insert)
                .withExtractPriority(extract);

        // A cluster made only of furnace-likes has nothing routing may touch, so it says so as a mode rather
        // than by silently doing nothing — the Hub screen can then show "Read-only" and be right.
        return sawAnyMember && allAutomationUnsafe ? defaults.withMode(ClusterMode.READ_ONLY) : defaults;
    }

    /**
     * One block's own standing, for ordering the members <em>inside</em> a cluster.
     *
     * <p><b>This is S6, decided.</b> §5.5 is per-cluster throughout, so an Armory Rack on the end of a chest
     * wall lifted the whole wall to +25 and a deposited sword could still land in a chest. The reporter's
     * instinct — "it should have block priority not cluster priority" — was right about the outcome and would
     * have meant rewriting every priority in the mod if taken literally. This is the cheap two thirds of it:
     * priorities stay per-cluster for <em>which cluster wins</em>, and within the winning cluster the containers
     * are tried best-block-first. A rack in a chest wall now gets the sword, and no other number changes.
     *
     * <p>Deliberately the same ladder {@link #forCluster} uses, because they are answering the same question at
     * two scales, and two ladders that could disagree is one more than there should be.
     */
    public static int blockPriority(BlockState state) {
        if (state.is(VSTags.Blocks.PRIORITY_RACK)) {
            return RACK_PRIORITY;
        }
        if (state.is(VSTags.Blocks.PRIORITY_DRAWER_LIKE)) {
            return DRAWER_PRIORITY;
        }
        if (state.is(VSTags.Blocks.PRIORITY_BULK)) {
            return BULK_PRIORITY;
        }
        if (state.is(VSTags.Blocks.PRIORITY_DOCK)) {
            return DOCK_PRIORITY;
        }
        return state.is(VSTags.Blocks.PRIORITY_ARCHIVE) ? ARCHIVE_INSERT_PRIORITY : 0;
    }

    /**
     * Whether routing may insert into or extract from this container at all (§4.2).
     *
     * <p>False for furnace-likes and brewing stands: their input, fuel and output slots are a working state, and
     * a network that helpfully drained the coal out of a running furnace would be the single worst bug this mod
     * could ship. Their contents are still indexed and searchable — this is about movement, not visibility.
     */
    public static boolean isAutomationSafe(BlockState state) {
        return !(state.getBlock() instanceof AbstractFurnaceBlock)
                && !(state.getBlock() instanceof BrewingStandBlock);
    }
}
