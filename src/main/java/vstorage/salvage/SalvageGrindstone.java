package vstorage.salvage;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;
import vstorage.network.NetworkGraphData;
import vstorage.network.graph.NetworkStatus;
import vstorage.station.StationLinks;
import vstorage.station.StationSession;

/** Confirmed manual salvage and opt-in automation use native grinding, including hooks, curses and XP. */
public final class SalvageGrindstone {
    private SalvageGrindstone() {}

    public record Station(BlockPos link, BlockPos pos) {}

    public static boolean linked(ServerLevel level, NetworkGraphData data, int network, @Nullable Station station) {
        return station != null && data.networkAt(station.link()) == network
                && level.isLoaded(station.pos()) && level.getBlockState(station.pos()).is(Blocks.GRINDSTONE)
                && station.pos().equals(StationLinks.stationOf(level, station.link()));
    }

    /** Called on user actions or cached automation catalog refreshes, never for each item attempt. */
    public static @Nullable Station find(ServerLevel level, NetworkGraphData data, int network) {
        if (data.statusOf(network) != NetworkStatus.ACTIVE) return null;
        var links = data.wiring().stationsIn(network);
        for (int i = 0; i < links.size(); i++) {
            BlockPos link = BlockPos.of(links.getLong(i));
            BlockPos pos = StationLinks.stationOf(level, link);
            if (pos != null && level.getBlockState(pos).is(Blocks.GRINDSTONE)) return new Station(link, pos);
        }
        return null;
    }

    public record Prepared(SalvageOutcome outcome, @Nullable GrindstoneMenu menu, @Nullable Station station) {
        public boolean grinds() { return this.menu != null; }

        /** Caller owns one physical source item. False leaves that source intact for return to its owner. */
        public boolean take(ServerLevel level, ServerPlayer player, BlockPos bench, ItemStack source) {
            if (this.menu == null || this.station == null) return true;
            var input = this.menu.getSlot(GrindstoneMenu.INPUT_SLOT);
            var result = this.menu.getSlot(GrindstoneMenu.RESULT_SLOT);
            ItemStack expected = result.getItem().copy();
            input.set(source);
            if (expected.isEmpty() || !ItemStack.matches(expected, result.getItem())) {
                input.set(ItemStack.EMPTY);
                return false;
            }
            ItemStack output = result.remove(1);
            var open = new StationSession.Open(this.station.link().asLong(), this.station.pos().asLong(),
                    bench.asLong(), level.dimension(), false, false, null);
            StationSession.withInlineSelection(player, open, () -> {
                result.onTake(player, output);
                return null;
            });
            // A mod may cancel native take. Do not salvage an output while its source remains unconsumed.
            boolean consumed = input.getItem().isEmpty();
            input.set(ItemStack.EMPTY);
            return consumed;
        }
    }

    /** All preview inputs are copies. No output take, inventory edit, XP or salvage happens here. */
    public static Prepared prepare(ServerLevel level, ItemStack stack, SalvageResolver.Mode mode,
            ServerPlayer player, @Nullable Station station) {
        return prepare(level, stack, mode, player, station, false, 100);
    }

    public static Prepared prepare(ServerLevel level, ItemStack stack, SalvageResolver.Mode mode,
            ServerPlayer player, @Nullable Station station, boolean automated, int threshold) {
        var original = SalvageResolver.resolve(level, stack, mode, automated, threshold);
        if (stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME))
            return new Prepared(SalvageOutcome.refused(SalvageRefusal.RENAMED,
                    SalvageResolver.durabilityPercent(stack)), null, null);
        if (original.refusal() != SalvageRefusal.ENCHANTED || station == null
                || !level.getBlockState(station.pos()).is(Blocks.GRINDSTONE)
                || !station.pos().equals(StationLinks.stationOf(level, station.link()))) {
            return new Prepared(original, null, null);
        }
        var provider = level.getBlockState(station.pos()).getMenuProvider(level, station.pos());
        if (provider == null || !(provider.createMenu(-1, player.getInventory(), player) instanceof GrindstoneMenu menu))
            return new Prepared(original, null, null);
        menu.getSlot(GrindstoneMenu.INPUT_SLOT).set(stack.copyWithCount(1));
        ItemStack result = menu.getSlot(GrindstoneMenu.RESULT_SLOT).getItem();
        if (result.isEmpty()) return new Prepared(original, null, null);
        // Names, contents and every other hard refusal still apply after vanilla's conversion.
        var outcome = SalvageResolver.resolve(level, result, mode, automated, threshold);
        return outcome.allowed() ? new Prepared(outcome, menu, station) : new Prepared(outcome, null, null);
    }
}
