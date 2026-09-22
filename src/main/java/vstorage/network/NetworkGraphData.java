package vstorage.network;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;
import vstorage.VanillaStorage;
import vstorage.crafting.CraftingJobs;
import vstorage.index.IndexScanner;
import vstorage.index.NetworkItemIndex;
import vstorage.network.graph.ClusterCache;
import vstorage.network.graph.NetworkStatus;
import vstorage.config.VSConfig;
import vstorage.block.entity.StorageMonitorBlockEntity;
import vstorage.cosmetic.TrimColor;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import vstorage.network.graph.NodeKind;
import vstorage.cosmetic.CosmeticState;
import vstorage.cosmetic.FaceMask;
import vstorage.cosmetic.FaceOverlay;
import vstorage.network.payload.CableCutPayload;
import vstorage.network.payload.CosmeticSyncPayload;
import vstorage.network.graph.RateWindow;
import vstorage.network.graph.PackedPos;
import vstorage.network.graph.WiringGraph;
import vstorage.wireless.UplinkTracker;
import vstorage.settings.NetworkSettings;

/**
 * Per-level saved data holding the network graph (OVERVIEW §10).
 *
 * <p>Two things are persisted, and the difference matters:
 *
 * <ul>
 *   <li><b>The wiring graph is saved.</b> Trims, links, hubs and terminals are our own blocks, so their
 *       placement and removal are hooks we own, and keeping the graph on disk is what lets a network survive
 *       chunk unloads instead of dissolving the moment you walk away.</li>
 *   <li><b>Cluster membership is not saved.</b> It is derived on demand and cached (see {@link ClusterCache}),
 *       because containers are other people's blocks and any persisted mirror of them would eventually be a
 *       lie. What <em>is</em> saved is the list of Tuner exclusions, since that is a player decision and
 *       nothing else can re-derive it.</li>
 * </ul>
 *
 * <p>Positions are packed {@code BlockPos} longs throughout. The graph core duplicates that packing so it can
 * be tested without the game, and {@code PackedPosSelfCheck} refuses to let the mod start if the duplication
 * ever drifts.
 */
public class NetworkGraphData extends SavedData {
    /** Compact long-array form, so a network of ten thousand trims is one NBT long array rather than a list of tags. */
    private static final Codec<long[]> PACKED_POSITIONS =
            Codec.LONG_STREAM.xmap(LongStream::toArray, Arrays::stream);

    private static final Codec<NodeKind> NODE_KIND = Codec.STRING.comapFlatMap(
            name -> {
                NodeKind kind = NodeKind.byName(name);
                return kind == null
                        ? DataResult.error(() -> "Unknown Vanilla Storage node kind: " + name)
                        : DataResult.success(kind);
            },
            NodeKind::getSerializedName);

    /**
     * One kind and every position holding it. A list of groups rather than a map keyed by kind, so the format
     * stays an ordinary record and an unknown kind from a future version fails loudly at one group instead of
     * corrupting the map.
     */
    private record KindGroup(NodeKind kind, long[] positions) {
        static final Codec<KindGroup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        NODE_KIND.fieldOf("kind").forGetter(KindGroup::kind),
                        PACKED_POSITIONS.fieldOf("positions").forGetter(KindGroup::positions))
                .apply(instance, KindGroup::new));
    }

    public static final SavedDataType<NetworkGraphData> TYPE = new SavedDataType<>(
            VanillaStorage.id("network_graph"),
            NetworkGraphData::new,
            NetworkGraphData::codecFor);

    private final @Nullable ServerLevel level;
    private final WiringGraph wiring = new WiringGraph();
    private final LongSet excludedContainers = new LongOpenHashSet();

    /**
     * The dye on each coloured node (§8, §3.2). Undyed positions are simply absent.
     *
     * <p>Persisted with the wiring, and for the same reason: with {@code colorSegregation} on, a colour is part
     * of what connects to what, and connectivity that had to read blockstates would be wrong for every chunk
     * that happens to be unloaded.
     */
    private final Long2ByteMap colors = new Long2ByteOpenHashMap();

    /**
     * Paint by position (§8) — the facade donor and the face mask together.
     *
     * <p>Stored with the wiring rather than on the blocks: paint must survive a chunk unload, and putting a
     * block entity on the trim — the block you place hundreds of — to hold one record would cost far more than
     * a map entry per painted block.
     *
     * <p><b>Sparse, and absent means "as designed".</b> A position with no entry is not blank; it draws the faces
     * its block was designed with ({@code FaceOverlay.defaultMask}). That is why a base with two hundred
     * untouched terminals saves nothing at all, and it is why {@link #setFaceMask} deletes an entry that has
     * become blank rather than storing a zero.
     */
    private final it.unimi.dsi.fastutil.longs.Long2ObjectMap<CosmeticState> paint =
            new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();

    /**
     * Cut cable faces by position (§4.16).
     *
     * <p>Saved beside the dyes, and for exactly the same reason: with a cut in the middle of a run, connectivity
     * depends on it, and connectivity that had to read blockstates would be wrong for every chunk that happens to
     * be unloaded. A cut is also the one thing about a cable that nothing can re-derive — it is a decision.
     *
     * <p>Sparse. A cable with nothing cut is absent, which is every cable in almost every base.
     */
    private final it.unimi.dsi.fastutil.longs.Long2ByteMap cableCuts =
            new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap();
    /**
     * Experience banked by each Tool Link (§4.10). A link with none is simply absent.
     *
     * <p>Saved here rather than in a block entity on the Tool Link, on the same reasoning as cluster settings
     * and facades: one persistence surface is easier to keep correct than two, and the Tool Link has no other
     * reason to exist as a block entity — everything else about it is derived from the world. What is <em>not</em>
     * derivable is a number a player has earned, which is exactly what belongs in saved data.
     */
    private final it.unimi.dsi.fastutil.longs.Long2IntMap xpBanks =
            new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();

    /**
     * The feed filter on each Tool Link (§4.10). A link with none is absent, and absent means "do nothing".
     *
     * <p>Saved beside the wiring for the same reason cluster settings are: a configuration a player wrote is
     * exactly the thing nothing else can re-derive. It is also what keeps the Tool Link free of a block entity.
     */
    private final it.unimi.dsi.fastutil.longs.Long2ObjectMap<vstorage.settings.ItemFilter> feedFilters =
            new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();

    /** §4.10 — network feeding, driven from the level tick like the nodes. Transient: it holds rate limits. */
    private final vstorage.station.StationFeeder feeder = new vstorage.station.StationFeeder();

    private final ClusterCache clusters;
    private final NetworkItemIndex index = new NetworkItemIndex();
    private final IndexScanner scanner = new IndexScanner();
    private final NetworkSettings settings = new NetworkSettings();

    /**
     * Structural rebuilds over the last minute, for the Diagnostics tab (§6, tab 6).
     *
     * <p>Deliberately not persisted: a rate is a statement about now, and one restored from a save would
     * describe a session that is over.
     */
    private final RateWindow rebuilds = new RateWindow();

    /** Placement hints waiting for the graph to settle (§11). Transient, like the rate window above it. */
    private final PlacementNotices notices = new PlacementNotices();

    /**
     * Monitors in this level, by position (§4.8). Transient: block entities re-register themselves on load.
     *
     * <p>Kept here rather than derived from the graph because a monitor is a {@code TERMINAL}-kind node like
     * any other access block, and walking every access block once per tick to ask "are you a monitor" would be
     * exactly the per-tick traversal §10 forbids.
     */
    private final LongSet monitors = new LongOpenHashSet();

    /**
     * Blocks in this level that act on their own, by position (§4.7, §4.14). Transient, like the monitor set.
     *
     * <p>The three automation nodes, and a Salvage Bench with its automation switched on — everything
     * implementing {@link vstorage.automation.TickingNode}. These are the only blocks in the mod that act without
     * a player, and this set is how they do it without a ticker each: one walk of a small set per tick, and each
     * one's own rate limit is the first thing checked. A level with none reads {@code isEmpty} and stops, so the
     * promise of §10 — that the mod costs nothing when nothing is happening — survives adding automation.
     */
    private final LongSet nodes = new LongOpenHashSet();

    /**
     * The crafting jobs this level is running (§4.6). Transient, like the sets above it.
     *
     * <p>Not persisted on purpose: a job's steps name recipes by an id derived from the loaded recipe set, so
     * one restored across a datapack change would be a plan that no longer means what it said. See
     * {@link CraftingJobs}.
     */
    private final CraftingJobs jobs = new CraftingJobs();

    /**
     * Whether each Beacon Uplink in this level currently has a beacon (§4.11). Transient, and deliberately so:
     * it is a cache of what the world says, and a saved copy would be wrong the first time somebody dismantled
     * a beacon in an unloaded chunk. See {@link UplinkTracker}.
     */
    private final UplinkTracker uplinks = new UplinkTracker();

    /**
     * The chunks this level holds loaded for its networks (§3.3). Transient: the tickets themselves are
     * persisted by NeoForge, and this is only the bookkeeping that decides what to add and give back.
     */
    private final ChunkKeeper chunks = new ChunkKeeper();

    private long lastMonitorVersion = Long.MIN_VALUE;

    public NetworkGraphData(@Nullable ServerLevel level) {
        this.level = level;
        // Without a level there is nothing to scan; a cluster is then whatever was already known, which is the
        // right answer for the brief window where saved data exists outside a level.
        // Colour segregation lives in the graph's adjacency rule rather than in every walk that uses it, so
        // "differently-coloured trims do not connect" holds for merges, splits and re-walks alike (§13, Q4).
        this.wiring.index().setConnectionRule(this::connects);
        this.clusters = new ClusterCache(level == null
                ? (linkPos, previousMembers, out) -> out.addAll(previousMembers)
                : new ContainerClusterScanner(level, this.excludedContainers));
    }

    /** The graph for one level, creating it on first use. */
    public static NetworkGraphData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    // ------------------------------------------------------------ persistence

    private static Codec<NetworkGraphData> codecFor(@Nullable ServerLevel level) {
        return RecordCodecBuilder.create(instance -> instance.group(
                        KindGroup.CODEC.listOf()
                                .optionalFieldOf("wiring", List.of())
                                .forGetter(NetworkGraphData::wiringGroups),
                        PACKED_POSITIONS
                                .optionalFieldOf("excluded_containers", new long[0])
                                .forGetter(NetworkGraphData::excludedArray),
                        NetworkSettings.Saved.CODEC
                                .optionalFieldOf("settings", NetworkSettings.Saved.EMPTY)
                                .forGetter(data -> data.settings.save()),
                        // One list per colour, so the common case — a world with no dyes at all — writes
                        // nothing, and a world with three colours writes three arrays rather than a map entry
                        // per block.
                        ColorGroup.CODEC
                                .listOf()
                                .optionalFieldOf("colors", List.of())
                                .forGetter(NetworkGraphData::colorGroups),
                        PaintEntry.CODEC
                                .listOf()
                                .optionalFieldOf("facades", List.of())
                                .forGetter(NetworkGraphData::paintEntries),
                        CutEntry.CODEC
                                .listOf()
                                .optionalFieldOf("cable_cuts", List.of())
                                .forGetter(NetworkGraphData::cutEntries),
                        XpEntry.CODEC
                                .listOf()
                                .optionalFieldOf("xp_banks", List.of())
                                .forGetter(NetworkGraphData::xpEntries),
                        FeedEntry.CODEC
                                .listOf()
                                .optionalFieldOf("station_feeds", List.of())
                                .forGetter(NetworkGraphData::feedEntries))
                .apply(instance, (groups, excluded, settings, colors, paint, cuts, xp, feeds) ->
                        load(level, groups, excluded, settings, colors, paint, cuts, xp, feeds)));
    }

    /** One dye and every position wearing it. */
    private record ColorGroup(TrimColor color, long[] positions) {
        static final Codec<ColorGroup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        TrimColor.CODEC.fieldOf("color").forGetter(ColorGroup::color),
                        PACKED_POSITIONS.fieldOf("positions").forGetter(ColorGroup::positions))
                .apply(instance, ColorGroup::new));
    }

    private List<ColorGroup> colorGroups() {
        java.util.Map<TrimColor, it.unimi.dsi.fastutil.longs.LongArrayList> byColor =
                new java.util.EnumMap<>(TrimColor.class);
        for (Long2ByteMap.Entry entry : this.colors.long2ByteEntrySet()) {
            byColor.computeIfAbsent(
                            TrimColor.byOrdinal(entry.getByteValue()),
                            ignored -> new it.unimi.dsi.fastutil.longs.LongArrayList())
                    .add(entry.getLongKey());
        }

        List<ColorGroup> groups = new ArrayList<>(byColor.size());
        byColor.forEach((color, positions) -> groups.add(new ColorGroup(color, positions.toLongArray())));
        return groups;
    }

    /**
     * One painted position and what is on it.
     *
     * <p>The field is still called {@code facades} and {@code donor} is still optional-with-a-default, so a world
     * saved before face masks existed loads with no migration step: every old entry has a donor and no mask, which
     * is exactly what it meant. Renaming the field would have cost every existing world its camouflage.
     */
    private record PaintEntry(long pos, java.util.Optional<BlockState> donor, int faceMask) {
        static final Codec<PaintEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.LONG.fieldOf("pos").forGetter(PaintEntry::pos),
                        BlockState.CODEC.optionalFieldOf("donor").forGetter(PaintEntry::donor),
                        Codec.INT
                                .optionalFieldOf("face_mask", CosmeticState.NO_FACE_OVERRIDE)
                                .forGetter(PaintEntry::faceMask))
                .apply(instance, PaintEntry::new));
    }

    private List<PaintEntry> paintEntries() {
        List<PaintEntry> entries = new ArrayList<>(this.paint.size());
        for (it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<CosmeticState> entry :
                this.paint.long2ObjectEntrySet()) {
            CosmeticState state = entry.getValue();
            entries.add(new PaintEntry(
                    entry.getLongKey(),
                    java.util.Optional.ofNullable(state.donor()),
                    state.faceMask()));
        }
        return entries;
    }

    /** One cable and the faces a Tuner has cut on it (§4.16). */
    private record CutEntry(long pos, int faces) {
        static final Codec<CutEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.LONG.fieldOf("pos").forGetter(CutEntry::pos),
                        Codec.INT.fieldOf("faces").forGetter(CutEntry::faces))
                .apply(instance, CutEntry::new));
    }

    private List<CutEntry> cutEntries() {
        List<CutEntry> entries = new ArrayList<>(this.cableCuts.size());
        for (Long2ByteMap.Entry entry : this.cableCuts.long2ByteEntrySet()) {
            entries.add(new CutEntry(entry.getLongKey(), FaceMask.clamp(entry.getByteValue())));
        }
        return entries;
    }

    /** One Tool Link and the experience it is holding (§4.10). */
    private record XpEntry(long pos, int points) {
        static final Codec<XpEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.LONG.fieldOf("pos").forGetter(XpEntry::pos),
                        Codec.INT.fieldOf("points").forGetter(XpEntry::points))
                .apply(instance, XpEntry::new));
    }

    private List<XpEntry> xpEntries() {
        List<XpEntry> entries = new ArrayList<>(this.xpBanks.size());
        for (it.unimi.dsi.fastutil.longs.Long2IntMap.Entry entry : this.xpBanks.long2IntEntrySet()) {
            if (entry.getIntValue() > 0) {
                entries.add(new XpEntry(entry.getLongKey(), entry.getIntValue()));
            }
        }
        return entries;
    }

    /** One Tool Link and what it feeds its station (§4.10). */
    private record FeedEntry(long pos, vstorage.settings.ItemFilter filter) {
        static final Codec<FeedEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.LONG.fieldOf("pos").forGetter(FeedEntry::pos),
                        vstorage.settings.ItemFilter.CODEC.fieldOf("filter").forGetter(FeedEntry::filter))
                .apply(instance, FeedEntry::new));
    }

    private List<FeedEntry> feedEntries() {
        List<FeedEntry> entries = new ArrayList<>(this.feedFilters.size());
        for (it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<vstorage.settings.ItemFilter> entry :
                this.feedFilters.long2ObjectEntrySet()) {
            if (!entry.getValue().isEmpty()) {
                entries.add(new FeedEntry(entry.getLongKey(), entry.getValue()));
            }
        }
        return entries;
    }

    private static NetworkGraphData load(
            @Nullable ServerLevel level,
            List<KindGroup> groups,
            long[] excluded,
            NetworkSettings.Saved settings,
            List<ColorGroup> colors,
            List<PaintEntry> paint,
            List<CutEntry> cuts,
            List<XpEntry> xp,
            List<FeedEntry> feeds) {
        NetworkGraphData data = new NetworkGraphData(level);
        data.settings.load(settings);
        for (long position : excluded) {
            data.excludedContainers.add(position);
        }
        // Colours before the wiring: the rule is consulted as each position is added, so loading them
        // afterwards would rebuild the whole graph as if nothing were dyed.
        for (ColorGroup group : colors) {
            for (long position : group.positions()) {
                data.colors.put(position, (byte) group.color().ordinal());
            }
        }
        for (KindGroup group : groups) {
            for (long position : group.positions()) {
                data.wiring.place(position, group.kind());
            }
        }
        for (PaintEntry entry : paint) {
            CosmeticState state = new CosmeticState(entry.donor().orElse(null), entry.faceMask());
            if (!state.isBlank()) {
                data.paint.put(entry.pos(), state);
            }
        }
        // Before the wiring would have been wrong for the dyes and is wrong here too — except that place()
        // consults the rule as each position joins, so the cuts have to be in place first or a cut run would
        // load as one network and be split only by the next edit anybody made. See the ordering note above.
        for (CutEntry entry : cuts) {
            int mask = FaceMask.clamp(entry.faces());
            if (mask != FaceMask.NONE) {
                data.cableCuts.put(entry.pos(), (byte) mask);
            }
        }
        for (XpEntry entry : xp) {
            data.xpBanks.put(entry.pos(), entry.points());
        }
        for (FeedEntry entry : feeds) {
            data.feedFilters.put(entry.pos(), entry.filter());
        }
        // Loading is not a player edit, so nothing is left pending: the graph is already whole.
        data.wiring.flush();
        return data;
    }

    private List<KindGroup> wiringGroups() {
        List<KindGroup> groups = new ArrayList<>(NodeKind.values().length);
        for (NodeKind kind : NodeKind.values()) {
            LongList positions = this.positionsOf(kind);
            if (!positions.isEmpty()) {
                groups.add(new KindGroup(kind, positions.toLongArray()));
            }
        }
        return groups;
    }

    /**
     * Every position of one kind, level-wide. Trims are not indexed by kind (they are the bulk of the graph
     * and nothing needs them as a set), so they are gathered from the graph itself here, which only the save
     * path pays for.
     */
    private LongList positionsOf(NodeKind kind) {
        if (kind != NodeKind.TRIM) {
            return new LongArrayList(this.wiring.positionsOfKind(kind));
        }
        LongArrayList trims = new LongArrayList();
        for (LongIterator it = this.wiring.positions().iterator(); it.hasNext();) {
            long position = it.nextLong();
            if (this.wiring.kindAt(position) == NodeKind.TRIM) {
                trims.add(position);
            }
        }
        return trims;
    }

    private long[] excludedArray() {
        return this.excludedContainers.toLongArray();
    }

    // -------------------------------------------------------------- mutations

    /**
     * Records one of our blocks joining the graph.
     *
     * <p>Handles being <em>replaced in place</em> by another of our blocks — a trim swapped for a hub, say. That
     * is not a new node, it is the same position changing role, so connectivity must not be touched. Getting this
     * wrong is silent and nasty: the position is already occupied, so a naive add is refused and the graph quietly
     * keeps believing a trim is there.
     */
    public boolean place(BlockPos pos, NodeKind kind) {
        long packed = pos.asLong();

        NodeKind existing = this.wiring.kindAt(packed);
        if (existing != null) {
            if (existing == kind) {
                return false;
            }
            this.wiring.setKind(packed, kind);
            this.onLinkRoleChanged(packed, existing, kind);
            this.setDirty();
            return true;
        }

        if (!this.wiring.place(packed, kind)) {
            return false;
        }
        if (kind == NodeKind.LINK) {
            // A fresh link has no cached cluster yet; the first query fills it.
            this.clusters.invalidate(packed);
            // Open terminals watch the index's change counter, and a new cluster is a change to what they are
            // looking at even before anything has been scanned out of it.
            this.index.bumpVersion();
        } else if (kind == NodeKind.TERMINAL) {
            // An access block joining changes what an open screen should say without moving an item: an Artisan
            // Bench is what puts the Craft button on every terminal (§4.6), and the version is how they hear.
            this.index.bumpVersion();
        }
        this.setDirty();
        return true;
    }

    private void onLinkRoleChanged(long packed, NodeKind from, NodeKind to) {
        if (from == NodeKind.LINK) {
            this.clusters.forget(packed);
            this.index.forget(packed);
        }
        if (to == NodeKind.LINK) {
            this.clusters.invalidate(packed);
        }
    }

    /** Records one of our blocks leaving the graph. */
    public boolean remove(BlockPos pos) {
        long packed = pos.asLong();
        NodeKind kind = this.wiring.kindAt(packed);
        if (!this.wiring.remove(packed)) {
            return false;
        }
        if (kind == NodeKind.LINK) {
            this.clusters.forget(packed);
            // The snapshot goes with the cluster: a link that is gone has no contents to remember, and leaving
            // one behind would keep phantom items in every terminal on the network.
            this.index.forget(packed);
        } else if (kind == NodeKind.TERMINAL) {
            this.index.bumpVersion();
        }
        this.setDirty();
        return true;
    }

    /**
     * Toggles a container's exclusion (OVERVIEW §3.1). This is the only thing the Tuner does to storage, and
     * the only per-container state that has to be saved.
     *
     * @return {@code false} when the container was already in that state
     */
    public boolean setExcluded(BlockPos pos, boolean excluded) {
        long packed = pos.asLong();
        boolean changed = excluded ? this.excludedContainers.add(packed) : this.excludedContainers.remove(packed);
        if (!changed) {
            return false;
        }
        // Excluding a container splits the cluster it was bridging, so both sides have to be re-derived.
        this.clusters.invalidateAt(packed);
        this.setDirty();
        return true;
    }

    public boolean isExcluded(BlockPos pos) {
        return this.excludedContainers.contains(pos.asLong());
    }

    /**
     * A container near a cached cluster changed; the cluster is re-derived on next use.
     *
     * <p>Also where an exclusion is retired. Exclusions are keyed by position (§3.1), so one left behind by a
     * broken container would silently exclude whatever a player builds in that spot next — they would place a
     * chest against their wall and it would refuse to join, with nothing on screen to explain why.
     */
    public void onContainerChanged(BlockPos pos) {
        long packed = pos.asLong();
        this.clusters.invalidateAt(packed);

        if (this.excludedContainers.contains(packed) && this.level != null && this.level.isLoaded(pos)) {
            if (this.level.getBlockState(pos).isAir()) {
                this.excludedContainers.remove(packed);
                this.setDirty();
            }
        }
    }

    /**
     * A chunk came back. Clusters reaching into it were carried over unverified while it was away, so they
     * are re-derived on next use (OVERVIEW §3.3).
     */
    public void onChunkLoaded(ChunkPos chunk) {
        this.clusters.invalidateInChunk(chunk.x(), chunk.z());
    }

    /**
     * Resolves this tick's accumulated changes into the networks that need derived state recomputed.
     *
     * <p>Called once per level tick: that is the coalescing point that turns an explosion through a trim wall
     * into one rebuild rather than eighty (OVERVIEW §10).
     */
    public IntSet flushPendingUpdates() {
        IntSet dirty = this.wiring.flush();
        if (this.level != null && !dirty.isEmpty()) {
            // One rebuild per affected network, counted after coalescing rather than per block touched — the
            // tab's figure has to match what the server actually did, which is the whole point of §10's
            // per-tick coalescing.
            this.rebuilds.record(this.level.getGameTime(), dirty.size());
        }
        return dirty;
    }

    /** The queue of in-world hints owed to players, answered after the flush (§11). */
    public PlacementNotices notices() {
        return this.notices;
    }

    /**
     * Whether two adjacent nodes are joined, under the colour rule (§3.2, §13 Q4).
     *
     * <p>Off by default, and non-destructive when switched on: undyed connects to everything, so a world built
     * before anybody thought about colours keeps working exactly as it did.
     */
    private boolean connects(long a, long b) {
        // §4.16 — a cut comes first, and unconditionally: colour segregation is a config option that ships off,
        // and a cut is a thing a player did on purpose with a tool.
        if (this.isCut(a, b) || this.isCut(b, a)) {
            return false;
        }
        if (!VSConfig.SERVER.colorSegregation.get()) {
            return true;
        }
        return this.colorAt(a).connectsTo(this.colorAt(b));
    }

    /**
     * Whether {@code from} has cut the face it shares with {@code to} (§4.16).
     *
     * <p>Asked in both directions by {@link #connects}, because the gesture stores a cut on the cable that was
     * clicked and the cut belongs to the <em>join</em>. Storing it on both sides was the alternative and it is
     * worse: two entries that have to be kept in step, and a removal that has to remember to clean up its
     * neighbour.
     */
    private boolean isCut(long from, long to) {
        int mask = this.cutMaskAt(from);
        if (mask == FaceMask.NONE) {
            return false;
        }
        int dx = PackedPos.x(to) - PackedPos.x(from);
        int dy = PackedPos.y(to) - PackedPos.y(from);
        int dz = PackedPos.z(to) - PackedPos.z(from);
        // getNearest rather than an exact lookup, and only ever called on face-sharing positions: the graph's
        // adjacency is faces only, so exactly one delta is +-1 and the "nearest" direction is the exact one.
        Direction direction = Direction.getNearest(dx, dy, dz, null);
        return direction != null && FaceMask.shows(mask, FaceOverlay.index(direction));
    }

    /** The faces cut on the cable at {@code pos}, or {@link FaceMask#NONE}. */
    public int cutMaskAt(long pos) {
        return FaceMask.clamp(this.cableCuts.get(pos));
    }

    /**
     * Cuts or restores one face of a cable, splitting or merging the network as a result (§4.16).
     *
     * <p>Goes through {@link #reseat} rather than only writing the map, and the ordering that method describes is
     * load-bearing here: a cut written before the position is lifted out of the index is a cut the split detection
     * cannot see. A cut that only wrote the map would leave two halves sharing one network id until something else
     * happened to touch them, and the hubless warning that is supposed to appear on the far half would not.
     *
     * @return the mask after the change
     */
    public int setCut(ServerLevel level, BlockPos pos, Direction face, boolean cut) {
        long packed = pos.asLong();
        int before = this.cutMaskAt(packed);
        int after = cut
                ? FaceMask.with(before, FaceOverlay.index(face))
                : FaceMask.without(before, FaceOverlay.index(face));
        if (after == before) {
            return before;
        }

        this.reseat(pos, () -> {
            if (after == FaceMask.NONE) {
                this.cableCuts.remove(packed);
            } else {
                this.cableCuts.put(packed, (byte) after);
            }
        });

        PacketDistributor.sendToPlayersTrackingChunk(
                level,
                new net.minecraft.world.level.ChunkPos(pos.getX() >> 4, pos.getZ() >> 4),
                new CableCutPayload(List.of(new CableCutPayload.Entry(packed, after))));
        return after;
    }

    /** Forgets every cut at a position, for a cable that has been broken. */
    public void forgetCuts(ServerLevel level, BlockPos pos) {
        long packed = pos.asLong();
        if (this.cableCuts.remove(packed) == 0) {
            return;
        }
        this.setDirty();
        PacketDistributor.sendToPlayersTrackingChunk(
                level,
                new net.minecraft.world.level.ChunkPos(pos.getX() >> 4, pos.getZ() >> 4),
                new CableCutPayload(List.of(new CableCutPayload.Entry(packed, FaceMask.NONE))));
    }

    /** Every cut in one chunk, for a player who has just started watching it. */
    public List<CableCutPayload.Entry> cutsIn(net.minecraft.world.level.ChunkPos chunk) {
        List<CableCutPayload.Entry> entries = new ArrayList<>();
        for (Long2ByteMap.Entry entry : this.cableCuts.long2ByteEntrySet()) {
            long packed = entry.getLongKey();
            if (PackedPos.x(packed) >> 4 == chunk.x() && PackedPos.z(packed) >> 4 == chunk.z()) {
                entries.add(new CableCutPayload.Entry(packed, FaceMask.clamp(entry.getByteValue())));
            }
        }
        return entries;
    }

    /** The donor a position is disguised as, or {@code null}. */
    public @Nullable BlockState facadeAt(long pos) {
        CosmeticState state = this.paint.get(pos);
        return state == null ? null : state.donor();
    }

    /**
     * Applies or clears a facade, and tells everyone watching that chunk.
     *
     * @return the donor that was there before, or {@code null}
     */
    public @Nullable BlockState setFacade(ServerLevel level, BlockPos pos, @Nullable BlockState donor) {
        long packed = pos.asLong();
        CosmeticState before = this.paint.getOrDefault(packed, CosmeticState.EMPTY);
        if (java.util.Objects.equals(before.donor(), donor)) {
            return before.donor();
        }
        this.store(level, pos, before.withDonor(donor));
        return before.donor();
    }

    /**
     * Which faces at {@code pos} draw their overlay (§8.1).
     *
     * @param state the block standing there, which is what the answer falls back to when nothing is painted
     */
    public int faceMaskAt(long pos, BlockState state) {
        CosmeticState painted = this.paint.get(pos);
        return painted == null ? FaceOverlay.defaultMask(state) : painted.effectiveMask(state);
    }

    /**
     * Sets which faces draw their overlay, and tells everyone watching that chunk (§8.3).
     *
     * <p>A mask equal to the block's own default is stored as <em>no override at all</em>, so painting a face back
     * to how it started leaves nothing behind. Without that, a player who toggled a face off and on again would
     * have left a saved entry per block that says exactly what the absence of an entry already said.
     */
    public void setFaceMask(ServerLevel level, BlockPos pos, BlockState state, int mask) {
        long packed = pos.asLong();
        int clamped = FaceMask.clamp(mask);
        CosmeticState before = this.paint.getOrDefault(packed, CosmeticState.EMPTY);
        int stored = clamped == FaceOverlay.defaultMask(state) ? CosmeticState.NO_FACE_OVERRIDE : clamped;
        if (before.faceMask() == stored) {
            return;
        }
        this.store(level, pos, before.withFaceMask(stored));
    }

    /** Writes a paint record — or removes it when it has become blank — and syncs the one position. */
    private void store(ServerLevel level, BlockPos pos, CosmeticState state) {
        long packed = pos.asLong();
        if (state.isBlank()) {
            this.paint.remove(packed);
        } else {
            this.paint.put(packed, state);
        }
        this.setDirty();
        PacketDistributor.sendToPlayersTrackingChunk(
                level,
                new net.minecraft.world.level.ChunkPos(pos.getX() >> 4, pos.getZ() >> 4),
                new CosmeticSyncPayload(List.of(new CosmeticSyncPayload.Entry(packed, state))));
    }

    /**
     * Every painted position in one chunk, for a player who has just started watching it.
     *
     * <p>Walks the map rather than an index: paint is rare — a base has tens of painted blocks, not thousands —
     * and a second spatial index for something this size would cost more to maintain than it saves.
     */
    public List<CosmeticSyncPayload.Entry> paintIn(net.minecraft.world.level.ChunkPos chunk) {
        List<CosmeticSyncPayload.Entry> entries = new ArrayList<>();
        for (it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<CosmeticState> entry :
                this.paint.long2ObjectEntrySet()) {
            long packed = entry.getLongKey();
            if (PackedPos.x(packed) >> 4 == chunk.x() && PackedPos.z(packed) >> 4 == chunk.z()) {
                entries.add(new CosmeticSyncPayload.Entry(packed, entry.getValue()));
            }
        }
        return entries;
    }

    public TrimColor colorAt(long pos) {
        return TrimColor.byOrdinal(this.colors.get(pos));
    }

    /** Records a node's dye. {@link TrimColor#NONE} removes the entry rather than storing a zero. */
    public void setColor(BlockPos pos, TrimColor colour) {
        long packed = pos.asLong();
        byte previous = this.colors.get(packed);
        if (colour == TrimColor.NONE) {
            if (this.colors.remove(packed) != 0) {
                this.setDirty();
            }
            return;
        }
        if (previous != (byte) colour.ordinal()) {
            this.colors.put(packed, (byte) colour.ordinal());
            this.setDirty();
        }
    }

    /**
     * Re-derives connectivity around a node whose set of connections is about to change.
     *
     * <p>Expressed as a remove, then the change, then a re-place, because that is exactly what a colour change or
     * a cable cut is to the graph: the position's set of connections is now different, and the two operations the
     * graph already has are the ones that know how to split and merge correctly. Doing it any other way would be a
     * third implementation of the hardest code in the mod.
     *
     * <p><b>The order is the whole method, and getting it wrong makes a cut that does not cut.</b> The change has
     * to happen <em>between</em> the remove and the place. {@code ComponentIndex.remove} decides whether to walk
     * for a split by counting the neighbours the adjacency rule still joins — so if the rule has already been
     * changed, the edge that was just severed is invisible to it, the position looks like a leaf, and no split is
     * looked for at all. The two halves then keep sharing one network id until something else happens to touch
     * them.
     *
     * <p>That is not hypothetical and it was not new: dyeing a trim in the middle of a run under
     * {@code colorSegregation} had the same fault for as long as the option has existed, because the caller wrote
     * the colour and then asked for a re-derive. It was never seen because the option ships off, and a gametest
     * written for §4.16's cuts is what found it — the two features share this method and therefore shared the bug.
     *
     * <p>Nothing needs to be done to the neighbour on the other side of the change. Removing this position under
     * the old rule already split the component correctly, and re-placing it under the new one merges back exactly
     * what the new rule allows.
     *
     * @param change writes whatever the adjacency rule reads — a colour, a cut mask
     */
    public void reseat(BlockPos pos, Runnable change) {
        long packed = pos.asLong();
        NodeKind kind = this.wiring.kindAt(packed);
        if (kind == null) {
            // Not a wiring position, so there is no connectivity to re-derive; the change still has to happen.
            change.run();
            return;
        }
        this.wiring.remove(packed);
        change.run();
        this.wiring.place(packed, kind);
        // Connectivity changed without a single item moving, so every open screen is showing the old network
        // until it hears otherwise. The Hub's resend and the terminal's delta stream both watch this counter.
        this.index.bumpVersion();
        this.setDirty();
    }

    public void addNode(BlockPos pos) {
        this.nodes.add(pos.asLong());
    }

    public void removeNode(BlockPos pos) {
        this.nodes.remove(pos.asLong());
    }

    /**
     * Gives every loaded automation node its chance to act (§4.7).
     *
     * <p>Ordered by nothing in particular, deliberately: two nodes competing for the last iron ingot is a build
     * problem, and inventing a fair order for it would be inventing a promise the mod cannot keep once chunks
     * start unloading. What <em>is</em> guaranteed is that each node is offered at most one operation per tick
     * and takes one only when its own interval has elapsed.
     *
     * @return how many nodes actually moved something, which is the figure the Health tab reports
     */
    public int tickNodes(ServerLevel level, long gameTime) {
        if (this.nodes.isEmpty()) {
            return 0;
        }

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int worked = 0;
        for (LongIterator it = this.nodes.iterator(); it.hasNext();) {
            long packed = it.nextLong();
            cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            if (!level.isLoaded(cursor)) {
                continue;
            }
            // The interface rather than the class: the Salvage Bench with its automation on is driven from this
            // same pass (§4.14), and it is not an automation node (see TickingNode).
            if (level.getBlockEntity(cursor) instanceof vstorage.automation.TickingNode node
                    && node.run(level, this, gameTime)) {
                worked++;
            }
        }
        return worked;
    }

    /** How many self-acting blocks this level currently holds, for the Health tab (§6, tab 7). */
    public int nodeCount() {
        return this.nodes.size();
    }

    public void addMonitor(BlockPos pos) {
        this.monitors.add(pos.asLong());
    }

    public void removeMonitor(BlockPos pos) {
        this.monitors.remove(pos.asLong());
    }

    /**
     * Brings every monitor's number up to date, when and only when something moved (§4.8, §10).
     *
     * <p>The version check is the whole cost on an idle network: one long comparison for the level, however
     * many monitors are on the wall.
     */
    public void refreshMonitors(ServerLevel level) {
        if (this.monitors.isEmpty() || this.index.version() == this.lastMonitorVersion) {
            return;
        }
        this.lastMonitorVersion = this.index.version();

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (it.unimi.dsi.fastutil.longs.LongIterator it = this.monitors.iterator(); it.hasNext();) {
            long packed = it.nextLong();
            cursor.set(PackedPos.x(packed), PackedPos.y(packed), PackedPos.z(packed));
            if (level.isLoaded(cursor)
                    && level.getBlockEntity(cursor) instanceof StorageMonitorBlockEntity monitor) {
                monitor.refresh(this);
            }
        }
    }

    /** The crafting jobs in flight (§4.6). */
    public CraftingJobs jobs() {
        return this.jobs;
    }

    /** Which Beacon Uplinks currently have a beacon (§4.11). */
    /**
     * What each Tool Link feeds its station (§4.10). Live view; a link with no filter is absent.
     *
     * <p>Exposed as the map rather than as a list because the feeder's early-out is "is this empty", and a level
     * with no feeding at all must cost exactly that one question per tick (§10).
     */
    public it.unimi.dsi.fastutil.longs.Long2ObjectMap<vstorage.settings.ItemFilter> feedFilters() {
        return this.feedFilters;
    }

    /** One link's feed filter, or {@link vstorage.settings.ItemFilter#NONE} — which means "feed nothing". */
    public vstorage.settings.ItemFilter feedFilter(long linkPos) {
        vstorage.settings.ItemFilter filter = this.feedFilters.get(linkPos);
        return filter == null ? vstorage.settings.ItemFilter.NONE : filter;
    }

    /**
     * Sets or clears a Tool Link's feed filter.
     *
     * <p>An empty filter is <em>removed</em> rather than stored, so "is anything being fed in this level" stays
     * one map check and a link that was configured and then cleared costs nothing.
     */
    public void setFeedFilter(long linkPos, vstorage.settings.ItemFilter filter) {
        if (filter.isEmpty()) {
            if (this.feedFilters.remove(linkPos) != null) {
                this.setDirty();
            }
        } else {
            this.feedFilters.put(linkPos, filter);
            this.setDirty();
        }
        // A freshly configured link acts on the next tick rather than up to an interval later, which is what
        // makes "I wrote the card and nothing happened" not a thing a player has to wonder about.
        this.feeder.forget(linkPos);
    }

    /** §4.10 — the feeding pass. Called from the level tick beside the nodes; empty levels stop immediately. */
    public void tickStationFeeds(ServerLevel level, long gameTime) {
        this.feeder.tick(level, this, gameTime);
    }

    /**
     * How much experience a Tool Link is holding (§4.10).
     *
     * <p>Zero for a link that has banked nothing, which is every link on a network with no grindstone on it.
     */
    public int bankedXp(long linkPos) {
        return this.xpBanks.get(linkPos);
    }

    /**
     * Banks experience, up to the configured cap, and reports how much was taken.
     *
     * <p>Returning the accepted amount rather than a boolean is what lets the caller keep the rest: §4.10 says a
     * full bank refuses further experience, and refusing means the orbs stay in the world where they were made
     * rather than being deleted. A cap that voided the overflow would be the one place in the mod that destroys
     * something a player earned (§5.6 by analogy).
     */
    public int bankXp(long linkPos, int amount) {
        if (amount <= 0) {
            return 0;
        }
        int cap = vstorage.config.VSConfig.SERVER.xpBankCap.get();
        int held = this.xpBanks.get(linkPos);
        int accepted = Math.min(amount, Math.max(0, cap - held));
        if (accepted <= 0) {
            return 0;
        }
        this.xpBanks.put(linkPos, held + accepted);
        this.setDirty();
        return accepted;
    }

    /** Empties a Tool Link's bank and returns what was in it — the Claim XP button, and breaking the block. */
    public int takeBankedXp(long linkPos) {
        int held = this.xpBanks.remove(linkPos);
        if (held > 0) {
            this.setDirty();
        }
        return held;
    }

    public UplinkTracker uplinks() {
        return this.uplinks;
    }

    /** The chunk tickets this level's networks hold (§3.3). */
    public ChunkKeeper chunks() {
        return this.chunks;
    }

    /** Structural rebuilds in the last minute (§6, tab 6). */
    public float rebuildsPerMinute(long gameTime) {
        return this.rebuilds.perMinute(gameTime);
    }

    // ---------------------------------------------------------------- queries

    public WiringGraph wiring() {
        return this.wiring;
    }

    public ClusterCache clusters() {
        return this.clusters;
    }

    /** The per-cluster item snapshots and the network aggregate built from them (OVERVIEW §10). */
    public NetworkItemIndex index() {
        return this.index;
    }

    /** The staggered diff scan that keeps the index honest about everyone else's moves. */
    public IndexScanner scanner() {
        return this.scanner;
    }

    /** Authored cluster settings and item reserves — the only part of a network nothing can re-derive. */
    public NetworkSettings settings() {
        return this.settings;
    }

    /** Records a settings edit as needing a save. Callers change {@link #settings()} and then say so. */
    public void markSettingsDirty() {
        this.setDirty();
    }

    public int networkAt(BlockPos pos) {
        return this.wiring.networkAt(pos.asLong());
    }

    public NetworkStatus statusOf(int network) {
        return this.wiring.statusOf(network);
    }

    /**
     * The network a <em>container</em> belongs to, or {@link WiringGraph#NO_NETWORK} if none has adopted it.
     *
     * <p>{@link #networkAt} answers this for our own wiring, where the position is a graph node. A container is
     * not: it belongs to whichever Storage Link's cluster contains it, and that link may be at the far end of a
     * chest wall. So the answer is found by asking the links, which is a walk of every link in the level.
     *
     * <p>That is affordable because <b>nothing asks this on a tick</b> — the caller is the Backpack Dock's
     * stocking press (§4.9), i.e. a right-click. If something ever needs it per tick, the reverse index belongs
     * in {@code ClusterCache} beside the section index it already keeps, not here.
     */
    public int networkOfContainer(BlockPos pos) {
        long packed = pos.asLong();
        for (LongIterator it = this.wiring.positionsOfKind(NodeKind.LINK).iterator(); it.hasNext();) {
            long linkPos = it.nextLong();
            if (this.clusters.membersOf(linkPos).contains(packed)) {
                return this.wiring.networkAt(linkPos);
            }
        }
        return WiringGraph.NO_NETWORK;
    }

    /** The containers in the cluster adopted by the link at {@code linkPos}, re-deriving if stale. */
    public LongSet clusterMembers(BlockPos linkPos) {
        return this.clusters.membersOf(linkPos.asLong());
    }

    /**
     * Whether a position may take part in item movement right now (OVERVIEW §3.3).
     *
     * <p>Being offline never removes anything from the network — it is still listed, greyed, with its
     * last-known contents. It only means insert and extract skip it, and it is never a reason to load a chunk.
     */
    public boolean isOnline(BlockPos pos) {
        return this.level != null && this.level.isLoaded(pos);
    }

    /** How many containers of a cluster can currently be reached, which is what routing may act on. */
    public int onlineMemberCount(BlockPos linkPos) {
        if (this.level == null) {
            return 0;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int online = 0;
        for (LongIterator it = this.clusterMembers(linkPos).iterator(); it.hasNext();) {
            long packed = it.nextLong();
            cursor.set(
                    PackedPos.x(packed),
                    PackedPos.y(packed),
                    PackedPos.z(packed));
            if (this.level.isLoaded(cursor)) {
                online++;
            }
        }
        return online;
    }
}
