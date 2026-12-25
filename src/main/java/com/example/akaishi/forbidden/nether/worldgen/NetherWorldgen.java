package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.mojang.serialization.Codec;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.DensityFunction;

/** Registration only: never replaces the generator of an existing dimension or world. */
public final class NetherWorldgen {
    public static final ResourceKey<NoiseGeneratorSettings> P0_SETTINGS = ResourceKey.create(
            Registries.NOISE_SETTINGS, id("dual_layer_nether_p0"));
    public static final ResourceKey<NoiseGeneratorSettings> G05_SETTINGS = ResourceKey.create(
            Registries.NOISE_SETTINGS, id("dual_layer_nether_g05_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> G06_SETTINGS = ResourceKey.create(
            Registries.NOISE_SETTINGS, id("dual_layer_nether_g06_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> G08_SETTINGS = ResourceKey.create(
            Registries.NOISE_SETTINGS, id("dual_layer_nether_g08_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> G09_SETTINGS = ResourceKey.create(
            Registries.NOISE_SETTINGS, id("dual_layer_nether_g09_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> G10_SETTINGS = ResourceKey.create(
            Registries.NOISE_SETTINGS, id("dual_layer_nether_g10_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> G11_SETTINGS = ResourceKey.create(
            Registries.NOISE_SETTINGS, id("dual_layer_nether_g11_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> G11C_SETTINGS = ResourceKey.create(
            Registries.NOISE_SETTINGS, id("dual_layer_nether_g11c_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> G11D_SETTINGS = ResourceKey.create(Registries.NOISE_SETTINGS, id("dual_layer_nether_g11d_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> G11E_SETTINGS = ResourceKey.create(Registries.NOISE_SETTINGS, id("dual_layer_nether_g11e_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> LEGACY_G11F_SETTINGS = ResourceKey.create(Registries.NOISE_SETTINGS, id("dual_layer_nether_g11f_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> LEGACY_G14_SETTINGS = ResourceKey.create(Registries.NOISE_SETTINGS, id("dual_layer_nether_g14_v1"));
    public static final ResourceKey<NoiseGeneratorSettings> G11F_SETTINGS = ResourceKey.create(Registries.NOISE_SETTINGS, id("dual_layer_nether_g11f_relief"));
    public static final ResourceKey<NoiseGeneratorSettings> G14_SETTINGS = ResourceKey.create(Registries.NOISE_SETTINGS, id("dual_layer_nether_g14_relief"));
    public static RegistrySupplier<StructurePieceType> SETTLEMENT_PIECE;
    public static RegistrySupplier<StructureType<PalacePartitionStructure>> PALACE_STRUCTURE;
    public static RegistrySupplier<StructurePieceType> PALACE_PIECE;
    public static RegistrySupplier<StructureType<T1PassageStructure>> T1_STRUCTURE;
    public static RegistrySupplier<StructurePieceType> T1_PIECE;
    public static RegistrySupplier<StructureType<IncinerationRuinStructure>> INCINERATION_RUIN;
    public static RegistrySupplier<StructurePieceType> INCINERATION_PIECE;
    public static RegistrySupplier<StructurePlacementType<T1PassagePlacement>> T1_PLACEMENT;
    public static RegistrySupplier<StructurePlacementType<PerChunkLandmarkPlacement>> PER_CHUNK_LANDMARK;
    public static final ResourceKey<Biome> P0_PLAIN = ResourceKey.create(Registries.BIOME, id("nether/p0_ash_plain"));
    public static final ResourceKey<Biome> P0_HILLS = ResourceKey.create(Registries.BIOME, id("nether/p0_cinder_hills"));

    private NetherWorldgen() { }

    public static void register() {
        Registrar<Codec<? extends BiomeSource>> sources = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID)
                .get(Registries.BIOME_SOURCE);
        sources.register(id("layered_nether"), () -> LayeredNetherBiomeSource.CODEC);
        sources.register(id("ecological_nether_g06"), () -> EcologicalNetherBiomeSource.CODEC);
        sources.register(id("planned_nether_g08"), () -> PlannedNetherBiomeSource.CODEC);
        Registrar<Codec<? extends DensityFunction>> densities = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID)
                .get(Registries.DENSITY_FUNCTION_TYPE);
        densities.register(id("palace_basin_height_g08"), () -> PalaceBasinHeight.CODEC.codec());
        densities.register(id("upper_nether_landform"), () -> UpperNetherLandform.CODEC.codec());
        densities.register(id("ember_terrain"), () -> EmberTerrainDensity.CODEC.codec());
        Registrar<Codec<? extends net.minecraft.world.level.levelgen.SurfaceRules.RuleSource>> materials =
                RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.MATERIAL_RULE);
        materials.register(id("ember_strata"), () -> EmberStrataRule.CODEC.codec());
        Registrar<StructureType<?>> structures = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.STRUCTURE_TYPE);
        T1_STRUCTURE=structures.register(id("t1_passage_g09"),()->(StructureType<T1PassageStructure>)()->T1PassageStructure.CODEC);
        PALACE_STRUCTURE=structures.register(id("palace_partition_g10"),()->(StructureType<PalacePartitionStructure>)()->PalacePartitionStructure.CODEC);
        Registrar<StructurePieceType> pieces = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.STRUCTURE_PIECE);
        SETTLEMENT_PIECE=pieces.register(id("nether_settlement_g14"),()->NetherSettlementPiece::new);
        T1_PIECE=pieces.register(id("t1_passage_g09"),()->T1PassagePiece::new);
        INCINERATION_RUIN=structures.register(id("incineration_ruin"), ()->()->IncinerationRuinStructure.CODEC);
        INCINERATION_PIECE=pieces.register(id("incineration_ruin"), ()->IncinerationRuinPiece::new);
        PALACE_PIECE=pieces.register(id("palace_partition_g10"),()->PalacePartitionPiece::new);
        Registrar<StructurePlacementType<?>> placements = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.STRUCTURE_PLACEMENT);
        T1_PLACEMENT=placements.register(id("t1_passage_g09"),()->(StructurePlacementType<T1PassagePlacement>)()->T1PassagePlacement.CODEC);
        PER_CHUNK_LANDMARK=placements.register(id("per_chunk_landmark"),()->()->PerChunkLandmarkPlacement.CODEC);
        Registrar<net.minecraft.world.level.levelgen.feature.Feature<?>> features = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.FEATURE);
        features.register(id("layered_patch_g11"), LayeredNetherPatchFeature::new);
        features.register(id("sinking_spring"), SinkingSpringFeature::new);
        features.register(id("ember_ecology"), EmberEcology::new);
        features.register(id("ember_ruins"), EmberRuins::new);
        features.register(id("upper_wild_site"), UpperWildSiteFeature::new);
        features.register(id("duskroot_trees_g11c"), () -> new NetherVegetationFeature(true));
        features.register(id("nether_flora_g11c"), () -> new NetherVegetationFeature(false));
        features.register(id("nether_groundcover_g11d"), NetherGroundcoverFeature::new);
        features.register(id("nether_outcrop_g11e"), NetherOutcropFeature::new);
        features.register(id("nether_scrub_g11e"), NetherScrubFeature::new);
    }

    /** Keep vanilla lower carvers at their original height without changing upper noise generation. */
    public static LevelHeightAccessor lowerCarvingHeight(NoiseBasedChunkGenerator generator, LevelHeightAccessor original) {
        if (isLayered(generator)) {
            return LevelHeightAccessor.create(0, 128);
        }
        return original;
    }

    /** Explicit version allowlist; merely using our biome source cannot change another generator. */
    public static boolean isLayered(NoiseBasedChunkGenerator generator) {
        BiomeSource source = originalBiomeSource(generator.getBiomeSource());
        return (generator.stable(P0_SETTINGS) || generator.stable(G05_SETTINGS))
                && source instanceof LayeredNetherBiomeSource
                || generator.stable(G06_SETTINGS) && source instanceof EcologicalNetherBiomeSource
                || (generator.stable(G08_SETTINGS)||generator.stable(G09_SETTINGS)||generator.stable(G10_SETTINGS)||generator.stable(G11_SETTINGS)||generator.stable(G11C_SETTINGS)||generator.stable(G11D_SETTINGS)||generator.stable(G11E_SETTINGS)||isG11F(generator)||isG14(generator)) && source instanceof PlannedNetherBiomeSource;
    }

    /** Only unwrap known adapters for source/settings guards; callers still sample the live wrapper. */
    public static BiomeSource originalBiomeSource(BiomeSource source) {
        for (int depth = 0; depth < 8 && source instanceof DelegatingBiomeSource wrapper; depth++) {
            BiomeSource original = wrapper.forbiddenHex$originalSource();
            if (original == null || original == source) break;
            source = original;
        }
        return source;
    }

    public static boolean isG11F(NoiseBasedChunkGenerator generator) {
        return generator.stable(G11F_SETTINGS) || generator.stable(LEGACY_G11F_SETTINGS);
    }

    public static boolean isG14(NoiseBasedChunkGenerator generator) {
        return generator.stable(G14_SETTINGS) || generator.stable(LEGACY_G14_SETTINGS);
    }

    static boolean supportsStructureVersion(NoiseBasedChunkGenerator generator, int version) {
        return switch (version) {
            case 16 -> isG14(generator);
            case 15 -> isG11F(generator);
            case 14 -> generator.stable(G11E_SETTINGS);
            case 13 -> generator.stable(G11D_SETTINGS);
            case 12 -> generator.stable(G11C_SETTINGS);
            case 11 -> generator.stable(G11_SETTINGS);
            default -> generator.stable(G10_SETTINGS);
        };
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
