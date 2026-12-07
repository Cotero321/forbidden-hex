package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 粉笔线：贴地 1/16 高的薄片。三个大类各一种颜色，颜色由 CATEGORY 状态决定。只能由粉笔放在核心的合法槽位上。 */
public final class RitualChalkBlock extends Block implements RitualStructurePart, EntityBlock {
    public static final BooleanProperty WRITTEN = BooleanProperty.create("written");
    public static final int FORMATION_EVENT = 1;
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

    public RitualChalkBlock() {
        super(Properties.of().noCollission().instabreak().noOcclusion().pushReaction(PushReaction.DESTROY));
        registerDefaultState(stateDefinition.any().setValue(WRITTEN, false).setValue(RitualProperties.FORMED, false)
                .setValue(RitualProperties.CATEGORY, RitualCategory.NETHER));
    }

    @Override
    public RitualChalkBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RitualChalkBlockEntity(pos, state);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(WRITTEN) || state.getValue(RitualProperties.CATEGORY) == RitualCategory.OVERWORLD
                || random.nextInt(5) != 0) return;
        if (level.getBlockEntity(pos) instanceof RitualChalkBlockEntity mark && !mark.wordId().isEmpty()) {
            RitualFxHooks.client().chalkMotes(mark, state.getValue(RitualProperties.CATEGORY), random);
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RitualProperties.FORMED, RitualProperties.CATEGORY, WRITTEN);
    }

    @Override
    public boolean triggerEvent(BlockState state, Level level, BlockPos pos, int event, int data) {
        if (event != FORMATION_EVENT) return super.triggerEvent(state, level, pos, event, data);
        // The block event can reach the client before the section's updated FORMED state.
        if (!level.isClientSide && (!state.getValue(WRITTEN) || !state.getValue(RitualProperties.FORMED))) return false;
        if (level.isClientSide && level.getBlockEntity(pos) instanceof RitualChalkBlockEntity mark) {
            mark.beginFormation(level.getGameTime());
        }
        return true;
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
