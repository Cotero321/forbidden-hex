package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.block.entity.AkaishiForbiddenBlockEntities;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 仪式核心（主祭坛）。结构成型后换外形。
 *
 * <p>核心兼作中心基座（docs/ritual-runtime-flow.md v3 §2.1）：
 * 手持物品右键放上 1 件中心物品；空手右键识别仪式并开始，进行中显示进度；
 * 潜行空手右键取回中心物品，进行中取回即主动中止。
 * 核心在仪式进行中被拆除按失败结算，中心物品随之掉落。
 */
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

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, AkaishiForbiddenBlockEntities.RITUAL_CORE.get(), RitualCoreBlockEntity::tick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core)) {
            return InteractionResult.PASS;
        }
        if (core.suspended()) {
            player.displayClientMessage(core.suspensionMessage(), true);
            return InteractionResult.CONSUME;
        }
        RitualRun run = core.run();
        ItemStack held = player.getItemInHand(hand);
        if (state.getValue(RitualProperties.FORMED) && held.is(AkaishiCodexItems.forbiddenCodex.get())) {
            if (run != null) {
                player.displayClientMessage(RitualRuntime.status(run, player), false);
            } else if (core.hasCenter()) {
                player.displayClientMessage(RitualRuntime.preview(server, pos, player), false);
            } else {
                RitualRuntime.showRecipes(player, state.getValue(RitualProperties.CATEGORY));
            }
            return InteractionResult.CONSUME;
        }
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        if (!held.isEmpty()) {
            // 放中心物品
            if (run != null) {
                player.displayClientMessage(RitualRuntime.msg("center_locked"), true);
            } else if (core.hasCenter()) {
                player.displayClientMessage(RitualRuntime.msg("center_occupied"), true);
            } else if (core.putCenter(held) && !player.getAbilities().instabuild) {
                held.shrink(1);
            }
            return InteractionResult.CONSUME;
        }
        if (player.isSecondaryUseActive()) {
            // 取回中心物品；进行中即主动中止
            ItemStack taken = RitualRuntime.withdrawCenter(server, pos, core);
            if (!taken.isEmpty() && !player.getInventory().add(taken)) player.drop(taken, false);
            return InteractionResult.CONSUME;
        }
        if (run != null) {
            player.displayClientMessage(RitualRuntime.status(run, player), true);
            return InteractionResult.CONSUME;
        }
        if (!state.getValue(RitualProperties.FORMED)) {
            player.displayClientMessage(Component.translatable("ritual.forbidden_hex.core.unformed"), true);
            return InteractionResult.CONSUME;
        }
        if (!core.hasCenter()) {
            RitualCategory category = state.getValue(RitualProperties.CATEGORY);
            player.displayClientMessage(Component.translatable("ritual.forbidden_hex.core.formed",
                    Component.translatable("ritual.forbidden_hex.category." + category.id()), core.stabilizerCount(),
                    RitualLayout.STABILIZER_SLOT_COUNT), false);
            player.displayClientMessage(RitualRuntime.msg("no_center"), true);
            return InteractionResult.CONSUME;
        }
        Component refusal = RitualRuntime.begin(server, pos, player, null);
        if (refusal != null) player.displayClientMessage(refusal, true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level instanceof ServerLevel server) {
            if (level.getBlockEntity(pos) instanceof RitualCoreBlockEntity core) {
                RitualRuntime.abort(server, pos, core);
                ItemStack center = core.removeCenter();
                if (!center.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), center);
            }
            RitualStructureTracker.remove(server, pos);
            RitualStructure.release(level, pos);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
