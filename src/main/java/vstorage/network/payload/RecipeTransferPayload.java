package vstorage.network.payload;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.VanillaStorage;

/**
 * "Fill the crafting grid with these" — a JEI recipe transfer, client to server (OVERVIEW §4.5, §9.3).
 *
 * <p>The client sends a <em>concrete item per grid slot</em>, and that is the important
 * choice. A recipe id would make the server re-decide which of an ingredient's twenty possible items to use,
 * and it would decide differently from the client that had just shown the player a specific one — "I clicked
 * the recipe with birch planks and got oak" is a bug report with no good answer. Sending the choice keeps the
 * decision where the information is.
 *
 * <p>It is still only a request. The server takes nothing on trust: every named item is looked for in the
 * player's own inventory and then in the network, and a slot that cannot be supplied is simply left empty. A
 * client that names diamonds it does not have gets an empty grid, not diamonds.
 *
 * @param containerId  the terminal menu this belongs to
 * @param slots        nine entries in row-major order; {@link ItemResource#EMPTY} for a slot the recipe leaves blank
 * @param maxTransfer  fill as many sets as the materials allow rather than exactly one
 * @param recipe       optional recipe id to select among Core's matching results, never used as an item source
 */
public record RecipeTransferPayload(int containerId, List<ItemResource> slots, boolean maxTransfer, String recipe)
        implements CustomPacketPayload {

    /** The grid is 3×3, so a payload naming any other number of slots is malformed and dropped. */
    public static final int SLOT_COUNT = 9;

    public static final Type<RecipeTransferPayload> TYPE = new Type<>(VanillaStorage.id("recipe_transfer"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RecipeTransferPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    RecipeTransferPayload::containerId,
                    ItemResource.STREAM_CODEC.apply(ByteBufCodecs.list(SLOT_COUNT)),
                    RecipeTransferPayload::slots,
                    ByteBufCodecs.BOOL,
                    RecipeTransferPayload::maxTransfer,
                    ByteBufCodecs.STRING_UTF8,
                    RecipeTransferPayload::recipe,
                    RecipeTransferPayload::new);

    public RecipeTransferPayload(int containerId, List<ItemResource> slots, boolean maxTransfer) {
        this(containerId, slots, maxTransfer, "");
    }

    public RecipeTransferPayload {
        slots = List.copyOf(slots);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
