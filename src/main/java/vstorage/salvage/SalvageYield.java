package vstorage.salvage;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * One line of what a salvage gives back (OVERVIEW §4.14).
 *
 * <p>{@code scaled} is on the record rather than being forgotten once the arithmetic is done, because the screen
 * has to be able to say <em>why</em> a netherite ingot came back whole while the diamonds under it did not.
 * §4.14 makes a point of that asymmetry being deliberate; a yield list that only carried numbers would leave the
 * player to guess at it.
 *
 * @param resource what comes back
 * @param amount   how much, already rounded and already capped by {@link SalvageMath}
 * @param scaled   whether durability and efficiency were applied. False for tier and trim materials.
 */
public record SalvageYield(ItemResource resource, int amount, boolean scaled) {
    public static final StreamCodec<RegistryFriendlyByteBuf, SalvageYield> STREAM_CODEC = StreamCodec.composite(
            ItemResource.STREAM_CODEC,
            SalvageYield::resource,
            ByteBufCodecs.VAR_INT,
            SalvageYield::amount,
            ByteBufCodecs.BOOL,
            SalvageYield::scaled,
            SalvageYield::new);

    /** A scaled yield: the ordinary case, materials the craft consumed. */
    public static SalvageYield scaled(ItemResource resource, int amount) {
        return new SalvageYield(resource, amount, true);
    }

    /** A yield returned in full: a tier upgrade material or an armour trim (§4.14). */
    public static SalvageYield whole(ItemResource resource, int amount) {
        return new SalvageYield(resource, amount, false);
    }

    public SalvageYield plus(int extra) {
        return new SalvageYield(this.resource, this.amount + extra, this.scaled);
    }
}
