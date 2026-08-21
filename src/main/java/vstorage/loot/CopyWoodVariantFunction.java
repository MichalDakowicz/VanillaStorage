package vstorage.loot;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import vstorage.block.NetworkNodeBlock;
import vstorage.registry.VSDataComponents;

/**
 * Carries a broken block's frame material back onto the dropped item (OVERVIEW §8).
 *
 * <p>A wood variant lives on the blockstate once placed and on a data component once in your hand, and loot
 * is the seam between those two. Without this, breaking a cherry trim would hand you an oak one — a small
 * thing that would make the whole fifteen-material system feel broken.
 *
 * <p>It is a loot <em>function</em> rather than a {@code getDrops} override so that the behaviour stays in
 * data: a pack author can see it in the table, move it, or drop it.
 */
public class CopyWoodVariantFunction extends LootItemConditionalFunction {
    public static final MapCodec<CopyWoodVariantFunction> MAP_CODEC =
            RecordCodecBuilder.mapCodec(instance -> commonFields(instance).apply(instance, CopyWoodVariantFunction::new));

    private CopyWoodVariantFunction(List<LootItemCondition> predicates) {
        super(predicates);
    }

    @Override
    public MapCodec<CopyWoodVariantFunction> codec() {
        return MAP_CODEC;
    }

    @Override
    public Set<ContextKey<?>> getReferencedContextParams() {
        return Set.of(LootContextParams.BLOCK_STATE);
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext context) {
        BlockState state = context.getOptionalParameter(LootContextParams.BLOCK_STATE);
        // Silently doing nothing is right here: the same table may be reached by a context with no block, and
        // the item's own default variant is then the honest answer.
        if (state != null && state.hasProperty(NetworkNodeBlock.VARIANT)) {
            stack.set(VSDataComponents.WOOD_VARIANT.get(), state.getValue(NetworkNodeBlock.VARIANT));
        }
        return stack;
    }

    public static LootItemConditionalFunction.Builder<?> copyWoodVariant() {
        return simpleBuilder(CopyWoodVariantFunction::new);
    }
}
