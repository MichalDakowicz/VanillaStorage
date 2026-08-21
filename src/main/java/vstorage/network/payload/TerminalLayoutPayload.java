package vstorage.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import vstorage.VanillaStorage;
import vstorage.settings.TerminalLayout;

/**
 * "This is the grid size I want", client to server (OVERVIEW §7, §14 2.4).
 *
 * <p>Sent when a resize drag ends, not while it is happening: the menu's slots are built at open time and
 * cannot move, so applying a size means reopening the screen, and doing that on every pixel of a drag would be
 * unusable. The layout is clamped by {@link TerminalLayout} itself, so this packet cannot ask for a grid that
 * does not fit on a screen.
 *
 * @param containerId the terminal menu this belongs to
 * @param layout      the requested size
 */
public record TerminalLayoutPayload(int containerId, TerminalLayout layout) implements CustomPacketPayload {

    public static final Type<TerminalLayoutPayload> TYPE = new Type<>(VanillaStorage.id("terminal_layout"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalLayoutPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    TerminalLayoutPayload::containerId,
                    TerminalLayout.STREAM_CODEC,
                    TerminalLayoutPayload::layout,
                    TerminalLayoutPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
