package vstorage.registry;

import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import vstorage.VanillaStorage;
import vstorage.data.SalvageEnabledCondition;

/**
 * Datapack conditions the mod's own data files use (OVERVIEW §4.14).
 *
 * <p>One entry, and it exists so that turning the Salvage Bench off in the server config really does take its
 * recipe away rather than leaving a craftable block that opens nothing. Pack authors can use it too — it is a
 * plain condition, so any recipe or loot table may be gated on the same switch.
 */
public final class VSConditions {
    public static final DeferredRegister<MapCodec<? extends ICondition>> CONDITION_CODECS =
            DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, VanillaStorage.MOD_ID);

    /** §4.14 — true while {@code salvageBench.enabled} is on. */
    public static final java.util.function.Supplier<MapCodec<SalvageEnabledCondition>> SALVAGE_ENABLED =
            CONDITION_CODECS.register("salvage_enabled", () -> SalvageEnabledCondition.CODEC);

    private VSConditions() {}
}
