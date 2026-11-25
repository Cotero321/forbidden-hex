package com.example.akaishi.forbidden.nether.scrub;

import com.example.akaishi.forbidden.nether.groundcover.GroundcoverBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Static decoration: no crop, growth, bonemeal, entity or production behavior. */
public class DecorativeScrubBlock extends Block {
    private final VoxelShape shape;
    public DecorativeScrubBlock(Properties properties, VoxelShape shape) { super(properties); this.shape = shape; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return shape; }
    @Override public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        var below = world.getBlockState(pos.below());
        return below.getFluidState().isEmpty() && GroundcoverBlock.naturalHost(below);
    }
    @Override public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
            LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        return direction == Direction.DOWN && !canSurvive(state, world, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, neighbor, world, pos, neighborPos);
    }
}
