package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.AkaishiMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

final class AshWheatBlock extends UpperCropBlock {
    private static final BooleanProperty LEANING = BooleanProperty.create("leaning");

    AshWheatBlock() {
        super(UpperFarmContent.CropKind.WHEAT);
        registerDefaultState(defaultBlockState().setValue(LEANING, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LEANING);
    }

    @Override public boolean isRandomlyTicking(BlockState state) { return true; }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        super.randomTick(state, level, pos, random);
        gust(level, pos, level.getBlockState(pos));
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        standUpright(state, level, pos);
    }

    private static boolean hasEars(BlockState state) {
        return state.getBlock() instanceof Wild || state.getBlock() instanceof AshWheatBlock && state.getValue(AGE) >= 4;
    }

    private static boolean inOpenMeadow(ServerLevel level, BlockPos pos) {
        return UpperWeather.exposed(level, pos) && level.getBiome(pos).unwrapKey().map(key -> {
            var id = key.location();
            return id.getNamespace().equals(AkaishiMod.MOD_ID) && id.getPath().startsWith("nether/")
                    && id.getPath().endsWith("/ashen_meadow");
        }).orElse(false);
    }

    private static void gust(ServerLevel level, BlockPos origin, BlockState state) {
        if (!hasEars(state)) return;
        if (state.getValue(LEANING)) {
            // Covers imported structures or manually restored states without an associated scheduled tick.
            level.scheduleTick(origin, state.getBlock(), 30);
            return;
        }
        if (!UpperWeather.windy(level) || !inOpenMeadow(level, origin)) return;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos pos = origin.offset(dx, 0, dz);
                if (!level.hasChunkAt(pos)) continue;
                BlockState stalk = level.getBlockState(pos);
                if (hasEars(stalk) && !stalk.getValue(LEANING) && inOpenMeadow(level, pos)) {
                    level.setBlock(pos, stalk.setValue(LEANING, true), UPDATE_CLIENTS);
                    level.scheduleTick(pos, stalk.getBlock(), 30 + (dx + 2) * 2);
                }
            }
        }
    }

    private static void standUpright(BlockState state, ServerLevel level, BlockPos pos) {
        if (state.getValue(LEANING)) level.setBlock(pos, state.setValue(LEANING, false), UPDATE_CLIENTS);
    }

    static final class Wild extends WildUpperCropBlock {
        Wild() {
            super(UpperFarmContent.CropKind.WHEAT);
            registerDefaultState(defaultBlockState().setValue(LEANING, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(LEANING);
        }

        @Override public boolean isRandomlyTicking(BlockState state) { return true; }

        @Override
        public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            gust(level, pos, state);
        }

        @Override
        public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            standUpright(state, level, pos);
        }
    }
}
