package vstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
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
import vstorage.block.entity.ArmoryRackBlockEntity;
import vstorage.cosmetic.WoodVariant;
import vstorage.registry.VSDataComponents;

/**
 * Armory Rack — 54 slots of gear in one block (OVERVIEW §4.13).
 *
 * <p>Tools, weapons and armour are the worst thing that can happen to a chest room: two hundred items, two
 * hundred slots, none of them stacking. The rack is a cabinet for exactly those. It is a rack rather than a
 * magic box — no compression, no hidden capacity, just a purpose-built block whose filter is inherent instead
 * of configured.
 *
 * <p><b>Not a network node.</b> It is a container, so it joins clusters by touching them exactly as a chest
 * does and a Storage Link adopts it with the rest of the wall. What makes it special to routing is a tag:
 * {@code vstorage:priority/rack} defaults it to +25/+25 (§5.5), so gear fills racks first and only spills into
 * chests once they are full — the drawer case, one tier up, and with no configuration either.
 */
public class ArmoryRackBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** §8 — the same frame material system every other block in the family uses. */
    public static final EnumProperty<WoodVariant> VARIANT = NetworkNodeBlock.VARIANT;

    public ArmoryRackBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(VARIANT, WoodVariant.DEFAULT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, VARIANT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(
                        VARIANT,
                        context.getItemInHand()
                                .getOrDefault(VSDataComponents.WOOD_VARIANT.get(), WoodVariant.DEFAULT));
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
        return new ArmoryRackBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof ArmoryRackBlockEntity rack) {
            serverPlayer.openMenu(rack, pos);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Spills the rack's contents when it is broken.
     *
     * <p>A chest's behaviour, and the only safe one: gear inside a block that has just vanished has to go
     * somewhere. Carrying the inventory in the dropped item instead would make a rack of netherite pocketable
     * as a single item, which is a different block from the one §4.13 describes.
     */
    @Override
    protected void affectNeighborsAfterRemoval(
            BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        if (level.getBlockEntity(pos) instanceof ArmoryRackBlockEntity rack) {
            Containers.dropContents(level, pos, rack);
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    @Override
    public ItemStack getCloneItemStack(
            LevelReader level, BlockPos pos, BlockState state, boolean includeData, Player player) {
        ItemStack stack = super.getCloneItemStack(level, pos, state, includeData, player);
        stack.set(VSDataComponents.WOOD_VARIANT.get(), state.getValue(VARIANT));
        return stack;
    }
}
