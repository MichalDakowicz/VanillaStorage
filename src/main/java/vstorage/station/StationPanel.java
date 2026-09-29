package vstorage.station;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.block.StorageTerminalBlock;
import vstorage.block.entity.StorageTerminalBlockEntity;
import vstorage.index.NetworkSnapshot;
import vstorage.item.WirelessTerminalItem;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.payload.StationPanelActionPayload;
import vstorage.network.payload.StationPanelSyncPayload;
import vstorage.registry.VSAttachments;
import vstorage.routing.NetworkRouter;
import vstorage.settings.KeepList;
import vstorage.wireless.WirelessReach;
import vstorage.wireless.WirelessSession;

/** Network access beside a station's native menu, guarded by the server's Tool Link session. */
public final class StationPanel {
    private StationPanel() {}

    /** A client may ask for a new snapshot at most once a second while station menu stays open. */
    private static final Map<UUID, Long> LAST_REFRESH = new HashMap<>();

    static void clear(ServerPlayer player) {
        LAST_REFRESH.remove(player.getUUID());
    }

    public static void send(ServerPlayer player) {
        StationSession.Open open = StationSession.of(player);
        if (open == null || player.level().getServer() == null) {
            return;
        }
        ServerLevel level = player.level().getServer().getLevel(open.networkDimension());
        if (level == null) {
            return;
        }
        NetworkGraphData data = NetworkGraphData.get(level);
        int network = data.networkAt(BlockPos.of(open.linkPos()));
        NetworkStatus status = data.statusOf(network);
        PacketDistributor.sendToPlayer(player, new StationPanelSyncPayload(
                player.containerMenu.containerId,
                open.stationPos(),
                data.index().version(),
                status,
                status == NetworkStatus.ACTIVE ? NetworkSnapshot.of(level, data, network) : List.of(),
                StationLinks.listOn(level, data, network)));
    }

    public static void handle(ServerPlayer player, StationPanelActionPayload payload) {
        StationSession.Open open = StationSession.of(player);
        if (open == null || player.containerMenu.containerId != payload.containerId()
                || player.level().getServer() == null) {
            return;
        }
        ServerLevel level = player.level().getServer().getLevel(open.networkDimension());
        if (level == null) {
            return;
        }
        NetworkGraphData data = NetworkGraphData.get(level);
        int network = data.networkAt(BlockPos.of(open.linkPos()));
        StationLinks.Adopted current = StationLinks.resolve(level, data, network, BlockPos.of(open.stationPos()));
        if (current == null || current.link().asLong() != open.linkPos()) {
            return;
        }

        if (payload.action() == StationPanelActionPayload.Action.REFRESH) {
            if (payload.targetOrRevision() == data.index().version()) {
                return;
            }
            long now = level.getGameTime();
            Long previous = LAST_REFRESH.get(player.getUUID());
            if (previous != null && now >= previous && now - previous < 20) {
                return;
            }
            LAST_REFRESH.put(player.getUUID(), now);
        }

        if (payload.action() == StationPanelActionPayload.Action.RETURN) {
            returnToTerminal(player, open, level);
            return;
        }
        if (payload.action() == StationPanelActionPayload.Action.SWITCH) {
            switchStation(player, open, level, data, network, BlockPos.of(payload.targetOrRevision()));
            return;
        }

        boolean changed = switch (payload.action()) {
            case REFRESH -> false;
            case WITHDRAW -> withdraw(player, level, data, network, payload);
            case DEPOSIT_CARRIED -> depositCarried(player, level, data, network);
            case DEPOSIT_PLAYER -> depositPlayer(player, level, data, network);
            default -> false;
        };
        if (changed || payload.action() != StationPanelActionPayload.Action.REFRESH
                || payload.targetOrRevision() != data.index().version()) {
            send(player);
        }
    }

    private static void returnToTerminal(ServerPlayer player, StationSession.Open open, ServerLevel level) {
        if (open.wireless()) {
            if (open.wirelessLink() == null || !(player.level() instanceof ServerLevel playerLevel)) {
                return;
            }
            WirelessReach.Result reach = WirelessReach.resolve(playerLevel, open.wirelessLink(), player);
            if (!reach.connected()) {
                return;
            }
            StationSession.withCarried(player, () -> {
                WirelessTerminalItem.open(player, open.wirelessLink(), reach.tier(), open.crafting());
                return null;
            });
            WirelessSession.grant(player, open.wirelessLink());
        } else if (level.getBlockEntity(BlockPos.of(open.terminalPos()))
                instanceof StorageTerminalBlockEntity terminal) {
            StationSession.withCarried(player, () -> {
                StorageTerminalBlock.openTerminal(player, terminal, BlockPos.of(open.terminalPos()));
                return null;
            });
        }
    }

    private static void switchStation(
            ServerPlayer player, StationSession.Open open, ServerLevel level,
            NetworkGraphData data, int network, BlockPos target) {
        StationLinks.Adopted adopted = StationLinks.resolve(level, data, network, target);
        if (adopted == null || !StationSession.grantNext(player, adopted.link(), target, open)) {
            return;
        }
        boolean banks = level.getBlockState(target).is(vstorage.registry.VSTags.Blocks.XP_STATIONS)
                || data.bankedXp(adopted.link().asLong()) > 0;
        if (banks) {
            StationXp.send(player, data, adopted.link().asLong());
        } else {
            PacketDistributor.sendToPlayer(player, new vstorage.network.payload.StationBankPayload(0, false, false));
        }
        if (StationSession.withCarried(player, () -> player.openMenu(adopted.provider())).isPresent()) {
            send(player);
        } else {
            StationSession.revoke(player);
            returnToTerminal(player, open, level);
        }
    }

    private static boolean withdraw(
            ServerPlayer player, ServerLevel level, NetworkGraphData data, int network,
            StationPanelActionPayload payload) {
        ItemResource resource = payload.resource();
        if (resource.isEmpty()) {
            return false;
        }
        int wanted = Math.min(Math.max(1, payload.amount()), resource.getMaxStackSize());
        ItemStack carried = player.containerMenu.getCarried();
        if (!carried.isEmpty()) {
            if (!ItemResource.of(carried).equals(resource)) {
                return false;
            }
            wanted = Math.min(wanted, resource.getMaxStackSize() - carried.getCount());
            if (wanted <= 0) {
                return false;
            }
        }
        int breach = NetworkRouter.reserveBreach(level, data, network, resource, wanted);
        if (breach > 0 && !payload.confirmed()) {
            player.sendSystemMessage(Component.translatable(
                    "message.vstorage.strip.reserve", NetworkRouter.reserveOf(data, network, resource)), true);
            return false;
        }
        NetworkRouter.Result result = NetworkRouter.extract(
                level, data, network, resource, wanted, player.blockPosition().asLong(), false, false);
        if (result.moved() <= 0) {
            return false;
        }
        player.containerMenu.setCarried(carried.isEmpty()
                ? resource.toStack(result.moved())
                : carried.copyWithCount(carried.getCount() + result.moved()));
        return true;
    }

    private static boolean depositCarried(
            ServerPlayer player, ServerLevel level, NetworkGraphData data, int network) {
        ItemStack carried = player.containerMenu.getCarried();
        if (carried.isEmpty()) {
            return false;
        }
        NetworkRouter.Result result = NetworkRouter.insert(
                level, data, network, ItemResource.of(carried), carried.getCount(), false);
        int consumed = result.moved() + result.voided();
        if (consumed <= 0) {
            return false;
        }
        player.containerMenu.setCarried(carried.copyWithCount(carried.getCount() - consumed));
        return true;
    }

    private static boolean depositPlayer(
            ServerPlayer player, ServerLevel level, NetworkGraphData data, int network) {
        KeepList keep = player.getData(VSAttachments.KEEP_LIST.get());
        Inventory inventory = player.getInventory();
        boolean moved = false;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (keep.keepsSlot(inventory, slot)) {
                continue;
            }
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || keep.keeps(stack)) {
                continue;
            }
            NetworkRouter.Result result = NetworkRouter.insert(
                    level, data, network, ItemResource.of(stack), stack.getCount(), false);
            int consumed = result.moved() + result.voided();
            if (consumed > 0) {
                inventory.setItem(slot, stack.copyWithCount(stack.getCount() - consumed));
                moved = true;
            }
        }
        return moved;
    }
}
