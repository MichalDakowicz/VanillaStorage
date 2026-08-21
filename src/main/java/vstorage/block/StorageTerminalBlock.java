package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import vstorage.block.entity.StorageTerminalBlockEntity;
import vstorage.network.NetworkGraphData;
import vstorage.settings.TerminalLayout;
import vstorage.network.PlacementNotices;
import vstorage.network.graph.NetworkStatus;
import vstorage.network.graph.NodeKind;

/**
 * Storage Terminal — the main way you actually use the network (OVERVIEW §4.4, §7).
 *
 * <p>Horizontally facing, so its back face sits flush in a wall and can wear a facade (§8) while the front
 * stays readable. Like every other block here it does not tick: a terminal nobody has open costs the server
 * nothing (§10).
 */
public class StorageTerminalBlock extends NetworkNodeBlock implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public StorageTerminalBlock(Properties properties) {
        super(NodeKind.TERMINAL, properties);
        this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context)
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StorageTerminalBlockEntity(pos, state);
    }

    /**
     * Opens the terminal (OVERVIEW §7).
     *
     * <p><b>It opens even when the network is broken, and explains itself there.</b> Refusing to open and
     * saying so on the actionbar was the first attempt, and it was worse: a player who clicks a terminal wants
     * the terminal, and a one-line message that vanishes in three seconds is not where you look for "why is
     * this empty". §7 asks for empty states that say what to do — "No hub found — place a Network Hub and
     * connect it with trims" — and the screen is where a player is already looking when they need it.
     */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }

        if (level.getBlockEntity(pos) instanceof StorageTerminalBlockEntity terminal) {
            openTerminal(serverPlayer, terminal, pos);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Opens a terminal at the player's own grid size (§7).
     *
     * <p>The size travels in the menu's extra data because the client has to build the same shape the server
     * did: the slots are placed from it on both sides, and a mismatch would put the player's inventory
     * somewhere the panel is not. Shared with the resize path, which reopens the screen to apply a new size.
     */
    public static void openTerminal(ServerPlayer player, StorageTerminalBlockEntity terminal, BlockPos pos) {
        player.openMenu(terminal, buffer -> {
            buffer.writeBlockPos(pos);
            TerminalLayout.STREAM_CODEC.encode(buffer, StorageTerminalBlockEntity.layoutOf(player));
            // §4.5 — whether this terminal has a crafting grid decides the panel's height, so the client has to
            // know it before it places a single slot.
            buffer.writeBoolean(terminal.hasCraftingGrid());
            // §4.11 — not wireless. The flag is on the wire rather than derived, because the client builds the
            // menu from this buffer and has no way to tell a hub anchor from a terminal one.
            buffer.writeBoolean(false);
        });
    }

    /**
     * OVERVIEW §11 — a terminal placed onto nothing is the other easy way to be confused, so it says so rather
     * than opening an empty screen later and leaving you to guess why.
     */
    @Override
    public void setPlacedBy(
            Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel serverLevel) || !(placer instanceof ServerPlayer player)) {
            return;
        }

        NetworkGraphData.get(serverLevel).notices().queue(player, pos, PlacementNotices.Kind.TERMINAL);
    }

    /**
     * A plain right-click here does this block's job; painting it needs the Tuner in hand.
     *
     * <p>See {@link NetworkNodeBlock#cosmeticsUnlocked}: carrying building blocks past your own network should
     * not repaint it, and reaching a screen should not depend on having empty hands.
     */
    @Override
    protected boolean cosmeticsUnlocked(net.minecraft.world.entity.player.Player player) {
        return holdingTuner(player);
    }

}
