package com.example.akaishi.forbidden.nether.scrub;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class WeatheredRootBlock extends DecorativeScrubBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape NS = Shapes.or(Block.box(1,0,6,15,4,10), Block.box(8,0,3,11,3,8), Block.box(4,0,9,7,2,13));
    private static final VoxelShape EW = Shapes.or(Block.box(6,0,1,10,4,15), Block.box(8,0,8,13,3,11), Block.box(3,0,4,7,2,7));
    private static final VoxelShape SOUTH = Shapes.or(Block.box(1,0,6,15,4,10), Block.box(5,0,8,8,3,13), Block.box(9,0,3,12,2,7));
    private static final VoxelShape WEST = Shapes.or(Block.box(6,0,1,10,4,15), Block.box(3,0,5,8,3,8), Block.box(9,0,9,13,2,12));
    public WeatheredRootBlock(Properties properties) {
        super(properties, NS);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()); }
    @Override public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override public BlockState mirror(BlockState state, Mirror mirror) { return rotate(state, mirror.getRotation(state.getValue(FACING))); }
    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return switch(state.getValue(FACING)) { case EAST -> EW; case SOUTH -> SOUTH; case WEST -> WEST; default -> NS; };
    }
}
