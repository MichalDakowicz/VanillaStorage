package vstorage.data;

import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;
import vstorage.config.VSConfig;

/**
 * {@code vstorage:salvage_enabled} — a recipe condition that reads the server config (OVERVIEW §4.14).
 *
 * <p>§4.14 asks for {@code salvageBench.enabled = false} to make the block inert <em>and its recipe
 * unavailable</em>, and a condition is the only way to do the second half honestly. The alternative — hiding the
 * recipe in code — would leave a recipe JEI still lists and a recipe book entry that does nothing.
 *
 * <p><b>Only ever evaluated server-side.</b> Conditions are checked when a datapack is read; recipes reach a
 * client through their stream codec, which never touches this. So reading a server-only config here is safe in a
 * way it would not be anywhere near a screen.
 *
 * <p>A config that has not loaded yet answers <b>true</b>. Refusing to load a recipe because we could not check
 * would take the block away from a world whose owner never turned it off, and the opposite mistake — one extra
 * craftable block until the next {@code /reload} — is the smaller one.
 */
public record SalvageEnabledCondition() implements ICondition {
    public static final SalvageEnabledCondition INSTANCE = new SalvageEnabledCondition();

    public static final MapCodec<SalvageEnabledCondition> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public boolean test(IContext context) {
        return !VSConfig.SERVER_SPEC.isLoaded() || VSConfig.SERVER.salvageEnabled.get();
    }

    @Override
    public MapCodec<? extends ICondition> codec() {
        return CODEC;
    }
}
