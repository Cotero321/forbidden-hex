package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.AABB;

public final class AshBeetleSpawns {
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME, id("ash_beetle_habitat"));
    public static final TagKey<Block> GROUND = blockTag("ash_beetle_spawnable_on");
    public static final TagKey<Block> FOOD = blockTag("ash_beetle_food");
    public static final TagKey<Block> SHELTER = blockTag("ash_beetle_shelter");
    public static final int LOCAL_LIMIT = 4;

    private AshBeetleSpawns() { }
    private static ResourceLocation id(String name) { return new ResourceLocation("forbidden_hex", name); }
    private static TagKey<Block> blockTag(String name) { return TagKey.create(Registries.BLOCK, id(name)); }

    public static boolean canSpawn(EntityType<AshBeetleEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (!(world instanceof ServerLevel level) || reason == MobSpawnType.CHUNK_GENERATION) return false;
        if (!NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), pos.getY())
                || !level.getBiome(pos).is(HABITAT) || !WitheredPigSpawns.isSafeSurface(type, level, pos, GROUND)) return false;
        if (!nearShelter(level, pos)) return false;
        return level.getEntitiesOfClass(AshBeetleEntity.class, new AABB(pos).inflate(20, 6, 20), AshBeetleEntity::isAlive).size() < LOCAL_LIMIT;
    }
    private static boolean nearShelter(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos.below()).is(SHELTER)) return true;
        for (BlockPos point : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(2, 0, 2))) {
            if (level.hasChunkAt(point) && level.getBlockState(point).is(SHELTER)) return true;
        }
        return false;
    }
}