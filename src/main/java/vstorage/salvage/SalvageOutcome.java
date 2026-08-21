package vstorage.salvage;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

/**
 * What the bench would do with one item, decided before anything is consumed (OVERVIEW §4.14).
 *
 * <p>§4.14's rule is that nothing is consumed before the player clicks, so a preview and a commit have to be the
 * <em>same</em> computation — this record is what makes that possible: {@link SalvageResolver} produces it, the
 * screen draws it, and the commit path re-derives it and moves exactly what it says. A separate "do it" code
 * path would be a second answer to the same question and would eventually disagree.
 *
 * @param refusal           why the bench will not take it, or {@link SalvageRefusal#NONE}
 * @param yields            what comes back, empty when refused
 * @param durabilityPercent remaining durability, 0..100, for the row's bar and its "(47% durability)" label
 * @param successor         the item a §4.15 uncraft steps down to, encoded as a yield with {@code scaled} false,
 *                          or empty for a salvage and for a base-tier teardown
 */
public record SalvageOutcome(
        SalvageRefusal refusal,
        List<SalvageYield> yields,
        int durabilityPercent,
        List<SalvageYield> successor) {

    public static final SalvageOutcome NOTHING =
            new SalvageOutcome(SalvageRefusal.NO_RECIPE, List.of(), 100, List.of());

    public static final StreamCodec<RegistryFriendlyByteBuf, SalvageOutcome> STREAM_CODEC = StreamCodec.composite(
            NeoForgeStreamCodecs.enumCodec(SalvageRefusal.class),
            SalvageOutcome::refusal,
            SalvageYield.STREAM_CODEC.apply(ByteBufCodecs.list()),
            SalvageOutcome::yields,
            ByteBufCodecs.VAR_INT,
            SalvageOutcome::durabilityPercent,
            SalvageYield.STREAM_CODEC.apply(ByteBufCodecs.list()),
            SalvageOutcome::successor,
            SalvageOutcome::new);

    public SalvageOutcome {
        yields = List.copyOf(yields);
        successor = List.copyOf(successor);
        durabilityPercent = Math.clamp(durabilityPercent, 0, 100);
    }

    /** A refusal, carrying the durability so the row still reads correctly while greyed. */
    public static SalvageOutcome refused(SalvageRefusal refusal, int durabilityPercent) {
        return new SalvageOutcome(refusal, List.of(), durabilityPercent, List.of());
    }

    /** Whether the bench will act on this item. */
    public boolean allowed() {
        return this.refusal.allowed();
    }

    /**
     * Whether acting on it would actually give anything back.
     *
     * <p>Separate from {@link #allowed()} because they are different failures: a worn-out iron pickaxe is a
     * perfectly acceptable item whose yield rounds to nothing, and consuming it for nothing would be the bench
     * eating gear. {@link SalvageResolver} turns this into {@link SalvageRefusal#NO_YIELD}.
     */
    public boolean productive() {
        if (!this.successor.isEmpty()) {
            return true;
        }
        for (SalvageYield yield : this.yields) {
            if (yield.amount() > 0) {
                return true;
            }
        }
        return false;
    }

    /** The yields and the stepped-down item as one list, which is what the outcome pane totals. */
    public List<SalvageYield> everything() {
        if (this.successor.isEmpty()) {
            return this.yields;
        }
        List<SalvageYield> all = new ArrayList<>(this.yields.size() + this.successor.size());
        all.addAll(this.successor);
        all.addAll(this.yields);
        return all;
    }
}
