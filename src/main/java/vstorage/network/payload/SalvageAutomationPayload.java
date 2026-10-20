package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;
import vstorage.salvage.SalvageYield;
import vstorage.settings.SalvageAutoState;

/** Server-derived readiness, next yield and actual progress for the open bench. Preview consumes nothing. */
public record SalvageAutomationPayload(int containerId, SalvageAutoState state, int ready, ItemResource next,
        List<SalvageYield> yields, List<SalvageSyncPayload.Warning> skipped, Progress progress) implements CustomPacketPayload {
    public record Progress(long processed, ItemResource last, boolean linked, int banked) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Progress> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Progress::processed, ItemResource.STREAM_CODEC, Progress::last,
                ByteBufCodecs.BOOL, Progress::linked, ByteBufCodecs.VAR_INT, Progress::banked, Progress::new);
    }

    public static final Type<SalvageAutomationPayload> TYPE = new Type<>(VanillaStorage.id("salvage_automation"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SalvageAutomationPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SalvageAutomationPayload::containerId,
            NeoForgeStreamCodecs.enumCodec(SalvageAutoState.class), SalvageAutomationPayload::state,
            ByteBufCodecs.VAR_INT, SalvageAutomationPayload::ready,
            ItemResource.STREAM_CODEC, SalvageAutomationPayload::next,
            SalvageYield.STREAM_CODEC.apply(ByteBufCodecs.list()), SalvageAutomationPayload::yields,
            SalvageSyncPayload.Warning.STREAM_CODEC.apply(ByteBufCodecs.list()), SalvageAutomationPayload::skipped,
            Progress.STREAM_CODEC, SalvageAutomationPayload::progress, SalvageAutomationPayload::new);

    public static SalvageAutomationPayload empty(int id) {
        return new SalvageAutomationPayload(id, SalvageAutoState.OFF, 0, ItemResource.EMPTY,
                List.of(), List.of(), new Progress(0, ItemResource.EMPTY, false, 0));
    }

    public SalvageAutomationPayload { yields = List.copyOf(yields); skipped = List.copyOf(skipped); }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
