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
import org.jspecify.annotations.Nullable;
import vstorage.block.NetworkNodeBlock;
import vstorage.menu.AbstractNetworkMenu;
import vstorage.menu.HubMenu;
import vstorage.menu.NodeMenu;
import vstorage.menu.SalvageMenu;
import vstorage.menu.TerminalMenu;
import vstorage.network.payload.ClusterSettingsPayload;
import vstorage.network.payload.CraftPlanPayload;
import vstorage.network.payload.CraftQueryPayload;
import vstorage.network.payload.CraftStartPayload;
import vstorage.network.payload.FlowQueryPayload;
import vstorage.network.payload.FlowResultPayload;
import vstorage.network.payload.GroupEditPayload;
import vstorage.network.payload.CosmeticSyncPayload;
import vstorage.network.payload.HubSyncPayload;
import vstorage.network.payload.KeepListPayload;
import vstorage.network.payload.KeepMarkPayload;
import vstorage.network.payload.NetworkItemListPayload;
import vstorage.network.payload.NetworkItemQueryPayload;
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
    // Inventory/Curios/backpack open requests and source-slot notices require matching peers.
    private static final String VERSION = "10";

    private VSPayloads() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(VSPayloads::onRegisterPayloadHandlers);
    }

    private static void onRegisterPayloadHandlers(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);
        registrar.playToServer(vstorage.network.payload.OpenTerminalPayload.TYPE,
                vstorage.network.payload.OpenTerminalPayload.STREAM_CODEC, (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        if (payload.backpack()) vstorage.compat.sophisticated.SophisticatedSupport.openTerminalFromKey(player);
                        else vstorage.item.WirelessTerminalItem.openFromKey(player);
                    }
                });
        registrar.playToClient(vstorage.network.payload.TerminalSourcePayload.TYPE,
                vstorage.network.payload.TerminalSourcePayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.protectWirelessSource(payload.inventorySlot())));

        // §4.7 — cards are inventory state rather than menus. The server verifies the hand still contains one,
        // which is the equivalent of a container-id check for a screen that never opens a container.
        registrar.playToServer(
                SelectConfigCardSlotPayload.TYPE,
                SelectConfigCardSlotPayload.STREAM_CODEC,
                VSPayloads::selectConfigCardSlot);
        // §8.3 — the Paint Brush's wheel and the face screen. Neither can go through the menu lookup below:
        // the wheel is an in-world gesture with no screen at all, and the face screen owns no slots and
        // therefore no container id. Both are re-checked against the hand and the block instead — see
        // PaintActionPayload for why that is the same seam rather than a weaker one.
        registrar.playToServer(
                vstorage.network.payload.PaintModePayload.TYPE,
                vstorage.network.payload.PaintModePayload.STREAM_CODEC,
                VSPayloads::paintMode);
        registrar.playToServer(
                vstorage.network.payload.PaintActionPayload.TYPE,
                vstorage.network.payload.PaintActionPayload.STREAM_CODEC,
                VSPayloads::paintAction);
        registrar.playToServer(
                TerminalActionPayload.TYPE,
                TerminalActionPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToClient(
                vstorage.network.payload.BackpackReturnPayload.TYPE,
                vstorage.network.payload.BackpackReturnPayload.STREAM_CODEC,
                (payload, context) -> menu(context, TerminalMenu.class, payload.containerId())
                        .ifPresent(TerminalMenu::offerBackpackReturn));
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
                (payload, context) -> {
                    var terminal = menu(context, TerminalMenu.class, payload.containerId());
                    if (terminal.isPresent()) terminal.get().handle(payload);
                    else if (context.player() instanceof ServerPlayer player)
                        vstorage.compat.sophisticated.SophisticatedSupport.handleRecipeTransfer(player, payload);
                });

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
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToServer(
                CraftStartPayload.TYPE,
                CraftStartPayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToClient(
                CraftPlanPayload.TYPE,
                CraftPlanPayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.applyPlan(payload)));
        registrar.playToClient(
                vstorage.network.payload.CraftedItemPayload.TYPE,
                vstorage.network.payload.CraftedItemPayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.markCrafted(payload.resource())));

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

        registrar.playToClient(vstorage.network.payload.SalvageAutomationPayload.TYPE,
                vstorage.network.payload.SalvageAutomationPayload.STREAM_CODEC,
                (payload, context) -> menu(context, SalvageMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.applyAutomation(payload)));

        registrar.playToClient(
                CosmeticSyncPayload.TYPE,
                CosmeticSyncPayload.STREAM_CODEC,
                (payload, context) -> vstorage.client.ClientPaint.apply(payload));
        // §4.16 — kept a separate id from the paint above rather than folded into it, because a cut is topology
        // and paint is appearance. See ClientCableCuts for why that distinction is worth two packets.
        registrar.playToClient(
                vstorage.network.payload.CableCutPayload.TYPE,
                vstorage.network.payload.CableCutPayload.STREAM_CODEC,
                (payload, context) -> vstorage.client.ClientCableCuts.apply(payload));
        // The keep list travels both ways under one id, so it is registered once, bidirectionally: the same
        // type registered twice is a hard error, and two ids for one record would be two things to keep in
        // step for no gain.
        registrar.playBidirectional(
                KeepListPayload.TYPE,
                KeepListPayload.STREAM_CODEC,
                (payload, context) -> {
                    var terminal = menu(context, TerminalMenu.class, payload.containerId());
                    if (terminal.isPresent()) {
                        terminal.get().handle(payload);
                    } else if (context.player() instanceof ServerPlayer player) {
                        vstorage.compat.sophisticated.SophisticatedSupport.handleKeepList(player, payload);
                    }
                },
                (payload, context) -> {
                    var terminal = menu(context, TerminalMenu.class, payload.containerId());
                    if (terminal.isPresent()) {
                        terminal.get().applyKeepList(payload.keepList());
                    } else if (vstorage.compat.sophisticated.SophisticatedSupport.ownsTerminal(
                            context.player(), payload.containerId())) {
                        vstorage.client.BackpackStripView.applyKeepList(payload.keepList());
                    }
                });
        // Slot locks change player preferences; the validated host echoes the updated keep list.
        registrar.playToServer(
                KeepMarkPayload.TYPE,
                KeepMarkPayload.STREAM_CODEC,
                (payload, context) -> {
                    var terminal = menu(context, TerminalMenu.class, payload.containerId());
                    if (terminal.isPresent()) terminal.get().handle(payload);
                    else if (context.player() instanceof ServerPlayer player)
                        vstorage.compat.sophisticated.SophisticatedSupport.handleKeepMark(player, payload);
                });
        registrar.playToClient(
                TerminalSyncPayload.TYPE,
                TerminalSyncPayload.STREAM_CODEC,
                VSPayloads::terminalSync);
        // §4.10 — remote workstations: list, open, and return-to-crafting requests share one payload.
        // Both directions go through the open terminal like every other request in this file.
        registrar.playToServer(
                vstorage.network.payload.StationActionPayload.TYPE,
                vstorage.network.payload.StationActionPayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToClient(
                vstorage.network.payload.StationListPayload.TYPE,
                vstorage.network.payload.StationListPayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.applyStations(payload.stations())));
        registrar.playToClient(
                vstorage.network.payload.StationInlineSyncPayload.TYPE,
                vstorage.network.payload.StationInlineSyncPayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.applyInlineStation(payload)));
        registrar.playToClient(
                vstorage.network.payload.StationInlineDeltaPayload.TYPE,
                vstorage.network.payload.StationInlineDeltaPayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.applyInlineDelta(payload)));
        registrar.playToServer(
                vstorage.network.payload.StationInlineButtonPayload.TYPE,
                vstorage.network.payload.StationInlineButtonPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        workstationMenu(context, payload.containerId()).ifPresent(menu -> menu.handle(payload))));
        registrar.playToServer(
                vstorage.network.payload.StationInlineClickPayload.TYPE,
                vstorage.network.payload.StationInlineClickPayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToServer(
                vstorage.network.payload.StationInlineRenamePayload.TYPE,
                vstorage.network.payload.StationInlineRenamePayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToServer(
                vstorage.network.payload.StationInlineBeaconPayload.TYPE,
                vstorage.network.payload.StationInlineBeaconPayload.STREAM_CODEC,
                (payload, context) -> workstationMenu(context, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToServer(
                vstorage.network.payload.StationPanelActionPayload.TYPE,
                vstorage.network.payload.StationPanelActionPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        vstorage.station.StationPanel.handle(player, payload);
                    }
                });
        registrar.playToClient(
                vstorage.network.payload.StationPanelSyncPayload.TYPE,
                vstorage.network.payload.StationPanelSyncPayload.STREAM_CODEC,
                (payload, context) -> vstorage.client.StationPanelView.apply(payload));

        // §4.10 — XP claims also work on modded native screens, which have no terminal menu to name.
        // The server's session identifies the Tool Link in either screen mode.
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
        registrar.playToServer(
                vstorage.network.payload.BackpackDepositPayload.TYPE,
                vstorage.network.payload.BackpackDepositPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player)
                        vstorage.compat.sophisticated.SophisticatedSupport.handleDeposit(player, payload);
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

        // §6 — "what does this network hold", for the screens that are not terminals. Routed at
        // AbstractNetworkMenu rather than at each of the three menus that want it: the question is answered
        // from a position on a network, which is exactly what that class is, so one registration covers the
        // Hub, a node and the Salvage Bench and cannot go stale when a fourth screen wants a picker.
        registrar.playToServer(
                NetworkItemQueryPayload.TYPE,
                NetworkItemQueryPayload.STREAM_CODEC,
                (payload, context) -> menu(context, AbstractNetworkMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.handle(payload)));
        registrar.playToClient(
                NetworkItemListPayload.TYPE,
                NetworkItemListPayload.STREAM_CODEC,
                (payload, context) -> menu(context, AbstractNetworkMenu.class, payload.containerId())
                        .ifPresent(menu -> menu.applyNetworkItems(payload)));
    }

    /** So the note below is one line per game rather than one per dropped packet. */
    private static boolean loggedDroppedSync;

    /** The active menu id is matched before either an ordinary terminal or a backpack delegate is reached. */
    private static Optional<TerminalMenu> workstationMenu(IPayloadContext context, int containerId) {
        return menu(context, TerminalMenu.class, containerId).or(() ->
                vstorage.compat.sophisticated.SophisticatedSupport.workstationMenu(context.player(), containerId));
    }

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

    /** Turns the wheel on the brush in the player's main hand (§8.3). */
    private static void paintMode(vstorage.network.payload.PaintModePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        net.minecraft.world.item.ItemStack brush = player.getMainHandItem();
        if (!(brush.getItem() instanceof vstorage.item.PaintBrushItem)) {
            return;
        }
        vstorage.cosmetic.PaintMode mode = vstorage.item.PaintBrushItem.cycle(brush, payload.step());
        player.getInventory().setChanged();
        player.sendSystemMessage(
                net.minecraft.network.chat.Component.translatable(
                        "hint.vstorage.paint_mode",
                        net.minecraft.network.chat.Component.translatable(mode.translationKey())),
                true);
    }

    /**
     * Everything the face screen asks for (§8.3).
     *
     * <p>The validation is the whole reason this is one method: the position has to be loaded, ours, and in
     * reach, and the player has to be holding the tool the screen is about. Six handlers would be six places to
     * forget one of those.
     */
    private static void paintAction(
            vstorage.network.payload.PaintActionPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)
                || !(player.level() instanceof net.minecraft.server.level.ServerLevel level)) {
            return;
        }
        net.minecraft.world.item.ItemStack brush = brushHeldBy(player);
        BlockPos pos = payload.pos();
        if (brush == null || !withinReach(player, pos) || !level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof NetworkNodeBlock)) {
            return;
        }

        switch (payload.action()) {
            case SET_MASK -> vstorage.cosmetic.FacePainting.setMask(level, pos, state, payload.mask());
            case COPY_NEXT -> {
                vstorage.item.PaintBrushItem.arm(brush, net.minecraft.core.GlobalPos.of(level.dimension(), pos));
                player.getInventory().setChanged();
                say(player, "hint.vstorage.paint_copy_armed");
            }
            case COPY_TOUCHING -> copyOnto(level, player, pos, touchingSameKind(level, pos, state.getBlock()));
            case COPY_NETWORK -> copyOntoNetwork(level, player, pos, state);
            case STRIP -> vstorage.cosmetic.FacePainting.strip(level, player, pos, state);
            case UNDO -> {
                int restored = vstorage.cosmetic.FacePainting.undo(level, player);
                player.sendSystemMessage(
                        net.minecraft.network.chat.Component.translatable(
                                restored > 0
                                        ? "hint.vstorage.paint_undone"
                                        : "hint.vstorage.paint_nothing_to_undo",
                                restored),
                        true);
            }
        }
    }

    /** The brush the player is holding, main hand first, or {@code null} if neither hand has one. */
    private static net.minecraft.world.item.@Nullable ItemStack brushHeldBy(ServerPlayer player) {
        for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
            net.minecraft.world.item.ItemStack held = player.getItemInHand(hand);
            if (held.getItem() instanceof vstorage.item.PaintBrushItem) {
                return held;
            }
        }
        return null;
    }

    /**
     * Every block of the same kind reachable from {@code pos} through touching blocks of that kind (§8.3).
     *
     * <p>The predicate refuses an unloaded position rather than loading it: see {@code FacePainting.copy} for
     * why a cosmetic button is not allowed to force chunks in.
     */
    private static it.unimi.dsi.fastutil.longs.LongSet touchingSameKind(
            net.minecraft.server.level.ServerLevel level, BlockPos pos, Block kind) {
        return vstorage.cosmetic.PaintScope.touching(
                pos.asLong(),
                packed -> {
                    BlockPos candidate = BlockPos.of(packed);
                    return level.isLoaded(candidate) && level.getBlockState(candidate).getBlock() == kind;
                },
                vstorage.cosmetic.PaintUndo.MAX_ENTRIES);
    }

    /** Every block of the same kind on the same network (§6, §8.3). */
    private static void copyOntoNetwork(
            net.minecraft.server.level.ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        vstorage.network.NetworkGraphData data = vstorage.network.NetworkGraphData.get(level);
        int network = data.networkAt(pos);
        if (network == vstorage.network.graph.WiringGraph.NO_NETWORK) {
            say(player, "hint.vstorage.paint_no_network");
            return;
        }
        it.unimi.dsi.fastutil.longs.LongSet targets = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        Block kind = state.getBlock();
        for (long packed : data.wiring().nodesIn(network)) {
            BlockPos candidate = BlockPos.of(packed);
            if (level.isLoaded(candidate) && level.getBlockState(candidate).getBlock() == kind) {
                targets.add(packed);
            }
        }
        copyOnto(level, player, pos, targets);
    }

    private static void copyOnto(
            net.minecraft.server.level.ServerLevel level,
            ServerPlayer player,
            BlockPos source,
            it.unimi.dsi.fastutil.longs.LongSet targets) {
        int changed = vstorage.cosmetic.FacePainting.copy(level, player, source, targets);
        player.sendSystemMessage(
                net.minecraft.network.chat.Component.translatable(
                        changed > 0 ? "hint.vstorage.paint_copied" : "hint.vstorage.paint_copied_none", changed),
                true);
    }

    private static void say(ServerPlayer player, String translationKey) {
        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(translationKey), true);
    }

    private static boolean withinReach(ServerPlayer player, BlockPos pos) {
        // A block's centre, plus a block of slack for the corner the player was actually pointing at.
        double reach = player.blockInteractionRange() + 1.0;
        return pos.distToCenterSqr(player.getEyePosition()) <= reach * reach;
    }
}
