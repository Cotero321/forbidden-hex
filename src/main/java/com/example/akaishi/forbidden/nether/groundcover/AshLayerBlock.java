package com.example.akaishi.forbidden.nether.groundcover;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Batch 2c A04: thin ash stacks 1..8 layers (2 px each) by hand, like snow layers but without melting,
 * random ticks or gravity. Shape and collision share the full layer height. Worldgen places the default single layer.
 */
public final class AshLayerBlock extends GroundcoverBlock {
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    private static final VoxelShape[] SHAPES = new VoxelShape[9];
    static { for (int i = 1; i <= 8; i++) SHAPES[i] = Block.box(0, 0, 0, 16, i * 2, 16); }

    public AshLayerBlock(Properties properties) {
        super(Kind.ASH, properties);
        registerDefaultState(stateDefinition.any().setValue(LAYERS, 1));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAYERS);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(LAYERS)];
    }

    /** Only the same item adds a layer (on the top face when clicked directly); other items keep the old non-replaceable rule. */
    @Override public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        if (context.getItemInHand().is(asItem()) && state.getValue(LAYERS) < 8)
            return !context.replacingClickedOnBlock() || context.getClickedFace() == Direction.UP;
        return super.canBeReplaced(state, context);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState existing = context.getLevel().getBlockState(context.getClickedPos());
        return existing.is(this) ? existing.setValue(LAYERS, Math.min(8, existing.getValue(LAYERS) + 1))
                : super.getStateForPlacement(context);
    }
}
