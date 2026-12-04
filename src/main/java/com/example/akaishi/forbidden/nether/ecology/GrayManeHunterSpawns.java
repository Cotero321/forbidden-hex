package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GrayManeHunterSpawns {
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME, id("gray_mane_hunter_habitat"));
    private static final TagKey<Biome> MEADOW = TagKey.create(Registries.BIOME, id("gray_mane_hunter_meadow"));
    private static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, id("gray_mane_hunter_spawnable_on"));
    public static final int LOCAL_LIMIT = 3;
    private static final int[] EDGE_OFFSETS = {-24, 0, 24};

    private GrayManeHunterSpawns() { }

    public static boolean canSpawn(EntityType<GrayManeHunterEntity> type, ServerLevelAccessor world,
                                  MobSpawnType reason, BlockPos feet, RandomSource random) {
        if (!(world instanceof ServerLevel level) || reason != MobSpawnType.NATURAL
                || !inHabitat(level, feet) || !isForestEdge(level, feet)
                || !level.getBlockState(feet.below()).is(GROUND) || !safeStep(level, type, Vec3.atBottomCenterOf(feet))
                || !level.noCollision(type.getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(feet)))
                || NetherEcologySites.isNearBuiltArea(level, feet)) return false;
        return level.getEntitiesOfClass(GrayManeHunterEntity.class, new AABB(feet).inflate(80, 16, 80),
                hunter -> hunter.isAlive() && hunter.distanceToSqr(Vec3.atBottomCenterOf(feet)) <= 80 * 80).size() < LOCAL_LIMIT;
    }

    private static boolean isForestEdge(ServerLevel level, BlockPos feet) {
        boolean meadow = level.getBiome(feet).is(MEADOW);
        for (int dx : EDGE_OFFSETS) for (int dz : EDGE_OFFSETS) {
            if (dx == 0 && dz == 0) continue;
            BlockPos other = feet.offset(dx, 0, dz);
            if (level.hasChunkAt(other)) {
                var biome = level.getBiome(other);
                if (biome.is(HABITAT) && biome.is(MEADOW) != meadow) return true;
            }
        }
        return false;
    }

    static boolean upper(ServerLevel level, BlockPos feet) {
        return !level.isOutsideBuildHeight(feet) && level.hasChunkAt(feet)
                && NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), feet.getY());
    }

    static boolean inHabitat(ServerLevel level, BlockPos feet) {
        return upper(level, feet) && level.getBiome(feet).is(HABITAT);
    }

    /** Validate support and hazards under the real footprint. Pathfinding handles solid side collisions. */
    static boolean safeStep(ServerLevel level, EntityType<?> type, Vec3 feet) {
        BlockPos center = BlockPos.containing(feet);
        AABB box = type.getDimensions().makeBoundingBox(feet).deflate(0.025);
        if (!upper(level, center) || box.maxY >= level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(box)) return false;
        BlockPos min = BlockPos.containing(box.minX, Math.floor(feet.y) - 1, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        // A step can be partially supported. Require support under its center and reject danger under any edge.
        if (!level.getBlockState(center.below()).isFaceSturdy(level, center.below(), Direction.UP)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!level.hasChunkAt(pos) || hazardous(level.getBlockState(pos))) return false;
        }
        return true;
    }

    private static boolean hazardous(BlockState block) {
        return !block.getFluidState().isEmpty() || block.is(BlockTags.FIRE) || block.is(Blocks.MAGMA_BLOCK)
                || block.is(Blocks.CAMPFIRE) || block.is(Blocks.SOUL_CAMPFIRE) || block.is(Blocks.CACTUS)
                || block.is(Blocks.POWDER_SNOW);
    }

    private static ResourceLocation id(String path) { return new ResourceLocation("forbidden_hex", path); }
}
