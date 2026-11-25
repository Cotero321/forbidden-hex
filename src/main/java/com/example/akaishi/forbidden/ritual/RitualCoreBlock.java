package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 仪式核心（主祭坛）。结构成型后换外形；本层只负责成型状态，仪式运行逻辑后续再接。 */
public final class RitualCoreBlock extends BaseEntityBlock implements RitualStructurePart {
    private static final VoxelShape SHAPE = Shapes.or(Block.box(1, 0, 1, 15, 4, 15),
            Block.box(3, 4, 3, 13, 10, 13), Block.box(2, 10, 2, 14, 12, 14));
    private static final VoxelShape FORMED_SHAPE = Shapes.or(SHAPE, Block.box(2, 12, 2, 4, 16, 4),
            Block.box(12, 12, 2, 14, 16, 4), Block.box(2, 12, 12, 4, 16, 14), Block.box(12, 12, 12, 14, 16, 14));

    public RitualCoreBlock() {
        super(Properties.of().mapColor(MapColor.COLOR_BLACK).strength(4.0F).sound(SoundType.DEEPSLATE)
                .requiresCorrectToolForDrops().noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(RitualProperties.FORMED, false)
                .setValue(RitualProperties.CATEGORY, RitualCategory.NETHER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RitualProperties.FORMED, RitualProperties.CATEGORY);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(RitualProperties.FORMED) ? FORMED_SHAPE : SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RitualCoreBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core)) return InteractionResult.PASS;
        if (state.getValue(RitualProperties.FORMED)) {
            RitualCategory category = state.getValue(RitualProperties.CATEGORY);
            player.displayClientMessage(Component.translatable("ritual.forbidden_hex.core.formed",
                    Component.translatable("ritual.forbidden_hex.category." + category.id()), core.stabilizerCount(),
                    RitualLayout.STABILIZER_SLOT_COUNT), true);
        } else {
            player.displayClientMessage(Component.translatable("ritual.forbidden_hex.core.unformed"), true);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level instanceof ServerLevel server) {
            RitualStructureTracker.remove(server, pos);
            RitualStructure.release(level, pos);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
