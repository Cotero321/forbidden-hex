package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.ember.EmberConstruction;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.scrub.NetherScrub;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class EmberMothSpawns {
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME, id("ember_moth_habitat"));
    public static final TagKey<Block> FLOWERS = TagKey.create(Registries.BLOCK, id("ember_moth_flowers"));
    public static final TagKey<Block> WARM_LIGHTS = TagKey.create(Registries.BLOCK, id("ember_moth_warm_lights"));
    private static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, id("ember_moth_spawnable_on"));
    public static final int LOCAL_LIMIT = 4;

    private EmberMothSpawns() { }

    public static boolean visitStarFlower(ServerLevel level, BlockPos flower) {
        if (!level.hasChunkAt(flower) || !level.getBlockState(flower).is(NetherScrub.ASH_STAR_FLOWER.get())
                || !level.getEntitiesOfClass(EmberMothEntity.class, new AABB(flower).inflate(32, 12, 32),
                        moth -> moth.isAlive() && moth.isStarMoth()).isEmpty()) return false;
        var type = AkaishiForbiddenEntities.EMBER_MOTH.get();
        int first = level.random.nextInt(4);
        for (int i = 0; i < 4; i++) {
            var feet = flower.relative(Direction.from2DDataValue((first + i) % 4));
            if (!level.hasChunkAt(feet) || !level.getWorldBorder().isWithinBounds(feet)
                    || level.hasNearbyAlivePlayer(feet.getX()+.5, feet.getY(), feet.getZ()+.5, 4)
                    || EmberConstruction.nearby(level, feet)
                    || !canSpawn(type, level, MobSpawnType.EVENT, feet, level.random)) continue;
            var moth = type.create(level);
            if (moth == null) return false;
            moth.moveTo(feet, level.random.nextFloat() * 360, 0);
            if (!level.noCollision(moth) || !level.getEntities(null, moth.getBoundingBox()).isEmpty()) continue;
            moth.markStarMoth();
            return level.addFreshEntity(moth);
        }
        return false;
    }

    public static boolean canSpawn(EntityType<EmberMothEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (!(world instanceof ServerLevel level) || reason == MobSpawnType.CHUNK_GENERATION) return false;
        if (!NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), pos.getY())
                || !level.getBiome(pos).is(HABITAT)
                || !WitheredPigSpawns.isSafeSurface(type, level, pos, GROUND)) return false;
        if (!hasInterest(level, pos)) return false;
        return level.getEntitiesOfClass(EmberMothEntity.class, new AABB(pos).inflate(20, 8, 20), EmberMothEntity::isAlive)
                .size() < LOCAL_LIMIT;
    }

    private static boolean hasInterest(Level level, BlockPos origin) {
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-2, -1, -2), origin.offset(2, 2, 2))) {
            if (level.hasChunkAt(pos) && interest(level.getBlockState(pos)) > 0) return true;
        }
        return false;
    }

    static int interest(BlockState state) {
        if (state.is(FLOWERS)) return 2;
        return state.is(WARM_LIGHTS) && state.getLightEmission() > 0 ? 1 : 0;
    }

    static boolean safePerch(EmberMothEntity moth, BlockPos pos) {
        Level level = moth.level();
        if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)) return false;
        if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                || !clearFlightCell(moth, Vec3.atBottomCenterOf(pos))) return false;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos adjacent = pos.relative(direction);
            if (!level.hasChunkAt(adjacent) || hazardous(level.getBlockState(adjacent))
                    || hazardous(level.getBlockState(adjacent.below()))) return false;
        }
        return true;
    }

    static boolean clearFlightCell(EmberMothEntity moth, Vec3 feet) {
        Level level = moth.level();
        AABB box = moth.getType().getDimensions().makeBoundingBox(feet);
        if (level.isOutsideBuildHeight(BlockPos.containing(feet))) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.03, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (!level.hasChunkAt(pos) || hazardous(level.getBlockState(pos))) return false;
        }
        return !level.getBlockCollisions(moth, box).iterator().hasNext();
    }

    private static boolean hazardous(BlockState state) {
        return !state.getFluidState().isEmpty() || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.CACTUS);
    }

    private static ResourceLocation id(String path) { return new ResourceLocation("forbidden_hex", path); }
}
