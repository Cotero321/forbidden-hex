package com.example.akaishi.forbidden.nether.worldgen.compute;

import com.example.akaishi.forbidden.mixin.EmberBeardifierAccessor;
import com.example.akaishi.forbidden.mixin.EmberStructureManagerAccessor;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Central orchestrator and safety-gate controller for Ember fused terrain acceleration.
 *
 * <p>Enforces four automatic safety latches:
 * <ol>
 *   <li>Transparent vanilla fallback when {@link Blender} or {@link Beardifier} is non-empty;</li>
 *   <li>Datapack topology fingerprint validation inside {@link EmberNoiseExtractor};</li>
 *   <li>Per-{@link RandomState} first-chunk Canary Gate verifying exact density parity before activating;</li>
 *   <li>Circuit breaker + unified {@link #clearAllServerState()} shutdown cleanup wired into
 *       {@code ForbiddenServerLifecycle}.</li>
 * </ol>
 */
public final class EmberComputeService {
    private static final Logger LOGGER = LoggerFactory.getLogger(EmberComputeService.class);
    private static final double CANARY_EPSILON = 1.0e-6D;

    private static final AtomicBoolean FAST_PATH_ENABLED = new AtomicBoolean(
            !"false".equalsIgnoreCase(System.getProperty("forbidden_hex.ember.fast_path", "true")));
    private static final AtomicBoolean CIRCUIT_OPEN = new AtomicBoolean(false);
    private static final AtomicReference<String> TRIP_REASON = new AtomicReference<>("");

    private static final Cache<RandomState, Boolean> CANARY_VERIFIED =
            CacheBuilder.newBuilder().weakKeys().maximumSize(16).build();

    private EmberComputeService() {
    }

    public static boolean isFastPathEnabled() {
        return FAST_PATH_ENABLED.get();
    }

    public static boolean setFastPathEnabled(boolean enabled) {
        FAST_PATH_ENABLED.set(enabled);
        return enabled;
    }

    public static boolean isCircuitOpen() {
        return CIRCUIT_OPEN.get();
    }

    public static String tripReason() {
        return TRIP_REASON.get();
    }

    public static boolean isFastPathActive() {
        return FAST_PATH_ENABLED.get() && !CIRCUIT_OPEN.get();
    }

    public static void tripCircuit(String reason) {
        if (CIRCUIT_OPEN.compareAndSet(false, true)) {
            TRIP_REASON.set(reason == null ? "unknown" : reason);
            LOGGER.error("EmberComputeService circuit breaker TRIPPED ({}); falling back to vanilla CPU path.", reason);
            EmberPrecomputedChunkCache.clearAll();
        }
    }

    public static void resetCircuitBreaker() {
        CIRCUIT_OPEN.set(false);
        TRIP_REASON.set("");
        CANARY_VERIFIED.invalidateAll();
        EmberBatchCoordinator.resetFaultLatches();
    }

    /** Registers the optional client-side GPU compute backend (called strictly from client setup). */
    public static void registerGpuBackend(EmberComputeBackend backend) {
        EmberBatchCoordinator.registerGpuBackend(backend);
    }

    /** Opportunistically precomputes an ungenerated chunk ahead of player movement in the Ember dimension. */
    public static boolean tryPrefetchChunk(ServerLevel level, int chunkX, int chunkZ) {
        if (!isFastPathActive() || !EmberBatchCoordinator.isPrefetchEnabled()) {
            return false;
        }
        if (!(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator)) {
            return false;
        }
        RandomState randomState = level.getChunkSource().randomState();
        ChunkPos pos = new ChunkPos(chunkX, chunkZ);
        if (EmberPrecomputedChunkCache.hasFuture(randomState, pos)) {
            return false;
        }
        EmberTerrainProfile profile = EmberNoiseExtractor.getOrExtract(generator, randomState);
        if (!profile.valid || !ensureCanaryVerified(profile, randomState)) {
            return false;
        }
        long biomeZoomSeed = BiomeManager.obfuscateSeed(level.getSeed());
        return EmberBatchCoordinator.submitChunk(randomState, profile, pos, biomeZoomSeed, null, true) != null;
    }

    /**
     * Non-blocking {@code BIOMES} entry point: precomputes the fused chunk asynchronously on {@code executor},
     * caches the future for {@code NOISE}, populates {@link EmberColumnClimateCache}, and writes quart biomes.
     */
    public static CompletableFuture<ChunkAccess> tryCreateBiomes(NoiseBasedChunkGenerator generator,
                                                                 Executor executor,
                                                                 RandomState randomState,
                                                                 Blender blender,
                                                                 StructureManager structureManager,
                                                                 ChunkAccess chunk) {
        if (!FAST_PATH_ENABLED.get()) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.DISABLED);
            return null;
        }
        if (CIRCUIT_OPEN.get()) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.CANARY_TRIPPED);
            return null;
        }
        if (blender != Blender.empty()) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.BLENDER);
            return null;
        }
        if (chunk.getClass() != ProtoChunk.class) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.NON_PROTO_CHUNK);
            return null;
        }
        EmberTerrainProfile profile = EmberNoiseExtractor.getOrExtract(generator, randomState);
        if (!profile.valid) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.PROFILE_INVALID);
            return null;
        }
        if (!ensureCanaryVerified(profile, randomState)) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.CANARY_TRIPPED);
            return null;
        }

        long worldSeed = ((EmberStructureManagerAccessor) structureManager).forbiddenHex$worldOptions().seed();
        long biomeZoomSeed = BiomeManager.obfuscateSeed(worldSeed);
        ChunkPos pos = chunk.getPos();

        CompletableFuture<EmberChunkData> computeFuture = EmberBatchCoordinator.submitChunk(
                randomState, profile, pos, biomeZoomSeed, executor, false);

        return computeFuture.thenApply(data -> {
            long writeStart = System.nanoTime();
            EmberColumnClimateCache.put(randomState, pos, data.colMoisture, data.colRidge, data.basinActivityMask);
            EmberDirectChunkWriter.writeBiomes(chunk, data, profile, randomState.sampler());
            EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.BIOMES, System.nanoTime() - writeStart, true);
            return chunk;
        });
    }

    /**
     * Non-blocking {@code NOISE} entry point: consumes the precomputed chunk future from {@code BIOMES}
     * (or computes asynchronously on a cache miss), writes blocks/counts/heightmaps, and marks surface baked.
     */
    public static CompletableFuture<ChunkAccess> tryFillFromNoise(NoiseBasedChunkGenerator generator,
                                                                  Executor executor,
                                                                  Blender blender,
                                                                  RandomState randomState,
                                                                  StructureManager structureManager,
                                                                  ChunkAccess chunk) {
        ChunkPos pos = chunk.getPos();
        if (!FAST_PATH_ENABLED.get()) {
            EmberPrecomputedChunkCache.takeFuture(randomState, pos);
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.DISABLED);
            return null;
        }
        if (CIRCUIT_OPEN.get()) {
            EmberPrecomputedChunkCache.takeFuture(randomState, pos);
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.CANARY_TRIPPED);
            return null;
        }
        if (blender != Blender.empty()) {
            EmberPrecomputedChunkCache.takeFuture(randomState, pos);
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.BLENDER);
            return null;
        }
        if (chunk.getClass() != ProtoChunk.class) {
            EmberPrecomputedChunkCache.takeFuture(randomState, pos);
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.NON_PROTO_CHUNK);
            return null;
        }
        if (hasStructureBeard(structureManager, pos)) {
            EmberPrecomputedChunkCache.takeFuture(randomState, pos);
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.BEARDIFIER);
            return null;
        }

        EmberTerrainProfile profile = EmberNoiseExtractor.getOrExtract(generator, randomState);
        if (!profile.valid) {
            EmberPrecomputedChunkCache.takeFuture(randomState, pos);
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.PROFILE_INVALID);
            return null;
        }
        if (!ensureCanaryVerified(profile, randomState)) {
            EmberPrecomputedChunkCache.takeFuture(randomState, pos);
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.CANARY_TRIPPED);
            return null;
        }

        CompletableFuture<EmberChunkData> future = EmberPrecomputedChunkCache.takeFuture(randomState, pos);
        if (future != null) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.CACHE_HIT);
        } else {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.CACHE_MISS);
            long worldSeed = ((EmberStructureManagerAccessor) structureManager).forbiddenHex$worldOptions().seed();
            long biomeZoomSeed = BiomeManager.obfuscateSeed(worldSeed);
            future = EmberBatchCoordinator.computeBatchDirect(
                    profile, List.of(pos), biomeZoomSeed, true).get(0);
        }

        ProtoChunk proto = (ProtoChunk) chunk;
        return future.thenApply(data -> {
            long writeStart = System.nanoTime();
            EmberColumnClimateCache.put(randomState, pos, data.colMoisture, data.colRidge, data.basinActivityMask);
            EmberDirectChunkWriter.writeBlocksAndHeightmaps(proto, data, profile);
            if (data.surfaceBaked) {
                EmberPrecomputedChunkCache.markSurfaceBaked(randomState, pos);
            }
            EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.NOISE, System.nanoTime() - writeStart, true);
            return chunk;
        });
    }

    /** Called by {@code EmberSurfaceMixin}: returns true if surface painting was already fused into NOISE. */
    public static boolean consumeSurfaceBaked(RandomState randomState, ChunkAccess chunk) {
        if (EmberPrecomputedChunkCache.consumeSurfaceBaked(randomState, chunk.getPos())) {
            EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.SURFACE_BAKED_SKIP);
            EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.SURFACE, 0L, true);
            return true;
        }
        return false;
    }

    /**
     * First-chunk Canary Gate per {@link RandomState}: compares fast-path density & climate
     * against vanilla {@code RandomState} at a deterministic 3D lattice grid before activating.
     */
    public static boolean ensureCanaryVerified(EmberTerrainProfile profile, RandomState randomState) {
        if (CIRCUIT_OPEN.get()) {
            return false;
        }
        Boolean ok = CANARY_VERIFIED.getIfPresent(randomState);
        if (ok != null) {
            return ok;
        }
        DensityFunction vanillaDensity = randomState.router().finalDensity();
        var sampler = randomState.sampler();
        int[] xs = {0, 4, -12, 64, -128};
        int[] zs = {0, -4, 16, -64, 132};
        int[] ys = {-248, -220, -160, -96, -16, 48, 128, 216};
        for (int i = 0; i < xs.length; i++) {
            int wx = xs[i];
            int wz = zs[i];
            double ridge = profile.noises.ridge().eval2D(wx, wz);
            double habitat = profile.noises.habitat().eval2D(wx, wz);
            double fold = profile.noises.fold().eval2D(wx, wz);
            double fault = profile.noises.fault().eval2D(wx, wz);
            double shaft = profile.noises.shaft().eval2D(wx, wz);
            double throat = Math.abs(profile.noises.chamber().eval2D(wx * 1.65D, wz * 1.65D));
            double sinkhole = 0.91D + (-1.0D * shaft);
            double relief = EmberCpuFastPath.computeRelief(ridge, fold, fault);

            var pt2d = new DensityFunction.SinglePointContext(wx, 0, wz);
            double vTemp = sampler.temperature().compute(pt2d);
            double vHumid = sampler.humidity().compute(pt2d);
            if (Math.abs(ridge - vTemp) > CANARY_EPSILON || Math.abs(habitat - vHumid) > CANARY_EPSILON) {
                tripCircuit(String.format(Locale.ROOT,
                        "canary_climate_mismatch at (%d,%d) ridge=%.8f/%.8f humid=%.8f/%.8f",
                        wx, wz, ridge, vTemp, habitat, vHumid));
                CANARY_VERIFIED.put(randomState, Boolean.FALSE);
                return false;
            }
            for (int y : ys) {
                double fast = EmberCpuFastPath.evaluateDensity(
                        profile.noises, wx, y, wz, relief, fold, fault, habitat, shaft, sinkhole, throat);
                double vanilla = vanillaDensity.compute(new DensityFunction.SinglePointContext(wx, y, wz));
                if (Math.abs(fast - vanilla) > CANARY_EPSILON) {
                    tripCircuit(String.format(Locale.ROOT,
                            "canary_density_mismatch at (%d,%d,%d) fast=%.9f vanilla=%.9f",
                            wx, y, wz, fast, vanilla));
                    CANARY_VERIFIED.put(randomState, Boolean.FALSE);
                    return false;
                }
            }
        }
        CANARY_VERIFIED.put(randomState, Boolean.TRUE);
        return true;
    }

    /** Runtime parity audit invoked by {@code /fh_ember_perf parity}. */
    public static String runLiveParityAudit(ServerLevel level, int chunkRadius) {
        if (!(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator)) {
            return "[EmberPerf] Current dimension is not a NoiseBasedChunkGenerator.";
        }
        RandomState randomState = level.getChunkSource().randomState();
        EmberTerrainProfile profile = EmberNoiseExtractor.getOrExtract(generator, randomState);
        if (!profile.valid) {
            return "[EmberPerf] Profile invalid: " + profile.invalidReason;
        }

        DensityFunction vanillaDensity = randomState.router().finalDensity();
        var biomeSource = generator.getBiomeSource();
        var sampler = randomState.sampler();
        long biomeZoomSeed = BiomeManager.obfuscateSeed(level.getSeed());

        int chunksChecked = 0;
        int densityChecked = 0;
        int densityMismatches = 0;
        int biomeChecked = 0;
        int biomeMismatches = 0;
        double maxDensityDiff = 0.0D;
        long startNs = System.nanoTime();

        for (int cx = -chunkRadius; cx <= chunkRadius; cx++) {
            for (int cz = -chunkRadius; cz <= chunkRadius; cz++) {
                chunksChecked++;
                EmberChunkData data = EmberCpuFastPath.computeChunk(profile, cx, cz, biomeZoomSeed);
                int baseX = cx << 4;
                int baseZ = cz << 4;

                // Compare lattice densities at 4 horizontal corners x 16 vertical slices per chunk.
                for (int lx = 0; lx <= 16; lx += 8) {
                    for (int lz = 0; lz <= 16; lz += 8) {
                        int wx = baseX + lx;
                        int wz = baseZ + lz;
                        double ridge = profile.noises.ridge().eval2D(wx, wz);
                        double habitat = profile.noises.habitat().eval2D(wx, wz);
                        double fold = profile.noises.fold().eval2D(wx, wz);
                        double fault = profile.noises.fault().eval2D(wx, wz);
                        double shaft = profile.noises.shaft().eval2D(wx, wz);
                        double throat = Math.abs(profile.noises.chamber().eval2D(wx * 1.65D, wz * 1.65D));
                        double sinkhole = 0.91D + (-1.0D * shaft);
                        double relief = EmberCpuFastPath.computeRelief(ridge, fold, fault);
                        for (int y = -248; y <= 224; y += 32) {
                            double fast = EmberCpuFastPath.evaluateDensity(
                                    profile.noises, wx, y, wz, relief, fold, fault, habitat, shaft, sinkhole, throat);
                            double van = vanillaDensity.compute(new DensityFunction.SinglePointContext(wx, y, wz));
                            double diff = Math.abs(fast - van);
                            if (diff > maxDensityDiff) maxDensityDiff = diff;
                            if (diff > CANARY_EPSILON) densityMismatches++;
                            densityChecked++;
                        }
                    }
                }

                // Compare quart biomes against live MultiNoiseBiomeSource.
                int qx0 = cx << 2;
                int qz0 = cz << 2;
                for (int qx = 0; qx < 4; qx += 2) {
                    for (int qz = 0; qz < 4; qz += 2) {
                        for (int qyIdx = 0; qyIdx < EmberTerrainProfile.QUART_COUNT_Y; qyIdx += 8) {
                            int qy = EmberTerrainProfile.QUART_MIN_Y + qyIdx;
                            Holder<Biome> fastB = profile.biomeHolders[data.innerQuartBiome(qx, qyIdx, qz)];
                            Holder<Biome> vanB = biomeSource.getNoiseBiome(qx0 + qx, qy, qz0 + qz, sampler);
                            if (!fastB.equals(vanB)) biomeMismatches++;
                            biomeChecked++;
                        }
                    }
                }
            }
        }

        double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;
        return String.format(Locale.ROOT,
                "[EmberPerf] Parity audit: chunks=%d density=%d (mismatch=%d maxDiff=%.3e) biomes=%d (mismatch=%d) time=%.2fms",
                chunksChecked, densityChecked, densityMismatches, maxDensityDiff, biomeChecked, biomeMismatches, elapsedMs);
    }

    private static boolean hasStructureBeard(StructureManager structureManager, ChunkPos pos) {
        Beardifier beard = Beardifier.forStructuresInChunk(structureManager, pos);
        EmberBeardifierAccessor access = (EmberBeardifierAccessor) beard;
        var pieces = access.forbiddenHex$pieceIterator();
        var junctions = access.forbiddenHex$junctionIterator();
        return pieces.hasNext() || pieces.hasPrevious() || junctions.hasNext() || junctions.hasPrevious();
    }

    /**
     * Live throughput benchmark invoked by {@code /fh_ember_perf bench [radius]}:
     * measures single-thread fused CPU vs Phase 2 parallel batch pool (and GPU if active)
     * without mutating any world chunks.
     */
    public static String runLiveBenchmark(ServerLevel level, int chunkRadius) {
        if (!(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator)) {
            return "[EmberPerf] Current dimension is not a NoiseBasedChunkGenerator.";
        }
        RandomState randomState = level.getChunkSource().randomState();
        EmberTerrainProfile profile = EmberNoiseExtractor.getOrExtract(generator, randomState);
        if (!profile.valid) {
            return "[EmberPerf] Profile invalid: " + profile.invalidReason;
        }
        long biomeZoomSeed = BiomeManager.obfuscateSeed(level.getSeed());
        List<ChunkPos> coords = new ArrayList<>();
        for (int cx = -chunkRadius; cx <= chunkRadius; cx++) {
            for (int cz = -chunkRadius; cz <= chunkRadius; cz++) {
                coords.add(new ChunkPos(cx + 256, cz + 256));
            }
        }
        int total = coords.size();

        // Warm up 1 chunk
        EmberCpuFastPath.computeChunk(profile, 255, 255, biomeZoomSeed);

        long tSeq0 = System.nanoTime();
        for (ChunkPos p : coords) {
            EmberCpuFastPath.computeChunk(profile, p.x, p.z, biomeZoomSeed);
        }
        double seqMs = (System.nanoTime() - tSeq0) / 1_000_000.0;

        long tPar0 = System.nanoTime();
        List<CompletableFuture<EmberChunkData>> parFutures =
                EmberBatchCoordinator.computeBatchDirect(profile, coords, biomeZoomSeed, false);
        CompletableFuture.allOf(parFutures.toArray(CompletableFuture[]::new)).join();
        double parMs = (System.nanoTime() - tPar0) / 1_000_000.0;

        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT,
                "[EmberPerf] Bench (%d chunks): cpu_seq=%.2fms (%.2f ms/ch) | cpu_batch(%dw)=%.2fms (%.2f ms/ch, %.2fx)",
                total, seqMs, seqMs / total,
                C2MECompatBridge.recommendedWorkerThreads(), parMs, parMs / total,
                seqMs / Math.max(0.01, parMs)));

        if (EmberBatchCoordinator.isGpuBackendActive()) {
            long tGpu0 = System.nanoTime();
            List<CompletableFuture<EmberChunkData>> gpuFutures =
                    EmberBatchCoordinator.computeBatchDirect(profile, coords, biomeZoomSeed, true);
            try {
                CompletableFuture.allOf(gpuFutures.toArray(CompletableFuture[]::new)).get(10L, TimeUnit.SECONDS);
                double gpuMs = (System.nanoTime() - tGpu0) / 1_000_000.0;
                sb.append(String.format(Locale.ROOT,
                        " | %s=%.2fms (%.2f ms/ch, %.2fx)",
                        EmberBatchCoordinator.activeBackendId(), gpuMs, gpuMs / total,
                        seqMs / Math.max(0.01, gpuMs)));
            } catch (Exception ex) {
                sb.append(" | gpu_bench_failed=").append(ex.getClass().getSimpleName());
            }
        }
        return sb.toString();
    }

    /** Unified server-stopped cleanup wired into {@code ForbiddenServerLifecycle}. */
    public static void clearAllServerState() {
        EmberBatchCoordinator.clearAllServerState();
        EmberChunkPrefetcher.clearAll();
        EmberPrecomputedChunkCache.clearAll();
        EmberColumnClimateCache.clearAll();
        EmberNoiseExtractor.clearAll();
        CANARY_VERIFIED.invalidateAll();
        CIRCUIT_OPEN.set(false);
        TRIP_REASON.set("");
        NetherWorldgen.clearEmberSiteCaches();
    }
}
