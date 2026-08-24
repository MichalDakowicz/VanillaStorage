package vstorage.network;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import java.util.Optional;
import vstorage.block.NetworkNodeBlock;
import vstorage.cosmetic.WoodVariant;
import vstorage.menu.HubMenu;
import vstorage.menu.NodeMenu;
import vstorage.menu.SalvageMenu;
import vstorage.menu.TerminalMenu;
import vstorage.network.payload.ClusterSettingsPayload;
import vstorage.network.payload.CraftPlanPayload;
import vstorage.network.payload.CraftQueryPayload;
import vstorage.network.payload.CraftStartPayload;
import vstorage.network.payload.CycleVariantPayload;
import vstorage.network.payload.FlowQueryPayload;
import vstorage.network.payload.FlowResultPayload;
import vstorage.network.payload.GroupEditPayload;
import vstorage.network.payload.FacadeSyncPayload;
import vstorage.network.payload.HubSyncPayload;
import vstorage.network.payload.KeepListPayload;
import vstorage.network.payload.NodeSettingsPayload;
import vstorage.network.payload.RecipeTransferPayload;
import vstorage.network.payload.SalvageActionPayload;
import vstorage.network.payload.SalvageSyncPayload;
import vstorage.network.payload.ReserveWarningPayload;
import vstorage.network.payload.SelectConfigCardSlotPayload;
import vstorage.network.payload.SetReservePayload;
import vstorage.network.payload.TerminalActionPayload;
import vstorage.network.payload.TerminalLayoutPayload;
import vstorage.network.payload.TerminalSyncPayload;

/**
 * Network payloads.
 *
 * <p>Every client-to-server message here is routed through the player's <em>currently open menu</em>, matched
 * by container id, and then re-validated by that menu. That is the security seam: a packet naming a container
 * the player does not have open is dropped, and one that names the right container still cannot do anything the
 * menu would not let a legitimate click do. The client asks; it never tells.
 */
public final class VSPayloads {
    private static final String VERSION = "1";

    private VSPayloads() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(VSPayloads::onRegisterPayloadHandlers);
    }

    private static void onRegisterPayloadHandlers(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);

        registrar.playToServer(
                CycleVariantPayload.TYPE, CycleVariantPayload.STREAM_CODEC, VSPayloads::cycleVariant);
        // §4.7 — cards are inventory state rather than menus. The server verifies the hand still contains one,
        // which is the equivalent of a container-id check for a screen that never opens a container.
        registrar.playToServer(
                SelectConfigCardSlotPayload.TYPE,
                SelectConfigCardSlotPayload.STREAM_CODEC,
                VSPayloads::selectConfigCardSlot);
        registrar.playToServer(
                TerminalActionPayload.TYPE,
                TerminalActionPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToServer(
                ClusterSettingsPayload.TYPE,
                ClusterSettingsPayload.STREAM_CODEC,
                (payload, context) -> menu(context, HubMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToServer(
                SetReservePayload.TYPE,
                SetReservePayload.STREAM_CODEC,
                (payload, context) -> menu(context, HubMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));

        // §4.5, §9.3 — a JEI recipe transfer. Routed through the open terminal menu like every other request,
        // so a packet naming a terminal the player does not have open does nothing at all.
        registrar.playToServer(
                RecipeTransferPayload.TYPE,
                RecipeTransferPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));

        registrar.playToServer(
                TerminalLayoutPayload.TYPE,
                TerminalLayoutPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToServer(
                GroupEditPayload.TYPE,
                GroupEditPayload.STREAM_CODEC,
                (payload, context) -> menu(context, HubMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToServer(
                FlowQueryPayload.TYPE,
                FlowQueryPayload.STREAM_CODEC,
                (payload, context) -> menu(context, HubMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));

        // §4.6 — the crafting planner: a question, an answer, and a job. All three routed through the open
        // terminal like every other request.
        registrar.playToServer(
                CraftQueryPayload.TYPE,
                CraftQueryPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToServer(
                CraftStartPayload.TYPE,
                CraftStartPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToClient(
                CraftPlanPayload.TYPE,
                CraftPlanPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.applyPlan(payload)));

        // §4.7 — a node's setup, both ways under one id: in it is "store this", out it is "this is what I
        // stored". The record is small and clamped on construction, so the echo is what keeps a screen from
        // re-sending a number the server already corrected.
        registrar.playBidirectional(
                NodeSettingsPayload.TYPE,
                NodeSettingsPayload.STREAM_CODEC,
                (payload, context) -> menu(context, NodeMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)),
                (payload, context) -> menu(context, NodeMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.applySettings(payload.settings())));

        // §4.14, §4.15 — the Salvage Bench. The queue lives on the server, so the client's half of this is a
        // request and the server's half is the whole three-pane view: see SalvageMenu on why the yields are
        // computed server-side rather than derived from a synced index like everything else in this file.
        registrar.playToServer(
                SalvageActionPayload.TYPE,
                SalvageActionPayload.STREAM_CODEC,
                (payload, context) -> menu(context, SalvageMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToClient(
                SalvageSyncPayload.TYPE,
                SalvageSyncPayload.STREAM_CODEC,
                (payload, context) -> menu(context, SalvageMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.applySync(payload)));

        registrar.playToClient(
                FacadeSyncPayload.TYPE,
                FacadeSyncPayload.STREAM_CODEC,
                (payload, context) -> vstorage.client.FacadeStore.apply(payload));
        // The keep list travels both ways under one id, so it is registered once, bidirectionally: the same
        // type registered twice is a hard error, and two ids for one record would be two things to keep in
        // step for no gain.
        registrar.playBidirectional(
                KeepListPayload.TYPE,
                KeepListPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)),
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.applyKeepList(payload.keepList())));
        registrar.playToClient(
                TerminalSyncPayload.TYPE,
                TerminalSyncPayload.STREAM_CODEC,
                VSPayloads::terminalSync);
        // §4.10 — remote workstations: one request payload for "list them" and "open that one", and one answer.
        // Both directions go through the open terminal like every other request in this file.
        registrar.playToServer(
                vstorage.network.payload.StationActionPayload.TYPE,
                vstorage.network.payload.StationActionPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToClient(
                vstorage.network.payload.StationListPayload.TYPE,
                vstorage.network.payload.StationListPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.applyStations(payload.stations())));

        // §4.10 — the XP bank. Neither of these can go through the menu lookup above: the screen they belong to
        // is a *vanilla* station's, so there is no menu of ours to name and no container id worth checking. The
        // claim names nothing at all — which Tool Link is meant is the session the server itself recorded.
        registrar.playToServer(
                vstorage.network.payload.StationClaimPayload.TYPE,
                vstorage.network.payload.StationClaimPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        vstorage.station.StationXp.claim(player);
                    }
                });
        registrar.playToClient(
                vstorage.network.payload.StationBankPayload.TYPE,
                vstorage.network.payload.StationBankPayload.STREAM_CODEC,
                (payload, context) -> vstorage.client.StationBankView.apply(payload));

        // §9.1 — the backpack terminal strip. Neither of these can go through the menu lookup below: the open
        // menu belongs to Sophisticated, so there is no container id of ours to match. What replaces it is that
        // the server resolves the link from the player's real open backpack rather than from the packet, and
        // that the handler is behind a ModList check — a strip payload in a game without Sophisticated has no
        // legitimate origin and does nothing.
        registrar.playToServer(
                vstorage.network.payload.StripActionPayload.TYPE,
                vstorage.network.payload.StripActionPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        vstorage.compat.sophisticated.SophisticatedSupport.handleStrip(player, payload);
                    }
                });
        registrar.playToClient(
                vstorage.network.payload.StripSyncPayload.TYPE,
                vstorage.network.payload.StripSyncPayload.STREAM_CODEC,
                (payload, context) -> vstorage.client.BackpackStripView.apply(payload));

        registrar.playToClient(
                ReserveWarningPayload.TYPE,
                ReserveWarningPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.setPendingReserveWarning(payload)));
        registrar.playToClient(
                HubSyncPayload.TYPE,
                HubSyncPayload.STREAM_CODEC,
                (payload, context) -> menu(context, HubMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.applySync(payload)));
        registrar.playToClient(
                FlowResultPayload.TYPE,
                FlowResultPayload.STREAM_CODEC,
                (payload, context) -> menu(context, HubMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.applyFlow(payload)));
    }

    /** So the note below is one line per game rather than one per dropped packet. */
    private static boolean loggedDroppedSync;

    /**
     * The terminal's snapshot, with the one case that strands a screen for ever made visible.
     *
     * <p>Every other clientbound payload here can be dropped harmlessly, because another one follows. This one
     * cannot: the server marks the initial snapshot as sent and then only ever sends differences, so a first
     * snapshot that arrives when {@link #menu} does not recognise the container is a terminal that says
     * "Reading the network" until it is closed and reopened. The drop was silent, which made it indistinguishable
     * from the packet never being sent — so it says so now, once, naming what the client had open instead.
     */
    private static void terminalSync(TerminalSyncPayload payload, IPayloadContext context) {
        Optional<TerminalMenu> menu = menu(context, TerminalMenu.class, payload.containerId());
        if (menu.isPresent()) {
            menu.get().applySync(payload);
            return;
        }
        if (!loggedDroppedSync) {
            loggedDroppedSync = true;
            Player player = context.player();
            AbstractContainerMenu open = player == null ? null : player.containerMenu;
            vstorage.VanillaStorage.LOGGER.warn(
                    "Dropped a terminal snapshot for menu {}: open menu is {} id {}",
                    payload.containerId(),
                    open == null ? "none" : open.getClass().getName(),
                    open == null ? -1 : open.containerId);
        }
    }

    /**
     * The player's open menu, if it is the expected kind and the expected instance.
     *
     * <p>The container id check is what makes a late packet harmless: a screen closed and another opened in the
     * same tick would otherwise let a message meant for the first be applied to the second.
     */
    private static <T extends AbstractContainerMenu> Optional<T> menu(
            IPayloadContext context, Class<T> type, int containerId) {
        Player player = context.player();
        AbstractContainerMenu open = player == null ? null : player.containerMenu;
        if (open == null || open.containerId != containerId || !type.isInstance(open)) {
            return Optional.empty();
        }
        return Optional.of(type.cast(open));
    }

    /**
     * Retextures a placed block one step along the variant list (OVERVIEW §8).
     *
     * <p>Everything a client could lie about is re-checked here: that the chunk is loaded, that the block really is
     * ours, and that the player is close enough to have been looking at it. Being cosmetic is not a reason to
     * trust the packet — it is a reason for the failure to be silent rather than a kick.
     */
    private static void cycleVariant(CycleVariantPayload payload, IPayloadContext context) {
        Player player = context.player();
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        BlockPos pos = payload.pos();
        if (!serverPlayer.level().isLoaded(pos) || !withinReach(serverPlayer, pos)) {
            return;
        }

        // Gated on the property rather than the class, to match the client gesture: the Armory Rack carries
        // VARIANT without being a NetworkNodeBlock (§4.13).
        BlockState state = serverPlayer.level().getBlockState(pos);
        if (!state.hasProperty(NetworkNodeBlock.VARIANT)) {
            return;
        }

        WoodVariant next = state.getValue(NetworkNodeBlock.VARIANT).cycle(payload.steps());
        // UPDATE_ALL so the change reaches clients; the block is unchanged, so the graph sees nothing at all.
        serverPlayer.level().setBlock(pos, state.setValue(NetworkNodeBlock.VARIANT, next), Block.UPDATE_ALL);
    }

    /** Applies a Config Card slot choice after checking the packet still names a real card in the real hand. */
    private static void selectConfigCardSlot(SelectConfigCardSlotPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        net.minecraft.world.InteractionHand hand = payload.offHand()
                ? net.minecraft.world.InteractionHand.OFF_HAND
                : net.minecraft.world.InteractionHand.MAIN_HAND;
        net.minecraft.world.item.ItemStack card = player.getItemInHand(hand);
        if (!(card.getItem() instanceof vstorage.item.ConfigCardItem)
                || !vstorage.item.ConfigCardItem.select(card, payload.selected())) {
            return;
        }
        player.getInventory().setChanged();
        player.sendSystemMessage(
                net.minecraft.network.chat.Component.translatable(
                        "hint.vstorage.config_card_selected", payload.selected() + 1),
                true);
    }

    private static boolean withinReach(ServerPlayer player, BlockPos pos) {
        // A block's centre, plus a block of slack for the corner the player was actually pointing at.
        double reach = player.blockInteractionRange() + 1.0;
        return pos.distToCenterSqr(player.getEyePosition()) <= reach * reach;
    }
}
