package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;

/** Hoglin use the shared livestock surface checks in upper duskroot woodland only. */
public final class WitheredHoglinSpawns {
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME,
            new ResourceLocation("forbidden_hex", "withered_hoglin_habitat"));

    private WitheredHoglinSpawns() { }

    public static boolean canSpawn(EntityType<WitheredHoglinEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        var level = world.getLevel();
        return NetherSurvivalRules.isUpperHabitat(level.dimension(),
                level.getChunkSource().getGenerator(), pos.getY())
                && world.getBiome(pos).is(HABITAT) && WitheredPigSpawns.isSafeSurface(type, world, pos);
    }
}
