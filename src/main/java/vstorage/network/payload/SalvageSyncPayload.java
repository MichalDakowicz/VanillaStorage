package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;
import vstorage.salvage.SalvageOutcome;
import vstorage.salvage.SalvageRefusal;
import vstorage.salvage.SalvageResolver;
import vstorage.salvage.SalvageYield;
import vstorage.settings.SalvageSettings;

/**
 * The three panes of the Salvage screen, server to client (OVERVIEW §4.14).
 *
 * <p><b>The yields are computed on the server and sent.</b> That is not the usual division of labour in this mod
 * — sorting, filtering and search all run client-side against the synced index (§10) — and the reason it differs
 * here is that since 1.21.2 the client is not sent the recipe set at all. "What does an iron pickaxe cost" is a
 * question only the server can answer, so the answer travels rather than the data behind it.
 *
 * <p>Which also makes the preview honest in a way a client-side estimate could not be: the numbers on screen are
 * the numbers the commit path will move, because they came from the same {@link SalvageResolver} call.
 *
 * @param containerId the menu this belongs to
 * @param mode        which tab the server believes is open
 * @param candidates  the left pane: everything salvageable, from the network and from the player
 * @param queue       the middle pane: what has been picked, each row with its own resolved yield
 * @param totals      the right pane: the queue's yields added up
 * @param warnings    the right pane's plain-language refusals, one line per reason with a count
 * @param settings    the automation tab's state, which is the block's rather than the queue's
 * @param networkOnly true when the bench is offline, so the screen can say results will go to the player
 */
public record SalvageSyncPayload(
        int containerId,
        SalvageResolver.Mode mode,
        List<Candidate> candidates,
        List<Row> queue,
        List<SalvageYield> totals,
        List<Warning> warnings,
        SalvageSettings settings,
        boolean networkOnly)
        implements CustomPacketPayload {

    /**
     * One row of the candidates pane.
     *
     * @param resource          the item
     * @param count             how many the network and the player hold between them
     * @param durabilityPercent remaining durability, for the row's bar and its sort order
     * @param fromNetwork       whether it came from the network or the player's own inventory
     */
    public record Candidate(ItemResource resource, int count, int durabilityPercent, boolean fromNetwork) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Candidate> STREAM_CODEC = StreamCodec.composite(
                ItemResource.STREAM_CODEC,
                Candidate::resource,
                ByteBufCodecs.VAR_INT,
                Candidate::count,
                ByteBufCodecs.VAR_INT,
                Candidate::durabilityPercent,
                ByteBufCodecs.BOOL,
                Candidate::fromNetwork,
                Candidate::new);
    }

    /**
     * One row of the queue, with the exact yield §4.14 asks each row to show.
     *
     * @param resource the item
     * @param count    how many of it are queued
     * @param outcome  what one of them gives back, or why it will not be taken
     */
    public record Row(ItemResource resource, int count, SalvageOutcome outcome) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Row> STREAM_CODEC = StreamCodec.composite(
                ItemResource.STREAM_CODEC,
                Row::resource,
                ByteBufCodecs.VAR_INT,
                Row::count,
                SalvageOutcome.STREAM_CODEC,
                Row::outcome,
                Row::new);
    }

    /**
     * "2 items skipped: enchanted" — one reason and how many items met it (§4.14).
     *
     * <p>Aggregated rather than sent per item, because the sentence the player needs is about the reason, not
     * about the third sword.
     */
    public record Warning(SalvageRefusal refusal, int count) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Warning> STREAM_CODEC = StreamCodec.composite(
                NeoForgeStreamCodecs.enumCodec(SalvageRefusal.class),
                Warning::refusal,
                ByteBufCodecs.VAR_INT,
                Warning::count,
                Warning::new);
    }

    public static final Type<SalvageSyncPayload> TYPE = new Type<>(VanillaStorage.id("salvage_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SalvageSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    SalvageSyncPayload::containerId,
                    NeoForgeStreamCodecs.enumCodec(SalvageResolver.Mode.class),
                    SalvageSyncPayload::mode,
                    Candidate.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    SalvageSyncPayload::candidates,
                    Row.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    SalvageSyncPayload::queue,
                    SalvageYield.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    SalvageSyncPayload::totals,
                    Warning.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    SalvageSyncPayload::warnings,
                    SalvageSettings.STREAM_CODEC,
                    SalvageSyncPayload::settings,
                    ByteBufCodecs.BOOL,
                    SalvageSyncPayload::networkOnly,
                    SalvageSyncPayload::new);

    public SalvageSyncPayload {
        candidates = List.copyOf(candidates);
        queue = List.copyOf(queue);
        totals = List.copyOf(totals);
        warnings = List.copyOf(warnings);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
