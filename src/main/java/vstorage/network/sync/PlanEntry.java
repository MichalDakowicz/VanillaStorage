package vstorage.network.sync;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.transfer.item.ItemResource;
import vstorage.crafting.PlanNode;

/**
 * One row of a crafting plan, on the wire (OVERVIEW §4.6).
 *
 * <p><b>A flat list with a depth, not a nested tree.</b> §4.6 asks for a "clickable diagram", and an indented
 * list is the version of that a Minecraft GUI can actually draw and scroll: boxes and arrows in a 320-pixel
 * panel would be four items wide before they overlapped. The depth is all the structure the drawing needs, and
 * a flat list is one packet rather than a recursive codec.
 *
 * <p>Counts for the chips are deliberately absent. §4.6 wants in-stock counts on them, and the terminal already
 * has the whole network's item list synced (§10) — so the client fills those in itself rather than the server
 * sending numbers it has already sent.
 *
 * @param depth      how far in to indent; 0 is the requested item
 * @param resource   the item this row is about
 * @param needed     how many this branch wants
 * @param fromStock  how many come off the shelf
 * @param toCraft    how many will be made
 * @param status     green, amber or red
 * @param recipe     the chosen recipe, or {@link #NO_RECIPE} when there is none
 * @param chips      the alternatives for this row, for §4.6's clickable chips
 */
public record PlanEntry(
        int depth,
        ItemResource resource,
        int needed,
        int fromStock,
        int toCraft,
        PlanNode.Status status,
        Identifier recipe,
        List<Chip> chips) {

    /** Stands in for "no recipe was chosen": a row satisfied from stock, or a dead end. */
    public static final Identifier NO_RECIPE = Identifier.fromNamespaceAndPath("vstorage", "none");

    /**
     * One alternative recipe, named after its most characteristic ingredient (§4.6).
     *
     * @param recipe the recipe's identifier, which is what a remembered preference stores
     * @param label  the item the chip is drawn as
     */
    public record Chip(Identifier recipe, ItemResource label) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Chip> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Chip::recipe, ItemResource.STREAM_CODEC, Chip::label, Chip::new);
    }

    /**
     * Hand-rolled because {@link StreamCodec#composite} tops out at six components and this has eight.
     *
     * <p>The status travels as one byte rather than as an enum codec: it is three values that will not grow, and
     * the ordinal is what the drawing switches on anyway.
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, PlanEntry> STREAM_CODEC = StreamCodec.of(
            (buffer, entry) -> {
                ByteBufCodecs.VAR_INT.encode(buffer, entry.depth);
                ItemResource.STREAM_CODEC.encode(buffer, entry.resource);
                ByteBufCodecs.VAR_INT.encode(buffer, entry.needed);
                ByteBufCodecs.VAR_INT.encode(buffer, entry.fromStock);
                ByteBufCodecs.VAR_INT.encode(buffer, entry.toCraft);
                buffer.writeByte(entry.status.ordinal());
                Identifier.STREAM_CODEC.encode(buffer, entry.recipe);
                Chip.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, entry.chips);
            },
            buffer -> new PlanEntry(
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ItemResource.STREAM_CODEC.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    PlanNode.Status.values()[buffer.readByte() % PlanNode.Status.values().length],
                    Identifier.STREAM_CODEC.decode(buffer),
                    Chip.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer)));

    public PlanEntry {
        chips = List.copyOf(chips);
    }

    /** How many of this row's item the plan cannot account for. Non-zero only on a red row. */
    public int shortfall() {
        return Math.max(0, this.needed - this.fromStock - this.toCraft);
    }

    public boolean hasRecipe() {
        return !NO_RECIPE.equals(this.recipe);
    }
}
