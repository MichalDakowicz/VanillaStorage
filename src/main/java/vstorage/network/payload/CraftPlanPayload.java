package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;
import vstorage.network.sync.PlanEntry;

/**
 * The answer to a craft query: the plan, and its summary (OVERVIEW §4.6).
 *
 * <p>§4.6 wants the player to confirm "the summarised plan", so everything the confirmation needs is here rather
 * than worked out twice on both sides: whether it can be done, what is short if not, how many steps and how long
 * they will take, and whether saying yes spends an item reserve (§5.3).
 *
 * <p>Answered once per question, not kept live. A diagram that redrew itself thirty times a second while the
 * network moved would be unreadable, and re-asking is one packet.
 *
 * @param containerId  the terminal menu this belongs to
 * @param target       the item that was asked about
 * @param amount       the amount the server actually planned for, after its own caps
 * @param rows         the tree, flattened, in draw order
 * @param crafts       total craft steps
 * @param stepTicks    what one step costs at this network's benches, for the time estimate
 * @param reserveDip   how many items the plan would take out of a reserve, or zero (§5.3)
 * @param flags        {@link #FLAG_COMPLETE} and {@link #FLAG_TRUNCATED}
 */
public record CraftPlanPayload(
        int containerId,
        ItemResource target,
        int amount,
        List<PlanEntry> rows,
        int crafts,
        int stepTicks,
        int reserveDip,
        int flags)
        implements CustomPacketPayload {

    /** The plan accounts for everything and can be run. */
    public static final int FLAG_COMPLETE = 1;

    /** The plan hit the planner's step limit, so it is not the whole answer and may not be run. */
    public static final int FLAG_TRUNCATED = 2;

    public static final Type<CraftPlanPayload> TYPE = new Type<>(VanillaStorage.id("craft_plan"));

    /** Hand-rolled: {@link StreamCodec#composite} tops out at six components and this has eight. */
    public static final StreamCodec<RegistryFriendlyByteBuf, CraftPlanPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                ByteBufCodecs.VAR_INT.encode(buffer, payload.containerId);
                ItemResource.STREAM_CODEC.encode(buffer, payload.target);
                ByteBufCodecs.VAR_INT.encode(buffer, payload.amount);
                PlanEntry.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, payload.rows);
                ByteBufCodecs.VAR_INT.encode(buffer, payload.crafts);
                ByteBufCodecs.VAR_INT.encode(buffer, payload.stepTicks);
                ByteBufCodecs.VAR_INT.encode(buffer, payload.reserveDip);
                ByteBufCodecs.VAR_INT.encode(buffer, payload.flags);
            },
            buffer -> new CraftPlanPayload(
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ItemResource.STREAM_CODEC.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    PlanEntry.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer)));

    public CraftPlanPayload {
        rows = List.copyOf(rows);
    }

    public boolean isComplete() {
        return (this.flags & FLAG_COMPLETE) != 0;
    }

    public boolean isTruncated() {
        return (this.flags & FLAG_TRUNCATED) != 0;
    }

    /** Whether pressing Craft needs the reserve confirmation of §5.3. */
    public boolean needsReserveConfirmation() {
        return this.reserveDip > 0;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
