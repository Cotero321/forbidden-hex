package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 稳固物：每种一个独立方块，各有自己的剪影。底部统一带一块刻纹底板，底板之上按种类设计。 */
public final class RitualStabilizerBlock extends Block implements RitualStructurePart {
    private final RitualStabilizerKind kind;
    private final VoxelShape shape;

    public RitualStabilizerBlock(RitualStabilizerKind kind) {
        super(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.5F).sound(SoundType.DEEPSLATE)
                .requiresCorrectToolForDrops().noOcclusion());
        this.kind = kind;
        int[] body = kind.body();
        this.shape = Shapes.or(Block.box(2, 0, 2, 14, 2, 14), Block.box(body[0], body[1], body[2], body[3], body[4], body[5]));
        registerDefaultState(stateDefinition.any().setValue(RitualProperties.FORMED, false));
    }

    public RitualStabilizerKind kind() {
        return kind;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RitualProperties.FORMED);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }
}
