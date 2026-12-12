package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.ember.EmberGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class CinderFeatherCrowSpawns {
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME, id("cinder_feather_crow_habitat"));
    public static final TagKey<Block> PERCHES = TagKey.create(Registries.BLOCK, id("cinder_feather_crow_perches"));
    private static final TagKey<Block> SPAWN_SURFACES = TagKey.create(Registries.BLOCK, id("cinder_feather_crow_spawnable_on"));
    public static final int LOCAL_LIMIT = 3;

    private CinderFeatherCrowSpawns() { }

    public static boolean canSpawn(EntityType<CinderFeatherCrowEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos feet, RandomSource random) {
        if (!(world instanceof ServerLevel level) || reason != MobSpawnType.NATURAL) return false;
        if (type == AkaishiForbiddenEntities.GRAY_CROW.get()) {
            if (level.dimension() != EmberGate.EMBER || !inHabitat(level, feet) || !remains(level, feet)
                    || !safePerch(level, type, feet)) return false;
            return level.getEntitiesOfClass(CinderFeatherCrowEntity.class,
                    new AABB(feet).inflate(20, 12, 20), CinderFeatherCrowEntity::isAlive).size() < LOCAL_LIMIT;
        }
        return inHabitat(level, feet) && level.getBlockState(feet.below()).is(SPAWN_SURFACES) && safePerch(level, type, feet)
                && level.getEntitiesOfClass(CinderFeatherCrowEntity.class,
                        new AABB(feet).inflate(20, 12, 20), CinderFeatherCrowEntity::isAlive).size() < LOCAL_LIMIT;
    }

    public static boolean inHabitat(ServerLevel level, BlockPos feet) {
        return !level.isOutsideBuildHeight(feet) && level.hasChunkAt(feet)
                && NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), feet.getY())
                && level.getBiome(feet).is(HABITAT);
    }

    static boolean remains(ServerLevel level, BlockPos feet) {
        if (!level.hasChunkAt(feet)) return false;
        var floor = level.getBlockState(feet.below());
        return floor.is(Blocks.BONE_BLOCK) || floor.is(NetherTerrainBlocks.FOSSIL_CINDERSTONE.get());
    }

    static boolean preferredPerch(ServerLevel level, BlockPos feet) {
        return level.hasChunkAt(feet) && level.getBlockState(feet.below()).is(PERCHES);
    }

    static boolean safePerch(ServerLevel level, EntityType<?> type, BlockPos feet) {
        if (!inHabitat(level, feet) || !level.getWorldBorder().isWithinBounds(feet)
                || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                || !clearFlightCell(level, type, Vec3.atBottomCenterOf(feet))) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = feet.relative(side);
            if (!level.hasChunkAt(neighbor) || hazardous(level.getBlockState(neighbor))
                    || hazardous(level.getBlockState(neighbor.below()))) return false;
        }
        return true;
    }

    static boolean clearFlightCell(ServerLevel level, EntityType<?> type, Vec3 feet) {
        AABB box = type.getDimensions().makeBoundingBox(feet);
        WorldBorder border = level.getWorldBorder();
        int floor = level.dimension() == EmberGate.EMBER ? level.getMinBuildHeight() : 128;
        if (box.minY < floor || box.maxY >= level.getMaxBuildHeight() || !border.isWithinBounds(box)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.03, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (!level.hasChunkAt(pos) || hazardous(level.getBlockState(pos))) return false;
        }
        return !level.getBlockCollisions(null, box).iterator().hasNext();
    }

    private static boolean hazardous(BlockState state) {
        return !state.getFluidState().isEmpty() || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.CACTUS);
    }

    private static ResourceLocation id(String path) { return new ResourceLocation("forbidden_hex", path); }
}
