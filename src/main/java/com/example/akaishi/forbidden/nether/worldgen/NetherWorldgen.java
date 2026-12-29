package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.mojang.serialization.Codec;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

/** Ember dimension worldgen registrations and save-safe retained structure types. */
public final class NetherWorldgen {
    public static RegistrySupplier<StructurePieceType> SETTLEMENT_PIECE;
    public static RegistrySupplier<StructureType<PalacePartitionStructure>> PALACE_STRUCTURE;
    public static RegistrySupplier<StructurePieceType> PALACE_PIECE;
    public static RegistrySupplier<StructureType<T1PassageStructure>> T1_STRUCTURE;
    public static RegistrySupplier<StructurePieceType> T1_PIECE;
    public static RegistrySupplier<StructureType<IncinerationRuinStructure>> INCINERATION_RUIN;
    public static RegistrySupplier<StructurePieceType> INCINERATION_PIECE;
    public static RegistrySupplier<StructurePlacementType<PerChunkLandmarkPlacement>> PER_CHUNK_LANDMARK;

    private NetherWorldgen() { }

    public static void register() {
        Registrar<Codec<? extends DensityFunction>> densities = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID)
                .get(Registries.DENSITY_FUNCTION_TYPE);
        densities.register(id("ember_terrain"), () -> EmberTerrainDensity.CODEC.codec());

        Registrar<Codec<? extends SurfaceRules.RuleSource>> materials =
                RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.MATERIAL_RULE);
        materials.register(id("ember_strata"), () -> EmberStrataRule.CODEC.codec());

        Registrar<StructureType<?>> structures = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.STRUCTURE_TYPE);
        T1_STRUCTURE = structures.register(id("t1_passage_g09"), () -> () -> T1PassageStructure.CODEC);
        PALACE_STRUCTURE = structures.register(id("palace_partition_g10"), () -> () -> PalacePartitionStructure.CODEC);
        INCINERATION_RUIN = structures.register(id("incineration_ruin"), () -> () -> IncinerationRuinStructure.CODEC);

        Registrar<StructurePieceType> pieces = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.STRUCTURE_PIECE);
        SETTLEMENT_PIECE = pieces.register(id("nether_settlement_g14"), () -> NetherSettlementPiece::new);
        T1_PIECE = pieces.register(id("t1_passage_g09"), () -> T1PassagePiece::new);
        INCINERATION_PIECE = pieces.register(id("incineration_ruin"), () -> IncinerationRuinPiece::new);
        PALACE_PIECE = pieces.register(id("palace_partition_g10"), () -> PalacePartitionPiece::new);

        Registrar<StructurePlacementType<?>> placements = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.STRUCTURE_PLACEMENT);
        PER_CHUNK_LANDMARK = placements.register(id("per_chunk_landmark"), () -> () -> PerChunkLandmarkPlacement.CODEC);

        Registrar<Feature<?>> features = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.FEATURE);
        features.register(id("sinking_spring"), SinkingSpringFeature::new);
        features.register(id("ember_ecology"), EmberEcology::new);
        features.register(id("ember_ruins"), EmberRuins::new);
        features.register(id("upper_wild_site"), UpperWildSiteFeature::new);
    }

    /** Only unwrap known adapters (e.g. Blueprint) for Ember compute extraction; callers still sample the live wrapper. */
    public static BiomeSource originalBiomeSource(BiomeSource source) {
        for (int depth = 0; depth < 8 && source instanceof DelegatingBiomeSource wrapper; depth++) {
            BiomeSource original = wrapper.forbiddenHex$originalSource();
            if (original == null || original == source) break;
            source = original;
        }
        return source;
    }

    /** Clears all seed-derived Ember worldgen site caches on server stop. */
    public static void clearEmberSiteCaches() {
        EmberBasins.clearSiteCache();
        EmberLandmarks.clearSiteCache();
        EmberSettlement.clearSiteCache();
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiForbiddenMod.MOD_ID, path);
    }
}
