package com.example.akaishi.forbidden.nether.groundcover;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Fixed upward-facing surface decoration; no melting or lichen spreading. Only thin ash ({@link AshLayerBlock}) stacks 1..8 layers by hand. */
public class GroundcoverBlock extends Block {
    public enum Kind { ASH, RUBBLE, LICHEN, GRASS }
    private static final VoxelShape ASH_SHAPE = Block.box(0, 0, 0, 16, 2, 16);
    private static final VoxelShape LICHEN_SHAPE = Block.box(0, 0, 0, 16, .5, 16);
    private static final VoxelShape GRASS_SHAPE = Block.box(2, 0, 2, 14, 10, 14);
    private static final VoxelShape RUBBLE_SHAPE = Shapes.or(
            Block.box(1, 0, 2, 7, 4, 8), Block.box(8, 0, 7, 15, 3, 14), Block.box(9, 0, 1, 13, 2, 5));
    private final Kind kind;

    public GroundcoverBlock(Kind kind, Properties properties) { super(properties); this.kind = kind; }
    public Kind kind() { return kind; }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (kind) {
            case ASH -> ASH_SHAPE;
            case RUBBLE -> RUBBLE_SHAPE;
            case LICHEN -> LICHEN_SHAPE;
            case GRASS -> GRASS_SHAPE;
        };
    }

    @Override public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockState support = level.getBlockState(pos.below());
        return support.getFluidState().isEmpty() && (kind == Kind.LICHEN ? rockHost(support) : naturalHost(support));
    }

    @Override public BlockState updateShape(BlockState state, Direction direction, BlockState adjacent,
                                            LevelAccessor level, BlockPos pos, BlockPos adjacentPos) {
        return direction == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, adjacent, level, pos, adjacentPos);
    }

    public static boolean rockHost(BlockState state) {
        return state.is(NetherTerrainBlocks.OBSIDIAN_SCREE.get()) || state.is(NetherTerrainBlocks.CINDERSTONE.get())
                || state.is(NetherTerrainBlocks.BANDED_CINDERSTONE.get()) || state.is(NetherTerrainBlocks.POROUS_CINDERSTONE.get())
                || state.is(NetherTerrainBlocks.PALE_SOULSTONE.get()) || state.is(NetherTerrainBlocks.SULFUR_CRUST.get())
                || state.is(Blocks.NETHERRACK) || state.is(Blocks.BASALT) || state.is(Blocks.BLACKSTONE)
                || state.is(EmberMasonry.BRECCIA.get()) || state.is(EmberMasonry.CRUST.get());
    }

    public static boolean naturalHost(BlockState state) {
        return rockHost(state) || state.is(NetherTerrainBlocks.ASH_SOIL.get()) || state.is(NetherTerrainBlocks.ASHEN_TURF.get())
                || state.is(NetherTerrainBlocks.PACKED_ASH.get()) || state.is(NetherTerrainBlocks.SOUL_SILT.get());
    }
}
