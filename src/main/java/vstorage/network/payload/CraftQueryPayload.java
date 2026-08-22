package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;
import vstorage.network.sync.PlanEntry;

/**
 * "Work out how I would make this", client to server (OVERVIEW §4.6).
 *
 * <p>Simulated: the server plans and replies, and nothing moves. §4.6 is explicit that nothing runs until the
 * player presses Craft, so asking is free and can be asked again after every change to the amount or the chips.
 *
 * <p>{@code chooseFor} and {@code chooseRecipe} carry a chip click. Sending the choice with the query rather
 * than as its own message means the preference is recorded and the plan re-resolved in one round trip, which is
 * what makes clicking a chip feel like changing the diagram rather than like sending a command.
 *
 * <p>{@code cancelJobs} rides here for exactly the same reason, rather than being a payload of its own: the
 * answer a player wants after cancelling is the planner with the running count back at zero, which is the
 * answer this query already sends. One message, one reply, no second packet whose only job is to say "and now
 * ask again". It cancels <b>this player's</b> jobs on <b>this network</b> and nobody else's — the owner is the
 * sender and the network is the terminal's, so neither is named in the packet and neither can be forged.
 *
 * @param containerId  the terminal menu this belongs to
 * @param resource     the item wanted
 * @param amount       how many; the server clamps it to the bench's per-job cap
 * @param chooseFor    the item a chip was clicked for, or {@link ItemResource#EMPTY}
 * @param chooseRecipe the recipe that chip named, or {@link PlanEntry#NO_RECIPE}
 * @param cancelJobs   drop this player's jobs on this network before answering (§4.6)
 */
public record CraftQueryPayload(
        int containerId,
        ItemResource resource,
        int amount,
        ItemResource chooseFor,
        Identifier chooseRecipe,
        boolean cancelJobs)
        implements CustomPacketPayload {

    public static final Type<CraftQueryPayload> TYPE = new Type<>(VanillaStorage.id("craft_query"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CraftQueryPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    CraftQueryPayload::containerId,
                    ItemResource.STREAM_CODEC,
                    CraftQueryPayload::resource,
                    ByteBufCodecs.VAR_INT,
                    CraftQueryPayload::amount,
                    ItemResource.STREAM_CODEC,
                    CraftQueryPayload::chooseFor,
                    Identifier.STREAM_CODEC,
                    CraftQueryPayload::chooseRecipe,
                    ByteBufCodecs.BOOL,
                    CraftQueryPayload::cancelJobs,
                    CraftQueryPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
