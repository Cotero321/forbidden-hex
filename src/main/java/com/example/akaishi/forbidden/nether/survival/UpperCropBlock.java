package com.example.akaishi.forbidden.nether.survival;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;

public class UpperCropBlock extends CropBlock {
    private final UpperFarmContent.CropKind kind;

    UpperCropBlock(UpperFarmContent.CropKind kind) {
        super(BlockBehaviour.Properties.copy(Blocks.WHEAT).lightLevel(state ->
                kind == UpperFarmContent.CropKind.FRUIT && state.getValue(AGE) == MAX_AGE ? 4 : 0));
        this.kind = kind;
    }

    @Override protected ItemLike getBaseSeedId() { return kind.seed(); }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).is(UpperFarmContent.FARMLAND.get());
    }

    private boolean moist(LevelReader level, BlockPos pos) {
        var soil = level.getBlockState(pos.below());
        return soil.is(UpperFarmContent.FARMLAND.get()) && soil.getValue(FarmBlock.MOISTURE) > 0;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int age = getAge(state);
        if (age < getMaxAge() && moist(level, pos)
                && ForgeHooks.onCropsGrowPre(level, pos, state, random.nextInt(3) == 0)) {
            level.setBlock(pos, state.setValue(getAgeProperty(), age + 1), UPDATE_CLIENTS);
            ForgeHooks.onCropsGrowPost(level, pos, state);
        }
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, boolean client) {
        return moist(level, pos) && super.isValidBonemealTarget(level, pos, state, client);
    }
}
