package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 粉笔线：贴地 1/16 高的薄片。三个大类各一种颜色，颜色由 CATEGORY 状态决定。只能由粉笔放在核心的合法槽位上。 */
public final class RitualChalkBlock extends Block implements RitualStructurePart {
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

    public RitualChalkBlock() {
        super(Properties.of().noCollission().instabreak().noOcclusion().pushReaction(PushReaction.DESTROY));
        registerDefaultState(stateDefinition.any().setValue(RitualProperties.FORMED, false)
                .setValue(RitualProperties.CATEGORY, RitualCategory.NETHER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RitualProperties.FORMED, RitualProperties.CATEGORY);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                  BlockPos pos, BlockPos neighborPos) {
        return direction == Direction.DOWN && !state.canSurvive(level, pos)
                ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }
}
