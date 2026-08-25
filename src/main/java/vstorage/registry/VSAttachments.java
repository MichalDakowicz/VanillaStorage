package vstorage.registry;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import java.util.function.Supplier;
import vstorage.VanillaStorage;
import vstorage.crafting.CraftPreferences;
import vstorage.settings.KeepList;
import vstorage.settings.TerminalLayout;

/**
 * Per-player state that belongs to the player rather than to any block (OVERVIEW §7).
 *
 * <p>A data attachment rather than a client config file, because "per player" has to mean the same thing on a
 * dedicated server as in single player: your terminal layout follows your account, not the machine you happen
 * to be sitting at, and it is the server that builds the menu whose slots have to be in the right place.
 *
 * <p>{@code copyOnDeath} because losing your grid size to a creeper would be a strange punishment.
 */
public final class VSAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, VanillaStorage.MOD_ID);

    /** §7 — the resizable terminal grid, 3–12 rows by 9–16 columns. */
    public static final Supplier<AttachmentType<TerminalLayout>> TERMINAL_LAYOUT = ATTACHMENTS.register(
            "terminal_layout",
            () -> AttachmentType.builder(() -> TerminalLayout.DEFAULT)
                    .serialize(TerminalLayout.CODEC)
                    .copyOnDeath()
                    .build());

    /** §7 — what quick deposit is not allowed to take. */
    public static final Supplier<AttachmentType<KeepList>> KEEP_LIST = ATTACHMENTS.register(
            "keep_list",
            () -> AttachmentType.builder(() -> KeepList.DEFAULT)
                    .serialize(KeepList.CODEC)
                    .copyOnDeath()
                    .build());

    /**
     * §4.6 — which recipe a player chose, per item, so the planner offers the same path next time.
     *
     * <p>On the player rather than on the network: "I make my planks from birch" is a personal habit, and two
     * people on one base should not fight over it.
     */
    public static final Supplier<AttachmentType<CraftPreferences>> CRAFT_PREFERENCES = ATTACHMENTS.register(
            "craft_preferences",
            () -> AttachmentType.builder(() -> CraftPreferences.EMPTY)
                    .serialize(CraftPreferences.CODEC)
                    .copyOnDeath()
                    .build());

    /**
     * §8.3 — what the last bulk paint changed, so the face screen's Undo has something to put back.
     *
     * <p>The one attachment here with no {@code serialize} and no {@code copyOnDeath}, and both omissions are
     * the point: see {@link vstorage.cosmetic.PaintUndo} for why an undo of a cosmetic edit is not worth a
     * second copy of every painted block in the save file.
     */
    public static final Supplier<AttachmentType<vstorage.cosmetic.PaintUndo>> PAINT_UNDO = ATTACHMENTS.register(
            "paint_undo",
            () -> AttachmentType.builder(() -> vstorage.cosmetic.PaintUndo.EMPTY).build());

    private VSAttachments() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }
}
