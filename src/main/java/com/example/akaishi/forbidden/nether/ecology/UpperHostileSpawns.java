package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.nether.worldgen.EmberSettlement;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementClock;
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
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;

public final class UpperHostileSpawns {
    private static final TagKey<Biome> HABITAT = habitat("remnant_settlement_habitat");
    private static final TagKey<Biome> TABLES = habitat("obsidian_colossus_habitat");
    private static final TagKey<Biome> WOODS = habitat("warped_fiend_habitat");
    private static final TagKey<Block> FLOOR = TagKey.create(Registries.BLOCK,
            new ResourceLocation("forbidden_hex", "upper_hostile_spawnable_on"));
    private static final int DAY_SPAWN_ONE_IN = 16;
    private static final int NIGHT_SPAWN_ONE_IN = 4;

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
        int odds = UpperSettlementClock.isNight(level) ? NIGHT_SPAWN_ONE_IN : DAY_SPAWN_ONE_IN;
        if (random.nextInt(odds) != 0) return false;
        boolean colossus = type == AkaishiForbiddenEntities.OBSIDIAN_COLOSSUS.get();
        boolean fiend = type == AkaishiForbiddenEntities.WARPED_FIEND.get();
        Vec3 feet = Vec3.atBottomCenterOf(pos);
        // Ember biome JSON already carries both undead. Do not enable the settlement spawn modifier twice.
        boolean nativeUndead = !colossus && !fiend && level.dimension() == EmberGate.EMBER;
        return (nativeUndead || level.getBiome(pos).is(colossus ? TABLES : fiend ? WOODS : HABITAT))
                && level.getBlockState(pos.below()).is(FLOOR)
                && (level.dimension() != EmberGate.EMBER || !EmberSettlement.sheltered(level, pos))
                && GrayManeHunterSpawns.safeStep(level, type, feet)
                && level.noCollision(type.getDimensions().makeBoundingBox(feet))
                && !NetherEcologySites.isNearBuiltArea(level, pos);
    }
}
