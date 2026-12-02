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

public final class GraytailRockRatSpawns {
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME, new ResourceLocation("forbidden_hex", "graytail_rock_rat_habitat"));
    public static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, new ResourceLocation("forbidden_hex", "graytail_rock_rat_spawnable_on"));
    public static final int LOCAL_LIMIT = 6;

    private GraytailRockRatSpawns() {}

    public static boolean canSpawn(EntityType<GraytailRockRatEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        var level = world.getLevel();
        if (!NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), pos.getY())
                || !world.getBiome(pos).is(HABITAT) || !WitheredPigSpawns.isSafeSurface(type, world, pos, GROUND)) return false;
        // WorldGenRegion can run on a generation worker and has no safe live entity index.
        // Seed each new terrain patch only through the server-thread natural spawning pool.
        return world instanceof ServerLevel live && reason != MobSpawnType.CHUNK_GENERATION
                && live.getEntitiesOfClass(GraytailRockRatEntity.class, new AABB(pos).inflate(24, 8, 24), e -> e.isAlive()).size() < LOCAL_LIMIT;
    }
}