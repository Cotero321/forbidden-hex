package com.example.akaishi.forbidden.ember;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

final class WaystoneBlock extends HorizontalDirectionalBlock {
    private static final BooleanProperty RETURN = BooleanProperty.create("returning");

    WaystoneBlock() {
        super(Properties.copy(Blocks.CHISELED_DEEPSLATE).requiresCorrectToolForDrops());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(RETURN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, RETURN);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (!player.getItemInHand(hand).isEmpty() || !player.mayBuild()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            BlockState next = player.isShiftKeyDown() ? state.cycle(RETURN)
                    : state.setValue(FACING, state.getValue(FACING).getClockWise());
            level.setBlockAndUpdate(pos, next);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
