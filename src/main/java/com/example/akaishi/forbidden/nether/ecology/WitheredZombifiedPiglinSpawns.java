package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;

/** Natural MONSTER spawns only: upper badlands and woodland edges, single and gated before local checks. */
public final class WitheredZombifiedPiglinSpawns {
    public static final int RARITY_GATE = 16;
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME,
            new ResourceLocation("forbidden_hex", "withered_zombified_piglin_habitat"));
    private static final TagKey<Biome> WOODLAND = TagKey.create(Registries.BIOME,
            new ResourceLocation("forbidden_hex", "withered_zombified_piglin_woodland"));
    public static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK,
            new ResourceLocation("forbidden_hex", "withered_zombified_piglin_spawnable_on"));

    private WitheredZombifiedPiglinSpawns() { }

    public static boolean canSpawn(EntityType<WitheredZombifiedPiglinEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (reason != MobSpawnType.NATURAL || !(world instanceof ServerLevel level)
                || level.getDifficulty() == Difficulty.PEACEFUL || !isHabitat(level, pos)
                || random.nextInt(RARITY_GATE) != 0) return false;
        return isOpenSurface(type, level, pos) && isWoodlandEdge(level, pos)
                && !WitheredZoglinSpawns.isNearBuiltArea(level, pos);
    }

    private static boolean isWoodlandEdge(ServerLevel level, BlockPos pos) {
        if (!level.getBiome(pos).is(WOODLAND)) return true;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            var neighbor = pos.relative(direction, 8);
            if (level.hasChunkAt(neighbor) && !level.getBiome(neighbor).is(WOODLAND)) return true;
        }
        return false;
    }

    static boolean isHabitat(ServerLevel level, BlockPos pos) {
        return NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), pos.getY())
                && level.hasChunkAt(pos) && level.getBiome(pos).is(HABITAT);
    }

    private static boolean isOpenSurface(EntityType<?> type, ServerLevel level, BlockPos pos) {
        var box = type.getDimensions().makeBoundingBox(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        if (level.isOutsideBuildHeight(pos.below()) || level.isOutsideBuildHeight(pos.above(2))
                || !level.getWorldBorder().isWithinBounds(box)) return false;
        BlockPos floor = pos.below();
        if (!level.hasChunkAt(floor)) return false;
        var state = level.getBlockState(floor);
        if (!state.is(GROUND) || !state.isFaceSturdy(level, floor, Direction.UP)
                || level.getBlockState(pos).is(BlockTags.FIRE)) return false;
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) == pos.getY()
                && !level.containsAnyLiquid(box) && level.noCollision(box);
    }

}
