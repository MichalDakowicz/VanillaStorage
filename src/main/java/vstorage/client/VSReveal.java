package vstorage.client;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import vstorage.block.NetworkNodeBlock;
import vstorage.block.StorageLinkBlock;
import vstorage.cosmetic.OutlineMath;
import vstorage.item.TunerItem;
import vstorage.network.PaintView;

/**
 * What the Tuner reveals while you hold it (OVERVIEW §4.12, §8, §4.2).
 *
 * <p>The promise is that maintenance never means breaking walls to find a trim: hold the Tuner and the wiring
 * shows itself, along with the bounds of the clusters your links have adopted.
 *
 * <p><b>An outline, not a cloud of dots.</b> Round 4: <i>"works good but how about an outline instead of
 * particles with a VERY sligh hue"</i>. It used to place one particle outside the centre of every exposed face,
 * which reads as a swarm hovering around the blocks rather than as a shape — and for a chest wall it was one
 * swarm per chest, so the thing a player most wants to see (where does this cluster end?) was the thing hardest
 * to make out. Particles now trace the <b>silhouette</b> of each revealed group: an edge is drawn only when it is
 * on the outside of the group, so a row of six chests is one long box and a wall of them is one rectangle. That
 * is what §4.2 has always called it — "a faint particle outline of cluster bounds".
 *
 * <p>Still particles rather than a drawn wireframe, and that is a deliberate choice rather than laziness. A line
 * pass would mean holding a vertex buffer open across 26.2's submit-based render pipeline, which is the part of
 * the game that has changed most between versions; the previous implementation of this class was already once
 * reported as revealing nothing at all, and particles are the mechanism that cannot break that way. The hue is
 * much fainter than it was, which is the other half of what was asked for.
 *
 * <p><b>Entirely client-side, and entirely derived.</b> Wiring is blockstates the client already has, and a
 * cluster is a flood fill over containers, which the client can also see. Nothing is asked of the server, so
 * holding the Tuner costs a server precisely nothing.
 *
 * <p>Bounded on every axis: a radius, a cap on how many blocks one fill may visit, a cap on the particles one
 * refresh may spend, and a refresh every half second rather than every frame. The Tuner is a tool you hold for a
 * moment, not a mode you play in.
 */
public final class VSReveal {
    /** How far around the player the reveal reaches. Far enough to see a wall, near enough to stay cheap. */
    private static final int RADIUS = 12;

    /** Ticks between refreshes. Particles live longer than this, so the outline looks continuous. */
    private static final int INTERVAL = 10;

    /** A hard stop on one cluster's flood fill, so a warehouse cannot stall the client thread. */
    private static final int MAX_CLUSTER = 512;

    /**
     * The most particles one refresh may spend.
     *
     * <p>An outline costs more per block than a dot did — up to twelve edges rather than six faces — and the
     * saving that pays for it is that interior edges are skipped, so a solid wall costs its perimeter rather
     * than its volume. This cap is the backstop for the shape that defeats that: a scattered spray of single
     * blocks, every one of which is all silhouette. Reached, it simply stops drawing, which degrades the picture
     * rather than the frame rate.
     */
    private static final int MAX_PARTICLES = 1_500;

    /**
     * The three colours, and they are much paler than they were.
     *
     * <p>Round 4 asked for "a VERY sligh hue", and the reason the old ones were wrong is not only that they were
     * saturated: an outline puts two or three times as many marks on screen as a dot per face did, so the same
     * intensity would read as brighter rather than as the same. Pale tints at a smaller scale keep the three
     * apart by hue — which is the one thing they have to do — without the reveal becoming the brightest thing in
     * the room.
     */
    private static final DustParticleOptions WIRING = new DustParticleOptions(0xE8B79A, 0.35F);

    /** Green, for containers a link has adopted. */
    private static final DustParticleOptions CLUSTER = new DustParticleOptions(0xB4E3B7, 0.3F);

    /**
     * Yellow, for wiring wearing a facade (§8).
     *
     * <p>The promise is that facades never hide the network from you: a disguised trim looks like the wall
     * until you hold the Tuner, and then it says where it is. Maintenance never means breaking walls to find
     * a trim. Kept the most visible of the three, because it is the one that is telling you something you could
     * not otherwise know.
     */
    private static final DustParticleOptions FACADED = new DustParticleOptions(0xFFE9A8, 0.4F);

    /**
     * How far along an edge the two marks sit, as a fraction.
     *
     * <p>Two per edge rather than three or five: at a third and two thirds they read as a dashed line, they meet
     * the neighbouring block's marks at a regular spacing along a long run, and they cost a sixth of what a
     * continuous line of particles would. Marks at the corners were tried first on paper and are worse — every
     * corner is shared by three edges, so they triple up and the outline beads at its joints.
     */
    private static final double[] EDGE_POINTS = {1.0 / 3.0, 2.0 / 3.0};

    /** How far outside the block's surface a mark sits, so it is in open air rather than inside the block. */
    private static final double SURFACE_OFFSET = 0.03;

    private static int ticks;

    private VSReveal() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener(VSReveal::onClientTick);
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null || minecraft.isPaused()) {
            return;
        }
        if (++ticks % INTERVAL != 0) {
            return;
        }
        if (!isHoldingTuner(player)) {
            return;
        }

        // Gathered first, drawn second, and that order is what makes an outline possible at all: an edge can
        // only be known to be interior once the whole group is known, so a single pass that drew as it walked
        // could never skip anything.
        LongOpenHashSet wiring = new LongOpenHashSet();
        LongOpenHashSet facaded = new LongOpenHashSet();
        LongOpenHashSet cluster = new LongOpenHashSet();

        BlockPos origin = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.offset(-RADIUS, -RADIUS, -RADIUS), origin.offset(RADIUS, RADIUS, RADIUS))) {
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof NetworkNodeBlock)) {
                continue;
            }

            long packed = pos.asLong();
            if (PaintView.facade(packed) != null) {
                facaded.add(packed);
            } else {
                wiring.add(packed);
            }
            // A link is also the entry point to its cluster, so the containers it adopted get outlined too.
            // The fill is the same rule the server uses — touching containers are one cluster — run against
            // what the client can see, which is enough for a picture and needs no packet.
            if (state.getBlock() instanceof StorageLinkBlock) {
                fillCluster(level, pos.immutable(), cluster);
            }
        }

        // The wiring's own silhouette is computed against every wiring block, facaded or not: a facaded trim in
        // the middle of a trim run is interior, and drawing a box round it would say it is the end of something.
        LongOpenHashSet allWiring = new LongOpenHashSet(wiring);
        allWiring.addAll(facaded);

        int budget = MAX_PARTICLES;
        budget = outline(level, wiring, allWiring, WIRING, budget);
        budget = outline(level, facaded, allWiring, FACADED, budget);
        outline(level, cluster, cluster, CLUSTER, budget);
    }

    private static boolean isHoldingTuner(LocalPlayer player) {
        return player.getMainHandItem().getItem() instanceof TunerItem
                || player.getOffhandItem().getItem() instanceof TunerItem;
    }

    /**
     * Flood-fills containers outward from a link position.
     *
     * <p>Client-side block entities only exist for loaded chunks, which is the right bound anyway: the reveal
     * describes what is in front of you.
     */
    private static void fillCluster(ClientLevel level, BlockPos from, LongOpenHashSet seen) {
        LongArrayList queue = new LongArrayList();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (Direction direction : Direction.values()) {
            long start = from.relative(direction).asLong();
            if (isContainer(level, cursor.set(start)) && seen.add(start)) {
                queue.add(start);
            }
        }

        int visited = 0;
        while (!queue.isEmpty() && visited < MAX_CLUSTER) {
            long packed = queue.removeLong(queue.size() - 1);
            visited++;
            cursor.set(packed);

            for (Direction direction : Direction.values()) {
                long next = cursor.relative(direction).asLong();
                BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos().set(next);
                if (isContainer(level, probe) && seen.add(next)) {
                    queue.add(next);
                }
            }
        }
    }

    /**
     * Whether the client should treat this block as a cluster member.
     *
     * <p>A {@code Container} block entity covers vanilla and nearly every modded chest. The tag is the second
     * half, and it is not decoration: a <b>Backpack Dock</b> (§4.9) holds its pack behind an item capability
     * rather than a {@code Container}, so on the first rule alone an empty dock in the middle of a chest wall
     * would read as a wall and the reveal would show two clusters where the server has one. Tags reach the
     * client, so asking the same {@code vstorage:cluster_members} question the server asks is both cheaper and
     * closer to the truth than enumerating our own blocks here.
     */
    private static boolean isContainer(ClientLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof Container
                || level.getBlockState(pos).is(vstorage.registry.VSTags.Blocks.CLUSTER_MEMBERS);
    }

    /**
     * Draws the silhouette of one group.
     *
     * <p>Every block contributes its twelve edges minus the ones that are inside the group, which is what turns
     * a set of boxes into one shape. See {@link #interior} for the rule.
     *
     * @param members  the blocks to draw
     * @param group    the set an edge is tested against, which is not always {@code members}: a facaded trim is
     *                 drawn in its own colour but is interior to the trim run it sits in
     * @param budget   particles left this refresh
     * @return what is left of the budget
     */
    private static int outline(
            ClientLevel level,
            LongOpenHashSet members,
            LongOpenHashSet group,
            DustParticleOptions colour,
            int budget) {
        // The silhouette rule and the point arithmetic live in OutlineMath, which has no Minecraft in it and a
        // test that asks the questions this pass cannot: does a run of three draw as one box, does an enclosed
        // block draw nothing. What is left here is the walk and the particles.
        OutlineMath.Membership membership =
                (x, y, z) -> group.contains(BlockPos.asLong(x, y, z));

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (LongIterator iterator = members.iterator(); iterator.hasNext(); ) {
            cursor.set(iterator.nextLong());
            int x = cursor.getX();
            int y = cursor.getY();
            int z = cursor.getZ();

            for (int along = OutlineMath.AXIS_X; along <= OutlineMath.AXIS_Z; along++) {
                for (int firstSide = 0; firstSide < 2; firstSide++) {
                    for (int secondSide = 0; secondSide < 2; secondSide++) {
                        if (OutlineMath.interior(membership, x, y, z, along, firstSide, secondSide)) {
                            continue;
                        }
                        for (double point : EDGE_POINTS) {
                            if (budget-- <= 0) {
                                return 0;
                            }
                            level.addParticle(
                                    colour,
                                    x + OutlineMath.coordinate(
                                            along, OutlineMath.AXIS_X, point, firstSide, secondSide,
                                            SURFACE_OFFSET),
                                    y + OutlineMath.coordinate(
                                            along, OutlineMath.AXIS_Y, point, firstSide, secondSide,
                                            SURFACE_OFFSET),
                                    z + OutlineMath.coordinate(
                                            along, OutlineMath.AXIS_Z, point, firstSide, secondSide,
                                            SURFACE_OFFSET),
                                    0.0,
                                    0.0,
                                    0.0);
                        }
                    }
                }
            }
        }
        return budget;
    }
}
