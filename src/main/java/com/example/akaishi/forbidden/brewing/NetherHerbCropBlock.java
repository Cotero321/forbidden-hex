package com.example.akaishi.forbidden.brewing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Supplier;

/** Only the four existing Nether herbs gain a new substrate path. Farmland retains vanilla/Forge behavior. */
public final class NetherHerbCropBlock extends CropBlock {
    private final TagKey<Block> substrate;
    private final Supplier<ItemLike> seed;

    public NetherHerbCropBlock(Properties properties, String herb, Supplier<ItemLike> seed) {
        super(properties);
        substrate = TagKey.create(Registries.BLOCK, new ResourceLocation("forbidden_hex", "nether_herbs/" + herb));
        this.seed = seed;
    }

    private boolean netherBed(LevelReader level, BlockPos pos) {
        return level.dimensionType().ultraWarm() && level.getBlockState(pos.below()).is(substrate);
    }

    @Override public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return netherBed(level, pos) ? level.getFluidState(pos).isEmpty() : super.canSurvive(state, level, pos);
    }

    @Override public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!netherBed(level, pos)) {
            super.randomTick(state, level, pos, random);
            if (!isMaxAge(state)) com.example.akaishi.forbidden.forge.CodexExperienceNotes.plantMatured(level, pos);
            return;
        }
        if (!level.isAreaLoaded(pos, 1) || isMaxAge(state)) return;
        // Same crop-growth hooks as Forge CropBlock, with a water/light-independent, bounded growth chance.
        if (net.minecraftforge.common.ForgeHooks.onCropsGrowPre(level, pos, state, random.nextInt(8) == 0)) {
            level.setBlock(pos, getStateForAge(getAge(state) + 1), 2);
            net.minecraftforge.common.ForgeHooks.onCropsGrowPost(level, pos, state);
            com.example.akaishi.forbidden.forge.CodexExperienceNotes.plantMatured(level, pos);
        }
    }

    @Override protected ItemLike getBaseSeedId() { return seed.get(); }

    @Override public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
        super.performBonemeal(level, random, pos, state);
        if (!isMaxAge(state)) com.example.akaishi.forbidden.forge.CodexExperienceNotes.plantMatured(level, pos);
    }
}
