package vstorage.cosmetic;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * The bridge between a blockstate and its {@link FaceMask} (OVERVIEW §8.1, §8.3).
 *
 * <p><b>A position with no saved mask is not undecorated; it is decorated the way its block was designed.</b>
 * That default is derived here rather than stored, which is what keeps the cosmetic map sparse: a base with two
 * hundred terminals and no hidden faces saves nothing at all, and the client works the same answer out for
 * itself from the blockstate it already has.
 *
 * <p>The rule is one line long and generic on purpose. A block with a {@code facing} property has one front, so
 * its front is the decorated face; a block without one has no front to point at, so all six are decorated. Every
 * block in the mod falls out of that correctly, and a block added later does too without being listed anywhere.
 */
public final class FaceOverlay {
    /**
     * The name every one of our oriented blocks uses for its facing property.
     *
     * <p>Looked up by name rather than by holding the {@code EnumProperty} instances, because there are five of
     * them across the block classes ({@code StorageTerminalBlock.FACING}, {@code ArmoryRackBlock.FACING}, …) and
     * a list of five would be a list to forget to add to. The name is vanilla's own for a facing property.
     */
    private static final String FACING = "facing";

    private FaceOverlay() {}

    /** The face bit for a world direction. */
    public static int index(Direction direction) {
        return direction.get3DDataValue();
    }

    public static int bit(Direction direction) {
        return FaceMask.bit(index(direction));
    }

    /**
     * The mask a position has when nothing has been painted on it.
     *
     * @return the facing face alone for an oriented block, or {@link FaceMask#ALL} for one with no front
     */
    public static int defaultMask(BlockState state) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(FACING);
        if (property == null) {
            return FaceMask.ALL;
        }
        Comparable<?> value = state.getValue(property);
        // A property named "facing" that is not a direction would be somebody else's idea; treat it as no front
        // rather than guessing, because guessing wrong here means a block with no decoration at all.
        return value instanceof Direction direction ? bit(direction) : FaceMask.ALL;
    }
}
