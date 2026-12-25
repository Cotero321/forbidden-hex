package com.example.akaishi.forbidden.nether.worldgen.compute;

import com.example.akaishi.forbidden.mixin.EmberMultiNoiseSourceAccessor;
import com.example.akaishi.forbidden.mixin.EmberNoiseGeneratorAccessor;
import com.example.akaishi.forbidden.nether.worldgen.EmberStrataRule;
import com.example.akaishi.forbidden.nether.worldgen.EmberTerrainDensity;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Extracts and caches an immutable {@link EmberTerrainProfile} per {@link RandomState}.
 *
 * <p>Reads the 7 named {@link NormalNoise} instances directly via
 * {@link RandomState#getOrCreateNoise(ResourceKey)}, staying completely resilient to
 * C2ME-DFC density-function bytecode rewriting while still verifying Ember topology invariants.
 */
public final class EmberNoiseExtractor {
    private static final Logger LOGGER = LoggerFactory.getLogger(EmberNoiseExtractor.class);

    public static final ResourceKey<NormalNoise.NoiseParameters> NOISE_RIDGE = noiseKey("ember/ridge");
    public static final ResourceKey<NormalNoise.NoiseParameters> NOISE_HABITAT = noiseKey("ember/habitat");
    public static final ResourceKey<NormalNoise.NoiseParameters> NOISE_CLIFF = noiseKey("ember/cliff");
    public static final ResourceKey<NormalNoise.NoiseParameters> NOISE_CHAMBER = noiseKey("ember/chamber");
    public static final ResourceKey<NormalNoise.NoiseParameters> NOISE_FOLD = noiseKey("ember/fold");
    public static final ResourceKey<NormalNoise.NoiseParameters> NOISE_FAULT = noiseKey("ember/fault");
    public static final ResourceKey<NormalNoise.NoiseParameters> NOISE_SHAFT = noiseKey("ember/shaft");

    private static final Cache<RandomState, EmberTerrainProfile> PROFILE_CACHE =
            CacheBuilder.newBuilder().weakKeys().maximumSize(16).build();

    private EmberNoiseExtractor() {
    }

    private static ResourceKey<NormalNoise.NoiseParameters> noiseKey(String path) {
        return ResourceKey.create(Registries.NOISE, new ResourceLocation("forbidden_hex", path));
    }

    public static EmberTerrainProfile getOrExtract(NoiseBasedChunkGenerator generator, RandomState randomState) {
        try {
            return PROFILE_CACHE.get(randomState, () -> extract(generator, randomState));
        } catch (ExecutionException e) {
            LOGGER.warn("Failed to extract EmberTerrainProfile; falling back to vanilla CPU", e.getCause());
            return EmberTerrainProfile.invalid("extraction_exception:" + e.getCause().getClass().getSimpleName());
        }
    }

    public static void clearAll() {
        PROFILE_CACHE.invalidateAll();
    }

    private static EmberTerrainProfile extract(NoiseBasedChunkGenerator generator, RandomState randomState) {
        NoiseGeneratorSettings settings = ((EmberNoiseGeneratorAccessor) generator).forbiddenHex$settings().value();
        if (!(settings.surfaceRule() instanceof EmberStrataRule rule)) {
            return EmberTerrainProfile.invalid("not_ember_strata_rule");
        }
        NoiseSettings noiseSettings = settings.noiseSettings();
        if (noiseSettings.minY() != EmberTerrainProfile.MIN_Y
                || noiseSettings.height() != EmberTerrainProfile.HEIGHT
                || noiseSettings.getCellWidth() != 4
                || noiseSettings.getCellHeight() != 8) {
            return EmberTerrainProfile.invalid("unexpected_noise_dimensions");
        }
        if (settings.isAquifersEnabled() || settings.oreVeinsEnabled()) {
            return EmberTerrainProfile.invalid("aquifers_or_ore_veins_enabled");
        }

        // Verify unmodified Ember final density unless C2ME-DFC compiled/replaced the DensityFunction tree.
        if (!C2MECompatBridge.isC2meLoaded() && !containsEmberTerrainDensity(randomState.router().finalDensity(), 0)) {
            return EmberTerrainProfile.invalid("final_density_datapack_override");
        }

        BiomeSource unwrapped = NetherWorldgen.originalBiomeSource(generator.getBiomeSource());
        if (!(unwrapped instanceof MultiNoiseBiomeSource multiNoise)) {
            return EmberTerrainProfile.invalid("non_multi_noise_biome_source");
        }
        Climate.ParameterList<Holder<Biome>> paramList =
                ((EmberMultiNoiseSourceAccessor) multiNoise).forbiddenHex$parameters();
        var entries = paramList.values();
        if (entries.isEmpty() || entries.size() > 64) {
            return EmberTerrainProfile.invalid("unexpected_biome_count:" + entries.size());
        }

        // Build compact block palette with fixed slots 0..4 and deduplicated floor states.
        List<BlockState> paletteList = new ArrayList<>();
        Map<BlockState, Integer> paletteIndex = new LinkedHashMap<>();
        paletteList.add(Blocks.AIR.defaultBlockState()); // 0
        paletteList.add(settings.defaultBlock());         // 1
        paletteList.add(EmberStrataRule.bottom(rule));    // 2
        paletteList.add(EmberStrataRule.deep(rule));      // 3
        paletteList.add(settings.defaultFluid());         // 4
        for (int i = 0; i < paletteList.size(); i++) {
            paletteIndex.putIfAbsent(paletteList.get(i), i);
        }

        Map<ResourceKey<Biome>, BlockState> floors = EmberStrataRule.floors(rule);
        List<EmberTerrainProfile.BiomeBox> boxes = new ArrayList<>(entries.size());
        List<Holder<Biome>> holders = new ArrayList<>(entries.size());

        for (int i = 0; i < entries.size(); i++) {
            var pair = entries.get(i);
            Climate.ParameterPoint pt = pair.getFirst();
            Holder<Biome> holder = pair.getSecond();
            if (holder.is(Biomes.ERODED_BADLANDS) || holder.is(Biomes.FROZEN_OCEAN)
                    || holder.is(Biomes.DEEP_FROZEN_OCEAN)) {
                return EmberTerrainProfile.invalid("vanilla_extended_biome_present");
            }
            if (!isZeroParam(pt.continentalness()) || !isZeroParam(pt.erosion())
                    || !isZeroParam(pt.weirdness()) || pt.offset() != 0L) {
                return EmberTerrainProfile.invalid("non_zero_4d_biome_params");
            }

            int floorPalIdx = -1;
            var keyOpt = holder.unwrapKey();
            if (keyOpt.isPresent()) {
                BlockState floorState = floors.get(keyOpt.get());
                if (floorState != null) {
                    floorPalIdx = paletteIndex.computeIfAbsent(floorState, state -> {
                        int idx = paletteList.size();
                        paletteList.add(state);
                        return idx;
                    });
                }
            }
            boxes.add(new EmberTerrainProfile.BiomeBox(
                    pt.temperature().min(), pt.temperature().max(),
                    pt.humidity().min(), pt.humidity().max(),
                    pt.depth().min(), pt.depth().max(),
                    i, floorPalIdx));
            holders.add(holder);
        }

        // Extract the 7 named NormalNoise objects directly from RandomState.
        NormalNoise ridge = randomState.getOrCreateNoise(NOISE_RIDGE);
        NormalNoise habitat = randomState.getOrCreateNoise(NOISE_HABITAT);
        NormalNoise cliff = randomState.getOrCreateNoise(NOISE_CLIFF);
        NormalNoise chamber = randomState.getOrCreateNoise(NOISE_CHAMBER);
        NormalNoise fold = randomState.getOrCreateNoise(NOISE_FOLD);
        NormalNoise fault = randomState.getOrCreateNoise(NOISE_FAULT);
        NormalNoise shaft = randomState.getOrCreateNoise(NOISE_SHAFT);

        EmberNoiseSnapshots.EmberNoiseBundle bundle = new EmberNoiseSnapshots.EmberNoiseBundle(
                EmberNoiseSnapshots.snapshotNormal(ridge),
                EmberNoiseSnapshots.snapshotNormal(habitat),
                EmberNoiseSnapshots.snapshotNormal(cliff),
                EmberNoiseSnapshots.snapshotNormal(chamber),
                EmberNoiseSnapshots.snapshotNormal(fold),
                EmberNoiseSnapshots.snapshotNormal(fault),
                EmberNoiseSnapshots.snapshotNormal(shaft)
        );

        return new EmberTerrainProfile(
                bundle,
                settings.seaLevel(),
                EmberStrataRule.bottomY(rule),
                EmberStrataRule.deepY(rule),
                paletteList,
                boxes,
                holders,
                paramList
        );
    }

    private static boolean isZeroParam(Climate.Parameter param) {
        return param.min() == 0L && param.max() == 0L;
    }

    private static boolean containsEmberTerrainDensity(DensityFunction fn, int depth) {
        if (fn == null || depth > 8) return false;
        if (fn instanceof EmberTerrainDensity) return true;
        if (fn instanceof DensityFunctions.MarkerOrMarked marker) {
            return containsEmberTerrainDensity(marker.wrapped(), depth + 1);
        }
        if (fn instanceof DensityFunctions.HolderHolder holder) {
            return holder.function().isBound()
                    && containsEmberTerrainDensity(holder.function().value(), depth + 1);
        }
        return false;
    }
}
