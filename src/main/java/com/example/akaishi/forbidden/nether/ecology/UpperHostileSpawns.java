package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementClock;
import com.example.akaishi.forbidden.nether.survival.UpperWeather;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;

public final class UpperHostileSpawns {
    private static final TagKey<Biome> HABITAT = habitat("remnant_settlement_habitat");
    private static final TagKey<Biome> TABLES = habitat("obsidian_colossus_habitat");
    private static final TagKey<Biome> WOODS = habitat("warped_fiend_habitat");
    private static final TagKey<Block> FLOOR = TagKey.create(Registries.BLOCK,
            new ResourceLocation("forbidden_hex", "upper_hostile_spawnable_on"));
    private static final int RADIUS = 64;

    private UpperHostileSpawns() {}

    private static TagKey<Biome> habitat(String name) {
        return TagKey.create(Registries.BIOME, new ResourceLocation("forbidden_hex", name));
    }

    public static void register(SpawnPlacementRegisterEvent event) {
        for (var supplier : java.util.List.of(AkaishiForbiddenEntities.REMNANT_WALKER,
                AkaishiForbiddenEntities.REMNANT_SKELETON, AkaishiForbiddenEntities.OBSIDIAN_COLOSSUS,
                AkaishiForbiddenEntities.WARPED_FIEND, AkaishiForbiddenEntities.INCINERATION_THRALL)) {
            event.register(supplier.get(), SpawnPlacements.Type.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    UpperHostileSpawns::canSpawn, SpawnPlacementRegisterEvent.Operation.REPLACE);
        }
    }

    public static boolean canSpawn(EntityType<UpperHostileEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (reason != MobSpawnType.NATURAL) return reason == MobSpawnType.SPAWNER;
        if (!(world instanceof ServerLevel level) || !GrayManeHunterSpawns.upper(level, pos)
                || level.getDifficulty() == Difficulty.PEACEFUL || type == AkaishiForbiddenEntities.INCINERATION_THRALL.get()
                || level.getBrightness(LightLayer.BLOCK, pos) > 3) return false;
        if (!UpperSettlementClock.isNight(level) && (UpperWeather.exposed(level, pos) || random.nextInt(5) != 0)) return false;
        boolean colossus = type == AkaishiForbiddenEntities.OBSIDIAN_COLOSSUS.get();
        boolean fiend = type == AkaishiForbiddenEntities.WARPED_FIEND.get();
        if (!level.getBiome(pos).is(colossus ? TABLES : fiend ? WOODS : HABITAT)
                || !level.getBlockState(pos.below()).is(FLOOR)
                || !GrayManeHunterSpawns.safeStep(level, type, Vec3.atBottomCenterOf(pos))
                || !level.noCollision(type.getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(pos)))
                || NetherEcologySites.isNearBuiltArea(level, pos)) return false;
        return roomFor(level, pos, colossus || fiend ? type : null);
    }

    static boolean roomFor(ServerLevel level, BlockPos pos, EntityType<?> unique) {
        var center = Vec3.atCenterOf(pos);
        var nearby = level.getEntitiesOfClass(UpperHostileEntity.class, new AABB(pos).inflate(RADIUS), mob ->
                mob.isAlive() && mob.getY() >= 128 && mob.distanceToSqr(center) <= RADIUS * RADIUS);
        // A ruin has one companion slot independent of roaming monsters that may walk into it.
        if (unique == AkaishiForbiddenEntities.INCINERATION_THRALL.get()) {
            return nearby.stream().noneMatch(IncinerationThrallEntity.class::isInstance);
        }
        if (nearby.size() >= 3 || nearby.stream().filter(mob -> !(mob instanceof IncinerationThrallEntity)).count() >= 2) return false;
        return unique == null || nearby.stream().noneMatch(mob -> mob.getType() == unique);
    }
}
