package vstorage.registry;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import vstorage.VanillaStorage;
import vstorage.loot.CopyWoodVariantFunction;

/** Loot function types, so the mod's loot behaviour stays visible and editable in datapacks. */
public final class VSLootFunctions {
    public static final DeferredRegister<MapCodec<? extends LootItemFunction>> LOOT_FUNCTIONS =
            DeferredRegister.create(Registries.LOOT_FUNCTION_TYPE, VanillaStorage.MOD_ID);

    /** OVERVIEW §8 — carries the frame material from the broken blockstate onto the dropped item. */
    public static final DeferredHolder<MapCodec<? extends LootItemFunction>, MapCodec<CopyWoodVariantFunction>>
            COPY_WOOD_VARIANT = LOOT_FUNCTIONS.register("copy_wood_variant", () -> CopyWoodVariantFunction.MAP_CODEC);

    private VSLootFunctions() {}
}
