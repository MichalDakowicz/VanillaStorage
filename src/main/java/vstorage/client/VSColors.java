package vstorage.client;

import java.util.List;
import java.util.Set;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import vstorage.block.NetworkNodeBlock;
import vstorage.cosmetic.TrimColor;
import vstorage.registry.VSBlocks;

/**
 * Dye tinting (OVERVIEW §8).
 *
 * <p>Sixteen colours from one texture: the base coat is drawn flat and the dye is multiplied over it at render
 * time, so a colour costs nothing in art and nothing in registry entries. The tint index lives on the base coat's
 * faces in our own {@code vs_*} model templates, because a face with no tint index cannot be coloured at all —
 * and it lives on <em>only</em> those faces, which is the point of §8.1's split: a dyed terminal tints its frame
 * and keeps its screen the colour it was drawn.
 *
 * <p><b>Every block that carries the {@code color} blockstate is registered here, and that is not a detail.</b>
 * The dye gesture lives on {@link NetworkNodeBlock}, so it works on all of them; a block that took the dye,
 * consumed it and stored the colour without ever being handed a tint source drew exactly as before. The third
 * test round found it on the automation nodes ("takes the dye but doesnt change color") and it was equally true
 * of the crafting terminal, the two benches, the resonator and the monitor. The rule now is: if the block has
 * {@link NetworkNodeBlock#COLOR}, it is in the list below.
 *
 * <p>The Armory Rack and the Backpack Dock take no dye: neither is a {@link NetworkNodeBlock} and neither has a
 * {@code color} property at all, because they are furniture for a gear room rather than wiring. The dock still gets
 * a tint source, a constant one: since undyed became copper ({@link TrimColor#UNDYED_TINT}), a block with no source
 * draws the near-grey base coat itself, and the dock would have been the one grey block in a copper room. <b>The
 * rack deliberately has no source</b>: its base is its own wooden texture drawn in colour ({@code block/base_wood},
 * §4.13 — it is made of planks), and no source is exactly "draw the texture unchanged".
 *
 * <p>Client only, and deliberately so: the dye is a blockstate the server owns, and this is only how it is
 * drawn. A dedicated server never runs a line of it.
 */
public final class VSColors {
    private VSColors() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(VSColors::onRegisterBlockTints);
    }

    private static void onRegisterBlockTints(RegisterColorHandlersEvent.BlockTintSources event) {
        BlockTintSource dye = new BlockTintSource() {
            @Override
            public int color(BlockState state) {
                return state.getValue(NetworkNodeBlock.COLOR).tint();
            }

            @Override
            public Set<Property<?>> relevantProperties() {
                // Without this the chunk mesh is not rebuilt when only the colour changed, and a freshly dyed
                // trim keeps its old colour until something else nearby forces a rebuild.
                return Set.of(NetworkNodeBlock.COLOR);
            }
        };

        event.register(
                List.of(dye),
                VSBlocks.STORAGE_TRIM.get(),
                VSBlocks.STORAGE_LINK.get(),
                VSBlocks.NETWORK_HUB.get(),
                VSBlocks.STORAGE_TERMINAL.get(),
                VSBlocks.CRAFTING_TERMINAL.get(),
                VSBlocks.ARTISAN_BENCH.get(),
                VSBlocks.SALVAGE_BENCH.get(),
                VSBlocks.RESONATOR.get(),
                VSBlocks.BEACON_UPLINK.get(),
                VSBlocks.ECHO_ANCHOR.get(),
                VSBlocks.STORAGE_MONITOR.get(),
                VSBlocks.IMPORT_NODE.get(),
                VSBlocks.EXPORT_NODE.get(),
                VSBlocks.STOCK_NODE.get(),
                // §4.16 — the cables take the dye too, and they are the form it shows on best: a run across a
                // room is a coloured line, where a dyed trim in a wall is a coloured wall. Leaving them out
                // would not be a missing feature so much as a silent one — they carry NetworkNodeBlock.COLOR
                // like everything above, so the property would be there and simply never drawn.
                VSBlocks.CABLE.get(),
                VSBlocks.LINK_CABLE.get(),
                VSBlocks.TOOL_CABLE.get(),
                VSBlocks.IMPORT_CABLE.get(),
                VSBlocks.EXPORT_CABLE.get(),
                VSBlocks.STOCK_CABLE.get());

        BlockTintSource undyed = state -> TrimColor.UNDYED_TINT;
        event.register(List.of(undyed), VSBlocks.BACKPACK_DOCK.get());
    }
}
