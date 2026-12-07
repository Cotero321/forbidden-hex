package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class AshFarmlandBlock extends FarmBlock {
    AshFarmlandBlock() { super(BlockBehaviour.Properties.copy(Blocks.FARMLAND).randomTicks()); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var soil = defaultBlockState();
        return soil.canSurvive(context.getLevel(), context.getClickedPos())
                ? soil : NetherTerrainBlocks.ASH_SOIL.get().defaultBlockState();
    }

    @SubscribeEvent
    public static void till(BlockEvent.BlockToolModificationEvent event) {
        if (event.getToolAction() != ToolActions.HOE_TILL || event.getContext().getClickedFace() == Direction.DOWN
                || !event.getLevel().isEmptyBlock(event.getPos().above())) return;
        if (event.getState().is(NetherTerrainBlocks.ASHEN_TURF.get()) || event.getState().is(NetherTerrainBlocks.ASH_SOIL.get())) {
            event.setFinalState(UpperFarmContent.FARMLAND.get().defaultBlockState());
        }
    }

    public static boolean hasIrrigation(Level level, BlockPos pos) {
        if (UpperWeather.rainingAt(level, pos.above())) return true;
        for (var neighbor : BlockPos.betweenClosed(pos.offset(-2, 0, -2), pos.offset(2, 0, 2))) {
            if (level.hasChunkAt(neighbor) && UpperFluidContent.isSinkingWater(level.getFluidState(neighbor))) return true;
        }
        return false;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int moisture = state.getValue(MOISTURE);
        int next = hasIrrigation(level, pos) ? MAX_MOISTURE : Math.max(0, moisture - 1);
        if (next != moisture) level.setBlock(pos, state.setValue(MOISTURE, next), UPDATE_CLIENTS);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.canSurvive(level, pos)) {
            level.setBlockAndUpdate(pos, pushEntitiesUp(state, NetherTerrainBlocks.ASH_SOIL.get().defaultBlockState(), level, pos));
        }
    }

    @Override
    public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float distance) {
        if (!level.isClientSide && net.minecraftforge.common.ForgeHooks.onFarmlandTrample(level, pos,
                NetherTerrainBlocks.ASH_SOIL.get().defaultBlockState(), distance, entity)) {
            level.setBlockAndUpdate(pos, pushEntitiesUp(state, NetherTerrainBlocks.ASH_SOIL.get().defaultBlockState(), level, pos));
        }
        entity.causeFallDamage(distance, 1.0F, level.damageSources().fall());
    }
}
