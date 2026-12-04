package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.AkaishiMod;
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

public final class ObsidianAmbushLizardSpawns {
    private static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME,
            new ResourceLocation(AkaishiMod.MOD_ID, "obsidian_ambush_lizard_habitat"));
    private static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK,
            new ResourceLocation(AkaishiMod.MOD_ID, "obsidian_ambush_lizard_spawnable_on"));

    private ObsidianAmbushLizardSpawns() {
    }

    public static boolean canSpawn(EntityType<ObsidianAmbushLizardEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (!(world instanceof ServerLevel level) || reason != MobSpawnType.NATURAL || !inHabitat(level, pos)
                || !WitheredPigSpawns.isSafeSurface(type, level, pos, GROUND)
                || NetherEcologySites.isNearBuiltArea(level, pos)) return false;
        return level.getEntitiesOfClass(ObsidianAmbushLizardEntity.class, new AABB(pos).inflate(96, 12, 96),
                lizard -> lizard.isAlive() && lizard.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5) <= 96 * 96).isEmpty();
    }

    static boolean inHabitat(ServerLevel level, BlockPos pos) {
        return GrayManeHunterSpawns.upper(level, pos) && level.getBiome(pos).is(HABITAT);
    }
}
