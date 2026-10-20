package vstorage.network;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * The three game-bus hooks the network graph needs, and deliberately no more.
 *
 * <p>Listeners are registered explicitly rather than by annotation scanning, so the whole set of things this
 * mod reacts to per tick is readable in one place — which for a mod whose first promise is "it must never be
 * the reason a server lags" (OVERVIEW §10) is worth the few extra lines.
 *
 * <p>None of these handlers walks the network. Each one either appends to a coalescing queue or marks a dirty
 * flag; the actual work happens later, once, and only for what changed.
 */
public final class VSNetworkEvents {
    private VSNetworkEvents() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener(VSNetworkEvents::onLevelTick);
        gameBus.addListener(VSNetworkEvents::onChunkLoad);
        gameBus.addListener(VSNetworkEvents::onNeighborNotify);
        gameBus.addListener(VSNetworkEvents::onChunkWatch);
        gameBus.addListener(VSNetworkEvents::onServerStopping);
        gameBus.addListener(VSNetworkEvents::onLevelUnload);
        gameBus.addListener(VSNetworkEvents::onRightClickBlock);
        gameBus.addListener(VSNetworkEvents::onContainerClose);
        gameBus.addListener(VSNetworkEvents::onEntityJoin);
    }

    /**
     * §4.10 — catches the experience a remote station produced.
     *
     * <p>A grindstone awards its orbs at the grindstone, so a player who is operating one from across the base
     * never collects them. The orbs are intercepted as they join the level and banked on the Tool Link instead,
     * which is what §4.10's "XP-producing stations claim, they do not drop" means in practice.
     *
     * <p><b>The first line is the whole of its cost when nobody is using a station.</b> Every entity in the level
     * passes through this hook, so it must not be a place where anything is computed: no remote screen open
     * anywhere means one {@code isEmpty} check and out. Only when a session exists is the entity's type looked
     * at, and only then its position.
     */
    private static void onEntityJoin(EntityJoinLevelEvent event) {
        if (vstorage.station.StationSession.none()
                || event.loadedFromDisk()
                || !(event.getEntity() instanceof net.minecraft.world.entity.ExperienceOrb orb)
                || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }

        vstorage.station.StationSession.Owner owner =
                vstorage.station.StationSession.owningOrbAt(level.dimension(), orb.position());
        if (owner == null) {
            return;
        }
        net.minecraft.world.entity.player.Player player = owner.directPlayer() != null ? owner.directPlayer()
                : level.getServer().getPlayerList().getPlayer(owner.player());
        if (player == null) {
            return;
        }
        if (vstorage.station.StationXp.capture(level, player, owner.open(), orb.getValue())) {
            // Cancelling is what stops the orb existing at all; the points are on the Tool Link now.
            event.setCanceled(true);
        }
    }

    /**
     * §4.10 — takes back the reach a remote workstation was granted.
     *
     * <p>This hook rather than the menu's own {@code removed}, because the grant is on the <em>station's</em>
     * menu and that menu is vanilla's: there is nothing of ours in it to hang the cleanup on. The event fires
     * for every way a menu ends — escape, death, a disconnect, another menu opening — and revoking is
     * idempotent, so the cases where there was no grant cost one map lookup.
     */
    private static void onContainerClose(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        // §4.10 — the reach grant and the session, revoked when the *station's* menu ends and not before.
        //
        // The exclusion is the whole of the fix for round 4's rows 46, 47 and 50, and it is the same mistake
        // the client side of this feature had already found and written up (see StationBankView.onScreenClosing):
        // opening a station closes the terminal, so a Close event for one of *our* menus arrives in the same
        // tick as the grant, a moment before the station's menu is built. Revoking on every close therefore
        // undid the grant immediately. Two things followed, and neither looked like one bug:
        //
        //  - The station menu was left with the player's ordinary reach, so anything further off than about
        //    eight blocks shut itself on its first tick. A furnace beside the terminal worked, which is why the
        //    smoke row passed and "enchanting table doesnt work anvil too" did not.
        //  - StationSession.OPEN was emptied, so the orb listener had nothing to match against and a remote
        //    grindstone's experience was never banked — "xp drops on the floor".
        //
        // Excluding our own menus is safe in both directions: a grant only ever exists while a station's menu
        // is open, and that menu is vanilla's, so every real end of a session still arrives here. Closing a
        // terminal without having opened anything revokes nothing, because nothing was granted.
        if (!(event.getContainer() instanceof vstorage.menu.AbstractNetworkMenu)) {
            vstorage.station.StationSession.onMenuClosed(player);
        }

        // §9.1 — and the grant that keeps a strip-opened terminal alive, but only when it is *that* menu
        // ending. Opening a menu closes the previous one, so clearing on every close would throw the grant
        // away in the same tick it was made.
        if (event.getContainer() instanceof vstorage.menu.TerminalMenu) {
            vstorage.wireless.WirelessSession.clear(player);
        }
    }

    /**
     * The coalescing point (OVERVIEW §10): everything that changed this tick is resolved into one set of
     * affected networks, so a player blowing a hole through a trim wall costs one rebuild rather than eighty.
     */
    private static void onLevelTick(LevelTickEvent.Post event) {
        NetworkGraphData data = existing(event.getLevel());
        if (data == null) {
            return;
        }
        boolean topologyChanged = data.wiring().hasPendingUpdates();
        if (topologyChanged) {
            data.flushPendingUpdates();
        }
        // After the flush, never before it: a hint answered inside the placement hook would be describing the
        // graph as it was before the block that earned the hint existed (see PlacementNotices).
        if (event.getLevel() instanceof ServerLevel hintLevel && !data.notices().isEmpty()) {
            data.notices().deliver(hintLevel, data);
        }
        // The only recurring cost the mod has (OVERVIEW §10). It is bounded by config rather than by how much
        // storage was built, and it does nothing at all for a level with no Storage Links.
        if (event.getLevel() instanceof ServerLevel level) {
            data.scanner().tick(level, data, level.getGameTime());
            // §4.7 — the automation nodes. Not tickers of their own: one walk of the level's node set, which
            // is empty for every world that has not built any, and each node's rate limit is checked first.
            data.tickNodes(level, level.getGameTime());
            // §4.10 — network feeding for Tool Link stations. Same shape again: a level where nobody has
            // written a feed filter reads isEmpty and stops.
            data.tickStationFeeds(level, level.getGameTime());
            // §4.6 — crafting jobs, one craft per step interval each. Same shape as the nodes above: a level
            // with no jobs reads isEmpty and stops.
            data.jobs().tick(level, data, level.getGameTime());
            // Monitors (§4.8) are refreshed from here rather than from tickers of their own: one comparison of
            // the index version covers every monitor in the level, and an idle network refreshes none of them.
            data.refreshMonitors(level);
            // §4.11 — the Beacon Uplinks' slow re-check that their beacon is still standing. A level with no
            // uplink reads isEmpty; one with an uplink reads its pyramid once every uplinkCheckInterval ticks.
            boolean uplinksChanged = data.uplinks().tick(level, data.wiring(), level.getGameTime());
            // §3.3 — the chunks the network holds loaded. Recomputed only when the shape of the network or an
            // uplink's beacon actually changed, so an idle level does nothing at all here; the alternative,
            // rebuilding the set every tick, would be a walk of every wiring position per tick and exactly the
            // thing §10 exists to prevent.
            if (data.chunks().needsPrime()
                    || topologyChanged
                    || uplinksChanged
                    || data.clusters().consumeMembershipChanged()) {
                data.chunks().refresh(level, data);
            }
        }
    }

    /**
     * Sneak-right-clicking a Storage Monitor with an item assigns it (OVERVIEW §4.8).
     *
     * <p><b>This has to be an event listener, and that is not a style choice.</b> Vanilla's
     * {@code ServerPlayerGameMode#useItemOn} computes
     * {@code suppressUsingBlock = isSecondaryUseActive() && haveSomethingInOurHands && !doesSneakBypassUse}, so
     * sneaking with an iron ingot in hand means the block's {@code useItemOn} is <em>never called</em>. The
     * monitor's documented assign gesture was therefore unreachable — the first test round reported it exactly:
     * "normal right clicking eats the item and doesn't change anything, sneak-right-clicking just doesn't do
     * anything". The first half was the deposit working; the second half was this.
     *
     * <p>The opt-out vanilla offers is item-side ({@code doesSneakBypassUse}), and we do not own the iron ingot.
     * This event fires before the suppression is computed, so it is the one place the gesture can be honoured
     * without changing what the gesture is.
     */
    private static void onRightClickBlock(
            net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        net.minecraft.world.entity.player.Player player = event.getEntity();
        if (!player.isShiftKeyDown() || event.getItemStack().isEmpty()) {
            return;
        }
        // Both sides recognise the gesture; only the server acts on it.
        //
        // This used to return early on the client, which meant event.setCanceled ran on the server only — so the
        // client went on to predict what it thought the click was, and with a block in hand that prediction is a
        // placement. Round 4: "inputting tries placeing and eats one item before a block update in front". The
        // item came back and the ghost block vanished as soon as the server corrected the chunk, which is
        // exactly the "before a block update" in the report.
        if (!(event.getLevel().getBlockEntity(event.getPos())
                instanceof vstorage.block.entity.StorageMonitorBlockEntity monitor)) {
            return;
        }
        // Cancelled first and on both sides, so neither the block nor the held item gets a second go.
        event.setCanceled(true);

        if (event.getLevel() instanceof ServerLevel && player instanceof ServerPlayer) {
            monitor.assign(net.neoforged.neoforge.transfer.item.ItemResource.of(event.getItemStack()));
        }
    }

    /**
     * The recipe indexes are caches of the server's recipes, so they go when the server does.
     *
     * <p>It matters in single player: the next world loaded in the same process would otherwise start with the
     * previous world's datapack recipes in a static field.
     */
    /**
     * §3.3 — a level that is being unloaded gives its chunks back.
     *
     * <p>NeoForge would persist the tickets and hand them straight back on load, and the validation callback
     * drops them then anyway; releasing here as well means a single-player world that is quit and reopened does
     * not carry a set of tickets across the two lives of the same process.
     */
    private static void onLevelUnload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        vstorage.salvage.SalvageAutomationActor.release(level);
        NetworkGraphData data = existing(level);
        if (data != null) {
            data.chunks().releaseAll(level);
        }
    }

    private static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        vstorage.crafting.VanillaRecipeIndex.clear();
        // §4.14, §4.15 — the salvage index caches tier chains, trim materials and the uncraft recipes, all of
        // which are datapack-shaped and all of which the next world may define differently.
        vstorage.salvage.SalvageIndex.clear();
    }

    /**
     * A player started watching a chunk, so they are told about its facades (§8).
     *
     * <p>The same moment the chunk's blocks are sent, which is what makes a facaded wall look right the first
     * frame a player sees it rather than snapping into place a tick later.
     */
    private static void onChunkWatch(net.neoforged.neoforge.event.level.ChunkWatchEvent.Sent event) {
        NetworkGraphData data = existing(event.getLevel());
        if (data == null) {
            return;
        }
        java.util.List<vstorage.network.payload.CosmeticSyncPayload.Entry> painted =
                data.paintIn(event.getPos());
        if (!painted.isEmpty()) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                    event.getPlayer(), new vstorage.network.payload.CosmeticSyncPayload(painted));
        }

        // §4.16 — and the cuts, for the same reason and at the same moment: a cable's arms and its collision
        // shape both read the cut mask, so a chunk that arrived without it would draw whole cables the player
        // had already cut and then correct itself a tick later.
        java.util.List<vstorage.network.payload.CableCutPayload.Entry> cuts = data.cutsIn(event.getPos());
        if (!cuts.isEmpty()) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                    event.getPlayer(), new vstorage.network.payload.CableCutPayload(cuts));
        }
    }

    /**
     * A chunk came back, so clusters that reach into it — carried over unverified while it was gone, because
     * we may never force-load (§3.3) — are re-derived on next use.
     */
    private static void onChunkLoad(ChunkEvent.Load event) {
        NetworkGraphData data = existing(event.getLevel());
        if (data != null) {
            data.onChunkLoaded(event.getChunk().getPos());
        }
    }

    /**
     * The only way to notice that somebody else's block changed. Containers belong to vanilla and to other
     * mods, so there is no hook of ours to place on them; a block update near a cached cluster is the signal.
     *
     * <p>This fires on ordinary redstone traffic too, which is why the cluster index is built to make the
     * common answer a single map lookup that misses. Correctness does not depend on catching every case
     * either: the staggered diff scan re-validates behind this, so a change no hook reported is late, not lost.
     */
    private static void onNeighborNotify(BlockEvent.NeighborNotifyEvent event) {
        NetworkGraphData data = existing(event.getLevel());
        if (data != null) {
            data.onContainerChanged(event.getPos());
        }
    }

    /**
     * The graph for a level if one already exists, without creating it.
     *
     * <p>Creating on read would give every dimension a network_graph file the first time it ticked, so a world
     * that never saw a Vanilla Storage block would still carry our saved data around.
     */
    private static NetworkGraphData existing(Object level) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return null;
        }
        return serverLevel.getDataStorage().get(NetworkGraphData.TYPE);
    }
}
