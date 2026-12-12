package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.ember.EmberGate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Bounded placement checks shared by chunk-generation and later natural spawning. */
public final class WitheredPigSpawns {
    private static final ResourceKey<Biome> ASH_CAVES = ResourceKey.create(Registries.BIOME,
            new ResourceLocation("forbidden_hex", "ember/ash_caves"));
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME,
            new ResourceLocation("forbidden_hex", "withered_pig_habitat"));
    public static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK,
            new ResourceLocation("forbidden_hex", "withered_pig_spawnable_on"));

    private WitheredPigSpawns() { }

    public static boolean canSpawn(EntityType<WitheredPigEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        var level = world.getLevel();
        return NetherSurvivalRules.isUpperHabitat(level.dimension(),
                level.getChunkSource().getGenerator(), pos.getY())
                && world.getBiome(pos).is(HABITAT) && isSafeSurface(type, world, pos);
    }

    public static boolean isSafeSurface(EntityType<?> type, LevelReader world, BlockPos pos) {
        return isSafeSurface(type, world, pos, GROUND);
    }

    static boolean isSafeSurface(EntityType<?> type, LevelReader world, BlockPos pos, TagKey<Block> ground) {
        return safeFloor(type, world, pos, ground, true);
    }

    static boolean isSafeBurrow(EntityType<?> type, ServerLevel world, BlockPos pos, TagKey<Block> ground) {
        boolean cave = world.dimension() == EmberGate.EMBER && world.getBiome(pos).is(ASH_CAVES);
        return safeFloor(type, world, pos, ground, !cave);
    }

    private static boolean safeFloor(EntityType<?> type, LevelReader world, BlockPos pos,
                                     TagKey<Block> ground, boolean surfaceOnly) {
        if (world.isOutsideBuildHeight(pos) || world.isOutsideBuildHeight(pos.above())) return false;
        // Never cause a new chunk load while examining the immediate surroundings.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (!world.hasChunk((pos.getX() + x) >> 4, (pos.getZ() + z) >> 4)) return false;
        }
        BlockState floor = world.getBlockState(pos.below());
        if (!floor.is(ground) || !floor.isFaceSturdy(world, pos.below(), Direction.UP)
                || surfaceOnly && world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) != pos.getY())
            return false;
        var box = type.getDimensions().makeBoundingBox(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        if (world.containsAnyLiquid(box) || world.getBlockCollisions(null, box).iterator().hasNext()) return false;
        // 27 cells only, including the adjacent floor; no distant scans or per-tick work.
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            BlockPos nearby = pos.offset(x, y, z);
            BlockState state = world.getBlockState(nearby);
            if (!state.getFluidState().isEmpty() || state.is(Blocks.MAGMA_BLOCK)
                    || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                    || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)) return false;
        }
        return true;
    }
}
