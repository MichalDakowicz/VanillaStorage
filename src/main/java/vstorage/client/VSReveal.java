package vstorage.client;

import it.unimi.dsi.fastutil.longs.LongArrayList;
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
import vstorage.item.TunerItem;

/**
 * What the Tuner reveals while you hold it (OVERVIEW §4.12, §8).
 *
 * <p>The promise is that maintenance never means breaking walls to find a trim: hold the Tuner and the wiring
 * shows itself, along with the bounds of the clusters your links have adopted. It is drawn as particles rather
 * than as a shader overlay, which is exactly what §4.2 describes ("a faint particle outline of cluster
 * bounds") and has the practical virtue of surviving every change to the render pipeline.
 *
 * <p><b>Entirely client-side, and entirely derived.</b> Wiring is blockstates the client already has, and a
 * cluster is a flood fill over containers, which the client can also see. Nothing is asked of the server, so
 * holding the Tuner costs a server precisely nothing.
 *
 * <p>Bounded on every axis: a radius, a cap on how many blocks one fill may visit, and a refresh every half
 * second rather than every frame. The Tuner is a tool you hold for a moment, not a mode you play in.
 */
public final class VSReveal {
    /** How far around the player the reveal reaches. Far enough to see a wall, near enough to stay cheap. */
    private static final int RADIUS = 12;

    /** Ticks between refreshes. Particles live longer than this, so the outline looks continuous. */
    private static final int INTERVAL = 10;

    /** A hard stop on one cluster's flood fill, so a warehouse cannot stall the client thread. */
    private static final int MAX_CLUSTER = 512;

    /** Copper, for the wiring — the same colour family the blocks themselves are. */
    private static final DustParticleOptions WIRING = new DustParticleOptions(0xE0703A, 0.7F);

    /** Green, for containers a link has adopted. */
    private static final DustParticleOptions CLUSTER = new DustParticleOptions(0x63C46B, 0.6F);

    /**
     * Yellow, for wiring wearing a facade (§8).
     *
     * <p>The promise is that facades never hide the network from you: a disguised trim looks like the wall
     * until you hold the Tuner, and then it says where it is. Maintenance never means breaking walls to find
     * a trim.
     */
    private static final DustParticleOptions FACADED = new DustParticleOptions(0xFFD24A, 0.8F);

    /**
     * How far outside a face a mark sits.
     *
     * <p>Just clear of the block, so the particle is in open air and visible, and not so far that two adjacent
     * blocks' marks land on top of each other and read as one.
     */
    private static final double FACE_OFFSET = 0.56;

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

        BlockPos origin = player.blockPosition();
        LongOpenHashSet clusterSeen = new LongOpenHashSet();

        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-RADIUS, -RADIUS, -RADIUS), origin.offset(RADIUS, RADIUS, RADIUS))) {
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof NetworkNodeBlock)) {
                continue;
            }

            mark(level, pos, FacadeStore.get(pos.asLong()) != null ? FACADED : WIRING);
            // A link is also the entry point to its cluster, so the containers it adopted get outlined too.
            // The fill is the same rule the server uses — touching containers are one cluster — run against
            // what the client can see, which is enough for a picture and needs no packet.
            if (state.getBlock() instanceof StorageLinkBlock) {
                fillCluster(level, pos.immutable(), clusterSeen);
            }
        }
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
            mark(level, cursor, CLUSTER);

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
     * Marks one block, on its exposed faces.
     *
     * <p><b>This is the whole of V8's "the Tuner reveals nothing".</b> It used to place a single particle at the
     * block's centre — inside a solid block, where the block itself is drawn over it and no camera outside can
     * ever see it. The gate, the flood fill and the colours were all correct; the picture was hidden inside the
     * thing it was describing. Particles now sit just <em>outside</em> each face whose neighbour is see-through,
     * which is also why a facaded trim in a wall still marks itself: the one face into the room is enough.
     *
     * <p>A block with no exposed face is skipped rather than marked at its centre. It is buried, nothing could
     * see the mark, and drawing one would be spending a particle to say nothing.
     */
    private static void mark(ClientLevel level, BlockPos pos, DustParticleOptions colour) {
        BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
        for (Direction face : Direction.values()) {
            neighbour.setWithOffset(pos, face);
            if (level.getBlockState(neighbour).isSolidRender()) {
                continue;
            }
            level.addParticle(
                    colour,
                    pos.getX() + 0.5 + face.getStepX() * FACE_OFFSET,
                    pos.getY() + 0.5 + face.getStepY() * FACE_OFFSET,
                    pos.getZ() + 0.5 + face.getStepZ() * FACE_OFFSET,
                    0.0,
                    0.0,
                    0.0);
        }
    }
}
