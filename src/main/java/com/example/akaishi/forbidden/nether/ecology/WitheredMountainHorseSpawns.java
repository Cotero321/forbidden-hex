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
import net.minecraft.world.level.block.Block;

/** Upper meadow and woodland mount; shares bounded natural surface checks. */
public final class WitheredMountainHorseSpawns {
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME,
            new ResourceLocation("forbidden_hex", "withered_mountain_horse_habitat"));
    public static final TagKey<Block> GROUND = WitheredPigSpawns.GROUND;

    private WitheredMountainHorseSpawns() { }

    public static boolean canSpawn(EntityType<WitheredMountainHorseEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        var level = world.getLevel();
        return NetherSurvivalRules.isUpperHabitat(level.dimension(),
                level.getChunkSource().getGenerator(), pos.getY())
                && world.getBiome(pos).is(HABITAT) && WitheredPigSpawns.isSafeSurface(type, world, pos);
    }
}
