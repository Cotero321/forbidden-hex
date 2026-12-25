package com.example.akaishi.forbidden;

import com.example.akaishi.forbidden.forge.client.worldgen.EmberGl43ShaderSource;
import com.example.akaishi.forbidden.nether.worldgen.compute.C2MECompatBridge;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberBatchCoordinator;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberChunkData;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberChunkPrefetcher;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberComputeBackend;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberComputeService;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberCpuFastPath;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberDirectChunkWriter;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberLatticePayload;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberNoiseSnapshots;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberTerrainProfile;
import com.example.akaishi.forbidden.nether.worldgen.compute.EmberWorldgenProfiler;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Standalone verification suite for Ember terrain acceleration (Phase 0 + Phase 1):
 * <ol>
 *   <li>Bit-exact IEEE-754 parity between {@link EmberNoiseSnapshots} and vanilla {@link PerlinNoise} / NormalNoise math;</li>
 *   <li>Bit-exact density parity between {@link EmberCpuFastPath#evaluateDensity} and the EmberTerrainDensity specification;</li>
 *   <li>Exact 21-box biome matching against Mojang {@link Climate.ParameterList} loaded from {@code dimension/ember.json};</li>
 *   <li>100% exact 3D Voronoi zoom parity between {@link EmberCpuFastPath#sampleZoomedBiome} and {@link BiomeManager};</li>
 *   <li>Exact bit-packing round-trip of {@link EmberDirectChunkWriter#packSectionLongs} via {@link SimpleBitStorage};</li>
 *   <li>Profiler, C2ME bridge, circuit-breaker lifecycle, and zero client/GL/LWJGL bytecode references.</li>
 * </ol>
 */
public final class EmberComputeSelfTest {
    private static final double NORMAL_INPUT_FACTOR = 1.0181268882175227D;
    private static final List<String> FORBIDDEN_CLIENT_PREFIXES = List.of(
            "net/minecraft/client/",
            "com/mojang/blaze3d/",
            "org/lwjgl/",
            "net/minecraftforge/client/"
    );

    private record VanillaNormalPair(PerlinNoise first, PerlinNoise second, double valueFactor) {
        double getValue(double x, double y, double z) {
            return (first.getValue(x, y, z)
                    + second.getValue(x * NORMAL_INPUT_FACTOR, y * NORMAL_INPUT_FACTOR, z * NORMAL_INPUT_FACTOR))
                    * valueFactor;
        }
    }

    private EmberComputeSelfTest() {
    }

    public static void main(String[] args) throws Exception {
        Path classesRoot = args.length > 0 ? Path.of(args[0]) : Path.of("build", "classes", "java", "main");
        Path dimensionJson = args.length > 1
                ? Path.of(args[1])
                : Path.of("src", "main", "resources", "data", "forbidden_hex", "dimension", "ember.json");

        verifyNoiseAndDensityParity();
        verifyBiomeBoxesParity(dimensionJson);
        verifyBiomeManagerZoomParity();
        verifyBitPackingRoundTrip();
        verifyPhase2SplitAssemblyAndBatchCoordinator(dimensionJson);
        verifyGl43ShaderLayoutContract();
        verifyProfilerAndCircuitBreaker();
        verifyZeroClientBytecode(classesRoot);
        EmberBatchCoordinator.clearAllServerState();
        EmberChunkPrefetcher.clearAll();
        System.out.println("EmberComputeSelfTest: Phase 0/1/2 noise/density/split-assembly parity + batch coordinator + GPU fallback + GL43 layout + server bytecode isolation passed");
    }

    private static VanillaNormalPair createVanillaNormal(XoroshiroRandomSource rng, int firstOctave, double... amps) {
        DoubleList list = new DoubleArrayList(amps);
        PerlinNoise first = PerlinNoise.create(rng, firstOctave, list);
        PerlinNoise second = PerlinNoise.create(rng, firstOctave, list);
        int minOct = Integer.MAX_VALUE;
        int maxOct = Integer.MIN_VALUE;
        for (int i = 0; i < amps.length; i++) {
            if (amps[i] != 0.0D) {
                minOct = Math.min(minOct, i);
                maxOct = Math.max(maxOct, i);
            }
        }
        double expectedDev = 0.1D * (1.0D + 1.0D / (double) (maxOct - minOct + 1));
        double valueFactor = (1.0D / 6.0D) / expectedDev;
        return new VanillaNormalPair(first, second, valueFactor);
    }

    private static void verifyNoiseAndDensityParity() throws Exception {
        var rng = new XoroshiroRandomSource(0x5EED_E3BE_1234L);
        VanillaNormalPair nRidge = createVanillaNormal(rng, -7, 1.0, 0.8, 0.5, 0.25);
        VanillaNormalPair nHabitat = createVanillaNormal(rng, -7, 1.0, 0.6, 0.3);
        VanillaNormalPair nCliff = createVanillaNormal(rng, -5, 1.0, 0.5, 0.25);
        VanillaNormalPair nChamber = createVanillaNormal(rng, -6, 1.0, 1.0, 0.5, 0.25);
        VanillaNormalPair nFold = createVanillaNormal(rng, -7, 1.0, 0.5);
        VanillaNormalPair nFault = createVanillaNormal(rng, -8, 1.0, 0.5, 0.25);
        VanillaNormalPair nShaft = createVanillaNormal(rng, -6, 1.0, 0.5);

        EmberNoiseSnapshots.EmberNoiseBundle bundle = new EmberNoiseSnapshots.EmberNoiseBundle(
                reflectSnapshot(nRidge),
                reflectSnapshot(nHabitat),
                reflectSnapshot(nCliff),
                reflectSnapshot(nChamber),
                reflectSnapshot(nFold),
                reflectSnapshot(nFault),
                reflectSnapshot(nShaft)
        );

        // 1. Bit-exact IEEE-754 noise parity across normal, negative, and distant coordinates.
        Random rand = new Random(99173L);
        for (int i = 0; i < 1024; i++) {
            int wx = (i < 512) ? (rand.nextInt(4096) - 2048) * 4 : (rand.nextInt(250_000) - 125_000) * 4;
            int wz = (i < 512) ? (rand.nextInt(4096) - 2048) * 4 : (rand.nextInt(250_000) - 125_000) * 4;
            int y = rand.nextInt(512) - 256;

            double rFast = bundle.ridge().eval2D(wx, wz);
            double rVan = nRidge.getValue(wx, 0.0, wz);
            check(Double.compare(rFast, rVan) == 0, "ridge mismatch at " + wx + "," + wz + ": " + rFast + " vs " + rVan);

            double cFast = bundle.cliff().eval(wx, y * 0.6D, wz);
            double cVan = nCliff.getValue(wx, y * 0.6D, wz);
            check(Double.compare(cFast, cVan) == 0, "cliff mismatch at " + wx + "," + y + "," + wz);

            double chFast = bundle.chamber().eval(wx, y * 1.35D, wz);
            double chVan = nChamber.getValue(wx, y * 1.35D, wz);
            check(Double.compare(chFast, chVan) == 0, "chamber mismatch at " + wx + "," + y + "," + wz);
        }

        // 2. Bit-exact density parity across full vertical range [-256..255] against reference EmberTerrainDensity math.
        for (int i = 0; i < 128; i++) {
            int wx = (rand.nextInt(1024) - 512) * 4;
            int wz = (rand.nextInt(1024) - 512) * 4;
            double r = nRidge.getValue(wx, 0, wz);
            double h = nHabitat.getValue(wx, 0, wz);
            double fo = nFold.getValue(wx, 0, wz);
            double fa = nFault.getValue(wx, 0, wz);
            double sh = nShaft.getValue(wx, 0, wz);
            double th = Math.abs(nChamber.getValue(wx * 1.65D, 0, wz * 1.65D));
            double sk = 0.91D + (-1.0D * sh);
            double rel = EmberCpuFastPath.computeRelief(r, fo, fa);

            for (int y = -256; y <= 255; y += 16) {
                double fast = EmberCpuFastPath.evaluateDensity(bundle, wx, y, wz, rel, fo, fa, h, sh, sk, th);
                double ref = referenceEmberDensity(nCliff, nChamber, wx, y, wz, rel, fo, fa, h, sh, sk, th);
                check(Double.compare(fast, ref) == 0,
                        "EmberTerrainDensity mismatch at (" + wx + "," + y + "," + wz + "): " + fast + " vs " + ref);
            }
        }
    }

    private static double referenceEmberDensity(VanillaNormalPair nCliff, VanillaNormalPair nChamber,
                                                int wx, int y, int wz,
                                                double relief, double fold, double fault,
                                                double moisture, double shaft, double sinkhole, double channel) {
        if (y <= -248) return 1.0D;
        if (y >= 222) return -1.0D;
        double warp = nCliff.getValue(wx, y * 0.6D, wz);
        double cover = relief + (7.0D * warp + Mth.clampedMap(y, -256.0D, 256.0D, 256.0D, -256.0D));
        double rock = Math.min(0.04D * cover, Mth.clampedMap(y, 214.0D, 222.0D, 1.0D, -1.0D));
        double floor = Mth.clampedMap(y, -248.0D, -224.0D, 1.0D, -1.0D);
        rock = Math.min(rock, Math.max(sinkhole, Mth.clampedMap(y, -144.0D, -80.0D, 1.0D, -1.0D)));
        double roof = 0.36D - 0.025D * cover;
        if (rock > roof) {
            double upper = Math.abs(Mth.clamp((y + 2) / 128.0D, -1.0D, 1.0D) + 0.72D * fold);
            double lower = Math.abs(Mth.clamp((y + 132) / 124.0D, -1.0D, 1.0D) + 0.68D * shaft);
            double deep = 0.10D + Math.abs(Mth.clamp((y + 205) / 56.0D, -1.0D, 1.0D) + 0.70D * fold - 0.35D * fault);
            double strata = Mth.clamp(-0.095D + 0.42D * Math.min(upper, Math.min(lower, deep)), -0.052D, 0.25D);
            double vault = Math.abs(nChamber.getValue(wx, y * 1.35D, wz)) - 0.214D + 0.18D * warp + strata
                    + Mth.clampedMap(y, -240.0D, -195.0D, 0.235D, 0.0D);
            double wall = fault + 0.21D * warp + Mth.clampedMap(y, -184.0D, 26.0D, -0.086D, 0.086D);
            double bottom = Mth.clampedMap(y, -218.0D, -116.0D, 0.4D, -0.4D) + 0.27D * fold;
            double top = Mth.clampedMap(y, -82.0D, 50.0D, -0.4D, 0.4D) + 0.36D * shaft;
            double ravine = Math.max(Math.max(bottom, top), Math.abs(wall) - 0.044D + 0.065D * moisture);
            double tube = Mth.clamp((y + 90) / 64.0D, -1.0D, 1.0D) + Mth.clamp(0.8D * shaft, -0.5D, 0.5D);
            double throat = Math.max(channel, Math.abs(tube)) - 0.085D;
            rock = Math.min(rock, Math.max(roof, Math.min(vault, Math.min(ravine, throat))));
        }
        return Math.max(floor, rock);
    }

    private static void verifyBiomeBoxesParity(Path dimensionJson) throws IOException {
        check(Files.isRegularFile(dimensionJson), "Missing dimension/ember.json at " + dimensionJson);
        JsonObject root = JsonParser.parseString(Files.readString(dimensionJson, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonArray biomes = root.getAsJsonObject("generator").getAsJsonObject("biome_source").getAsJsonArray("biomes");
        check(biomes.size() == 21, "Expected 21 Ember biomes in dimension/ember.json, found " + biomes.size());

        List<Pair<Climate.ParameterPoint, Integer>> paramEntries = new ArrayList<>();
        List<EmberTerrainProfile.BiomeBox> boxes = new ArrayList<>();
        for (int i = 0; i < biomes.size(); i++) {
            JsonObject entry = biomes.get(i).getAsJsonObject();
            JsonObject p = entry.getAsJsonObject("parameters");
            Climate.Parameter temp = parseParam(p.get("temperature"));
            Climate.Parameter humid = parseParam(p.get("humidity"));
            Climate.Parameter cont = parseParam(p.get("continentalness"));
            Climate.Parameter eros = parseParam(p.get("erosion"));
            Climate.Parameter depth = parseParam(p.get("depth"));
            Climate.Parameter weird = parseParam(p.get("weirdness"));
            float offset = p.get("offset").getAsFloat();
            check(cont.min() == 0 && cont.max() == 0 && eros.min() == 0 && eros.max() == 0
                    && weird.min() == 0 && weird.max() == 0 && offset == 0.0f,
                    "Unexpected non-zero 4D biome parameter in " + entry.get("biome"));
            Climate.ParameterPoint point = new Climate.ParameterPoint(temp, humid, cont, eros, depth, weird, Climate.quantizeCoord(offset));
            paramEntries.add(Pair.of(point, i));
            boxes.add(new EmberTerrainProfile.BiomeBox(
                    temp.min(), temp.max(), humid.min(), humid.max(), depth.min(), depth.max(), i, -1));
        }

        Climate.ParameterList<Integer> vanillaList = new Climate.ParameterList<>(paramEntries);
        Random rand = new Random(424242L);
        for (int i = 0; i < 4000; i++) {
            float t = (rand.nextFloat() * 3.0f) - 1.5f;
            float h = (rand.nextFloat() * 3.0f) - 1.5f;
            float d = (rand.nextFloat() * 4.0f) - 2.0f;
            long tq = Climate.quantizeCoord(t);
            long hq = Climate.quantizeCoord(h);
            long dq = Climate.quantizeCoord(d);

            long bestDist = Long.MAX_VALUE;
            int bestIdx = -1;
            boolean tied = false;
            for (var box : boxes) {
                long dist = box.distanceSq(tq, hq, dq);
                if (dist < bestDist) {
                    bestDist = dist;
                    bestIdx = box.biomeIndex();
                    tied = false;
                } else if (dist == bestDist) {
                    tied = true;
                }
            }
            if (!tied) {
                int vanIdx = vanillaList.findValue(Climate.target(t, h, 0, 0, d, 0));
                check(bestIdx == vanIdx, "21-box biome mismatch at (" + t + "," + h + "," + d + "): " + bestIdx + " vs " + vanIdx);
            }
        }
    }

    private static void verifyBiomeManagerZoomParity() {
        long zoomSeed = BiomeManager.obfuscateSeed(0xCAFE_BABE_1337L);
        int chunkX = -17;
        int chunkZ = 43;
        int chunkQuartX = chunkX << 2;
        int chunkQuartZ = chunkZ << 2;

        byte[] halo = new byte[6 * 6 * EmberTerrainProfile.QUART_COUNT_Y];
        Random rng = new Random(777L);
        for (int i = 0; i < halo.length; i++) {
            halo[i] = (byte) rng.nextInt(21);
        }

        @SuppressWarnings("unchecked")
        Holder<Biome>[] fakeHolders = new Holder[21];
        for (int i = 0; i < 21; i++) {
            fakeHolders[i] = Holder.direct(null);
        }
        BiomeManager vanillaMgr = new BiomeManager((qx, qy, qz) -> {
            int hx = Mth.clamp(qx - (chunkQuartX - 1), 0, 5);
            int hz = Mth.clamp(qz - (chunkQuartZ - 1), 0, 5);
            int qyIdx = Mth.clamp(qy - EmberTerrainProfile.QUART_MIN_Y, 0, EmberTerrainProfile.QUART_COUNT_Y - 1);
            return fakeHolders[halo[(qyIdx * 6 + hz) * 6 + hx] & 0xFF];
        }, zoomSeed);

        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y : new int[]{-256, -249, -160, -92, 0, 53, 180, 255}) {
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int wx = startX + lx;
                    int wz = startZ + lz;
                    int fastIdx = EmberCpuFastPath.sampleZoomedBiome(halo, zoomSeed, chunkQuartX, chunkQuartZ, wx, y, wz);
                    Holder<Biome> vanHolder = vanillaMgr.getBiome(pos.set(wx, y, wz));
                    check(fakeHolders[fastIdx] == vanHolder,
                            "3D Voronoi zoom mismatch at (" + wx + "," + y + "," + wz + ")");
                }
            }
        }
    }

    private static void verifyBitPackingRoundTrip() {
        Random rng = new Random(123456L);
        for (int bits : new int[]{4, 5, 6, 8}) {
            int paletteSize = Math.min(200, (1 << bits) - 1);
            byte[] blockIndices = new byte[4096];
            int[] localMap = new int[256];
            for (int i = 0; i < paletteSize; i++) {
                localMap[i] = i;
            }
            for (int i = 0; i < 4096; i++) {
                blockIndices[i] = (byte) rng.nextInt(paletteSize);
            }
            long[] packed = EmberDirectChunkWriter.packSectionLongs(blockIndices, localMap, bits);
            SimpleBitStorage storage = new SimpleBitStorage(bits, 4096, packed);
            for (int i = 0; i < 4096; i++) {
                int expected = blockIndices[i] & 0xFF;
                int actual = storage.get(i);
                check(actual == expected, "SimpleBitStorage mismatch for bits=" + bits + " at index " + i);
            }
        }
    }

    private static void verifyPhase2SplitAssemblyAndBatchCoordinator(Path dimensionJson) throws Exception {
        var rng = new XoroshiroRandomSource(0xA11CE_0000_2026L);
        EmberNoiseSnapshots.EmberNoiseBundle bundle = new EmberNoiseSnapshots.EmberNoiseBundle(
                reflectSnapshot(createVanillaNormal(rng, -7, 1.0, 0.8, 0.5, 0.25)),
                reflectSnapshot(createVanillaNormal(rng, -7, 1.0, 0.6, 0.3)),
                reflectSnapshot(createVanillaNormal(rng, -5, 1.0, 0.5, 0.25)),
                reflectSnapshot(createVanillaNormal(rng, -6, 1.0, 1.0, 0.5, 0.25)),
                reflectSnapshot(createVanillaNormal(rng, -7, 1.0, 0.5)),
                reflectSnapshot(createVanillaNormal(rng, -8, 1.0, 0.5, 0.25)),
                reflectSnapshot(createVanillaNormal(rng, -6, 1.0, 0.5))
        );

        JsonObject root = JsonParser.parseString(Files.readString(dimensionJson, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonArray biomes = root.getAsJsonObject("generator").getAsJsonObject("biome_source").getAsJsonArray("biomes");
        List<EmberTerrainProfile.BiomeBox> boxes = new ArrayList<>();
        for (int i = 0; i < biomes.size(); i++) {
            JsonObject p = biomes.get(i).getAsJsonObject().getAsJsonObject("parameters");
            Climate.Parameter temp = parseParam(p.get("temperature"));
            Climate.Parameter humid = parseParam(p.get("humidity"));
            Climate.Parameter depth = parseParam(p.get("depth"));
            boxes.add(new EmberTerrainProfile.BiomeBox(
                    temp.min(), temp.max(), humid.min(), humid.max(), depth.min(), depth.max(), i, 5 + (i % 3)));
        }

        // 8 synthetic palette entries: 0=AIR, 1=ROCK, 2=BOTTOM, 3=DEEP, 4=FLUID, 5..7=biome floor surfaces
        boolean[] nonEmpty = {false, true, true, true, true, true, true, true};
        boolean[] tickBlock = {false, false, false, false, false, true, false, false};
        boolean[] tickFluid = {false, false, false, false, true, false, false, false};
        boolean[] wsOpaque = {false, true, true, true, true, true, true, true};
        boolean[] ofOpaque = {false, true, true, true, false, true, true, true};
        EmberTerrainProfile profile = new EmberTerrainProfile(
                bundle, -248, -248, -160, nonEmpty, tickBlock, tickFluid, wsOpaque, ofOpaque, boxes);

        long zoomSeed = BiomeManager.obfuscateSeed(0x1234_5678_9ABCL);
        List<ChunkPos> testChunks = List.of(
                new ChunkPos(0, 0), new ChunkPos(-3, 5), new ChunkPos(12, -9), new ChunkPos(-16, -16));

        // 1. Split Stage A (computeLatticeCpu) + Stage B (assembleChunkFromLattice) == fused computeChunk bit-for-bit.
        for (ChunkPos pos : testChunks) {
            EmberChunkData fused = EmberCpuFastPath.computeChunk(profile, pos.x, pos.z, zoomSeed);
            EmberLatticePayload lattice = EmberCpuFastPath.computeLatticeCpu(profile, pos.x, pos.z);
            EmberChunkData split = EmberCpuFastPath.assembleChunkFromLattice(profile, pos.x, pos.z, zoomSeed, lattice);
            assertChunksIdentical(fused, split, "split_vs_fused@" + pos);
            check(lattice.maxDiffAgainst(lattice) == 0.0D, "self lattice diff must be zero");
        }

        // 2. Parallel CPU batch execution matches fused reference bit-for-bit.
        EmberBatchCoordinator.setBackendMode(EmberComputeBackend.BackendMode.CPU);
        List<CompletableFuture<EmberChunkData>> parFutures =
                EmberBatchCoordinator.computeBatchDirect(profile, testChunks, zoomSeed, false);
        for (int i = 0; i < testChunks.size(); i++) {
            ChunkPos pos = testChunks.get(i);
            EmberChunkData expected = EmberCpuFastPath.computeChunk(profile, pos.x, pos.z, zoomSeed);
            EmberChunkData actual = parFutures.get(i).get(10L, TimeUnit.SECONDS);
            assertChunksIdentical(expected, actual, "parallel_batch@" + pos);
        }

        // 3. Pluggable mock GPU backend executes via SPI and produces bit-identical output.
        AtomicInteger mockCalls = new AtomicInteger();
        EmberComputeBackend mockGpu = new EmberComputeBackend() {
            @Override public String id() { return "mock_gpu_test"; }
            @Override public boolean isAvailable() { return true; }
            @Override public boolean supportsBatching() { return true; }
            @Override public void submitBatch(EmberTerrainProfile p, List<BatchRequest> batch, Executor cpuExec) {
                mockCalls.incrementAndGet();
                cpuExec.execute(() -> {
                    for (BatchRequest req : batch) {
                        EmberLatticePayload lat = EmberCpuFastPath.computeLatticeCpu(p, req.chunkX(), req.chunkZ());
                        req.future().complete(EmberCpuFastPath.assembleChunkFromLattice(
                                p, req.chunkX(), req.chunkZ(), req.biomeZoomSeed(), lat));
                    }
                });
            }
            @Override public void clearProfileCaches() {}
            @Override public String statusSummary() { return "mock_ready"; }
        };
        EmberComputeService.registerGpuBackend(mockGpu);
        EmberBatchCoordinator.setBackendMode(EmberComputeBackend.BackendMode.AUTO);
        check(EmberBatchCoordinator.isGpuBackendActive(), "mock GPU backend should activate in AUTO mode");
        List<CompletableFuture<EmberChunkData>> gpuFutures =
                EmberBatchCoordinator.computeBatchDirect(profile, testChunks, zoomSeed, true);
        for (int i = 0; i < testChunks.size(); i++) {
            ChunkPos pos = testChunks.get(i);
            EmberChunkData expected = EmberCpuFastPath.computeChunk(profile, pos.x, pos.z, zoomSeed);
            EmberChunkData actual = gpuFutures.get(i).get(10L, TimeUnit.SECONDS);
            assertChunksIdentical(expected, actual, "mock_gpu@" + pos);
        }
        check(mockCalls.get() == 1, "mock GPU backend must receive single coalesced batch");

        // 4. Stalled GPU backend watchdog test + consecutive-timeout adaptive slow-GPU trip.
        AtomicInteger timeoutTrips = new AtomicInteger();
        EmberComputeBackend stalledGpu = new EmberComputeBackend() {
            @Override public String id() { return "stalled_gpu_test"; }
            @Override public boolean isAvailable() { return timeoutTrips.get() == 0; }
            @Override public boolean supportsBatching() { return true; }
            @Override public void submitBatch(EmberTerrainProfile p, List<BatchRequest> batch, Executor cpuExec) {
                // Intentionally never completes to verify 30ms urgent watchdog fails over to CPU.
            }
            @Override public void onUrgentTimeoutTrip(String reason) { timeoutTrips.incrementAndGet(); }
            @Override public void resetFaultLatch() { timeoutTrips.set(0); }
            @Override public void clearProfileCaches() {}
            @Override public String statusSummary() { return "stalled"; }
        };
        EmberComputeService.registerGpuBackend(stalledGpu);
        List<CompletableFuture<EmberChunkData>> stalledFutures = new ArrayList<>();
        for (int i = 0; i < EmberBatchCoordinator.MAX_CONSECUTIVE_GPU_TIMEOUTS; i++) {
            stalledFutures.add(EmberBatchCoordinator.computeBatchDirect(
                    profile, List.of(new ChunkPos(7 + i, -4)), zoomSeed, true).get(0));
        }
        for (int i = 0; i < stalledFutures.size(); i++) {
            EmberChunkData rescued = stalledFutures.get(i).get(5L, TimeUnit.SECONDS);
            EmberChunkData refRescued = EmberCpuFastPath.computeChunk(profile, 7 + i, -4, zoomSeed);
            assertChunksIdentical(refRescued, rescued, "watchdog_failover#" + i);
        }
        // Wait briefly for the timer thread to finish recording the 6th consecutive timeout trip.
        long deadlineWaitEnd = System.nanoTime() + TimeUnit.SECONDS.toNanos(2L);
        while (!EmberBatchCoordinator.isGpuSlowTripped() && System.nanoTime() < deadlineWaitEnd) {
            Thread.sleep(5L);
        }
        check(EmberBatchCoordinator.isGpuSlowTripped(), "6 consecutive urgent timeouts must trip slow-GPU latch");
        check(timeoutTrips.get() == 1, "onUrgentTimeoutTrip callback must fire exactly once");
        check(!EmberBatchCoordinator.isGpuBackendActive(), "GPU backend must auto-disable once slow latch trips");
        EmberBatchCoordinator.resetFaultLatches();
        check(!EmberBatchCoordinator.isGpuSlowTripped(), "resetFaultLatches must clear slow-GPU latch");

        // Restore clean state after mock backend tests.
        EmberComputeService.registerGpuBackend(null);
        EmberBatchCoordinator.setBackendMode(EmberComputeBackend.BackendMode.AUTO);
    }

    private static void assertChunksIdentical(EmberChunkData a, EmberChunkData b, String tag) {
        check(Arrays.equals(a.quartBiomesHalo, b.quartBiomesHalo), tag + ": quartBiomesHalo mismatch");
        check(Arrays.equals(a.sectionUniformPalette, b.sectionUniformPalette), tag + ": sectionUniformPalette mismatch");
        check(Arrays.equals(a.sectionNonEmpty, b.sectionNonEmpty), tag + ": sectionNonEmpty mismatch");
        check(Arrays.equals(a.sectionTickingBlock, b.sectionTickingBlock), tag + ": sectionTickingBlock mismatch");
        check(Arrays.equals(a.sectionTickingFluid, b.sectionTickingFluid), tag + ": sectionTickingFluid mismatch");
        check(Arrays.equals(a.worldSurfaceY, b.worldSurfaceY), tag + ": worldSurfaceY mismatch");
        check(Arrays.equals(a.worldSurfacePal, b.worldSurfacePal), tag + ": worldSurfacePal mismatch");
        check(Arrays.equals(a.oceanFloorY, b.oceanFloorY), tag + ": oceanFloorY mismatch");
        check(Arrays.equals(a.oceanFloorPal, b.oceanFloorPal), tag + ": oceanFloorPal mismatch");
        check(Arrays.equals(a.colMoisture, b.colMoisture), tag + ": colMoisture mismatch");
        check(Arrays.equals(a.colRidge, b.colRidge), tag + ": colRidge mismatch");
        check(a.basinActivityMask == b.basinActivityMask, tag + ": basinActivityMask mismatch");
        for (int s = 0; s < EmberTerrainProfile.SECTION_COUNT; s++) {
            check(Arrays.equals(a.sectionBlocks[s], b.sectionBlocks[s]), tag + ": sectionBlocks[" + s + "] mismatch");
        }
    }

    private static void verifyGl43ShaderLayoutContract() {
        check(EmberGl43ShaderSource.OFFSET_LAT_DENSITY == 0, "GL43 latDensity offset");
        check(EmberGl43ShaderSource.OFFSET_LAT_RELIEF == 1625, "GL43 latRelief offset");
        check(EmberGl43ShaderSource.OFFSET_HALO_RIDGE == 1650, "GL43 haloRidge offset");
        check(EmberGl43ShaderSource.OFFSET_HALO_HABITAT == 1686, "GL43 haloHabitat offset");
        check(EmberGl43ShaderSource.OFFSET_COL_MOISTURE == 1722, "GL43 colMoisture offset");
        check(EmberGl43ShaderSource.OFFSET_COL_RIDGE == 1978, "GL43 colRidge offset");
        check(EmberGl43ShaderSource.CHUNK_PAYLOAD_DOUBLES == 2234, "GL43 total payload doubles");

        String pass1 = EmberGl43ShaderSource.COLUMN_COMPUTE_SHADER;
        String pass2 = EmberGl43ShaderSource.DENSITY_COMPUTE_SHADER;
        check(pass1.contains("#version 430 core") && pass2.contains("#version 430 core"), "GLSL 430 header");
        check(pass1.contains("INV_WRAP_SPAN") && pass1.contains("floorMod256(")
                && pass1.contains("evalOctave2D(") && pass1.contains("precise double"), "GLSL pass1 hardening");
        check(!pass1.contains("cc.x <<") && !pass2.contains("cc.x <<"), "no signed-int left shifts on chunkCoords");
        check(pass1.contains("chunkIdx * 2234") && pass2.contains("chunkIdx * 2234"), "GLSL payload stride 2234");
        check(pass1.contains("1625") && pass1.contains("1650") && pass1.contains("1686")
                && pass1.contains("1722") && pass1.contains("1978"), "GLSL pass1 offsets");
        check(pass2.contains("1625u") && pass2.contains("evalNormal3D(2,") && pass2.contains("evalNormal3D(3,")
                && pass2.contains("precise double finalDensity"), "GLSL pass2 density shader");
    }

    private static void verifyProfilerAndCircuitBreaker() {
        EmberWorldgenProfiler.reset();
        EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.BIOMES, 1_500_000L, true);
        EmberWorldgenProfiler.record(EmberWorldgenProfiler.Stage.NOISE, 2_500_000L, true);
        EmberWorldgenProfiler.recordReason(EmberWorldgenProfiler.BypassReason.BASINS_DRY_SKIP);
        check(EmberWorldgenProfiler.calls(EmberWorldgenProfiler.Stage.BIOMES) == 1L, "profiler biome call count");
        check(EmberWorldgenProfiler.reasonCount(EmberWorldgenProfiler.BypassReason.BASINS_DRY_SKIP) == 1L, "profiler reason count");

        EmberComputeService.resetCircuitBreaker();
        check(!EmberComputeService.isCircuitOpen(), "circuit should start closed");
        EmberComputeService.tripCircuit("self_test_fault");
        check(EmberComputeService.isCircuitOpen(), "circuit should open on trip");
        check(!EmberComputeService.isFastPathActive(), "fast path must be inactive while circuit is open");
        EmberComputeService.resetCircuitBreaker();
        check(!EmberComputeService.isCircuitOpen(), "circuit should close on reset");
        check(C2MECompatBridge.recommendedPrecomputeCacheSize() >= 192, "cache sizing valid");
    }

    private static void verifyZeroClientBytecode(Path classesRoot) throws IOException {
        Path computeDir = classesRoot.resolve("com/example/akaishi/forbidden/nether/worldgen/compute");
        check(Files.isDirectory(computeDir), "Missing compiled compute package: " + computeDir);
        List<String> violations = new ArrayList<>();
        int scanned = 0;
        try (Stream<Path> stream = Files.list(computeDir)) {
            for (Path classFile : stream.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                scanned++;
                for (String ref : scanReferences(classFile)) {
                    for (String prefix : FORBIDDEN_CLIENT_PREFIXES) {
                        if (ref.startsWith(prefix)) {
                            violations.add(classFile.getFileName() + " references forbidden client class: " + ref);
                        }
                    }
                }
            }
        }
        check(scanned >= 10, "Expected >= 10 compiled classes in worldgen/compute, found " + scanned);
        check(violations.isEmpty(), "Compute package client bytecode leak:\n  " + String.join("\n  ", violations));
    }

    private static Climate.Parameter parseParam(JsonElement el) {
        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            return Climate.Parameter.span(arr.get(0).getAsFloat(), arr.get(1).getAsFloat());
        }
        return Climate.Parameter.point(el.getAsFloat());
    }

    private static EmberNoiseSnapshots.NormalSnapshot reflectSnapshot(VanillaNormalPair pair) throws Exception {
        Field fMax = PerlinNoise.class.getDeclaredField("maxValue");
        fMax.setAccessible(true);
        return EmberNoiseSnapshots.fromRaw(
                reflectPerlin(pair.first()),
                reflectPerlin(pair.second()),
                pair.valueFactor(),
                fMax.getDouble(pair.first()) * 2.0D * pair.valueFactor());
    }

    private static EmberNoiseSnapshots.PerlinSnapshot reflectPerlin(PerlinNoise perlin) throws Exception {
        Field fLevels = PerlinNoise.class.getDeclaredField("noiseLevels");
        Field fAmps = PerlinNoise.class.getDeclaredField("amplitudes");
        Field fFreq = PerlinNoise.class.getDeclaredField("lowestFreqInputFactor");
        Field fVal = PerlinNoise.class.getDeclaredField("lowestFreqValueFactor");
        Field fPerm = ImprovedNoise.class.getDeclaredField("p");
        fLevels.setAccessible(true);
        fAmps.setAccessible(true);
        fFreq.setAccessible(true);
        fVal.setAccessible(true);
        fPerm.setAccessible(true);

        ImprovedNoise[] levels = (ImprovedNoise[]) fLevels.get(perlin);
        DoubleList amps = (DoubleList) fAmps.get(perlin);
        double freq = fFreq.getDouble(perlin);
        double val = fVal.getDouble(perlin);
        List<EmberNoiseSnapshots.OctaveSnapshot> active = new ArrayList<>();
        for (int i = 0; i < levels.length; i++) {
            if (levels[i] != null) {
                byte[] p = (byte[]) fPerm.get(levels[i]);
                active.add(new EmberNoiseSnapshots.OctaveSnapshot(
                        p, levels[i].xo, levels[i].yo, levels[i].zo, amps.getDouble(i), freq, val));
            }
            freq *= 2.0D;
            val /= 2.0D;
        }
        return new EmberNoiseSnapshots.PerlinSnapshot(active.toArray(EmberNoiseSnapshots.OctaveSnapshot[]::new));
    }

    private static Set<String> scanReferences(Path classFile) throws IOException {
        Set<String> types = new LinkedHashSet<>();
        try (InputStream in = Files.newInputStream(classFile)) {
            ClassReader reader = new ClassReader(in);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                    recordInternal(types, superName);
                    if (interfaces != null) for (String i : interfaces) recordInternal(types, i);
                }
                @Override
                public FieldVisitor visitField(int access, String name, String desc, String sig, Object val) {
                    recordDesc(types, desc);
                    return null;
                }
                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    recordMethodDesc(types, desc);
                    if (ex != null) for (String e : ex) recordInternal(types, e);
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override public void visitTypeInsn(int op, String type) { recordOperand(types, type); }
                        @Override public void visitFieldInsn(int op, String owner, String n, String d) {
                            recordOperand(types, owner);
                            recordDesc(types, d);
                        }
                        @Override public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                            recordOperand(types, owner);
                            recordMethodDesc(types, d);
                        }
                        @Override public void visitInvokeDynamicInsn(String n, String d, Handle bsm, Object... args) {
                            recordMethodDesc(types, d);
                            if (bsm != null) recordOperand(types, bsm.getOwner());
                            if (args != null) {
                                for (Object arg : args) {
                                    if (arg instanceof Type t) recordType(types, t);
                                    else if (arg instanceof Handle h) recordOperand(types, h.getOwner());
                                }
                            }
                        }
                        @Override public void visitLdcInsn(Object val) {
                            if (val instanceof Type t) recordType(types, t);
                        }
                        @Override public void visitTryCatchBlock(Label s, Label e, Label h, String type) {
                            recordInternal(types, type);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return types;
    }

    private static void recordMethodDesc(Set<String> types, String desc) {
        if (desc == null || !desc.startsWith("(")) return;
        Type mt = Type.getMethodType(desc);
        for (Type arg : mt.getArgumentTypes()) recordType(types, arg);
        recordType(types, mt.getReturnType());
    }

    private static void recordDesc(Set<String> types, String desc) {
        if (desc != null && !desc.isEmpty()) recordType(types, Type.getType(desc));
    }

    private static void recordOperand(Set<String> types, String operand) {
        if (operand == null || operand.isEmpty()) return;
        if (operand.startsWith("[")) recordType(types, Type.getType(operand));
        else recordInternal(types, operand);
    }

    private static void recordType(Set<String> types, Type type) {
        if (type == null) return;
        if (type.getSort() == Type.ARRAY) recordType(types, type.getElementType());
        else if (type.getSort() == Type.OBJECT) recordInternal(types, type.getInternalName());
        else if (type.getSort() == Type.METHOD) {
            for (Type arg : type.getArgumentTypes()) recordType(types, arg);
            recordType(types, type.getReturnType());
        }
    }

    private static void recordInternal(Set<String> types, String name) {
        if (name != null && !name.isEmpty()) types.add(name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("EmberComputeSelfTest failed: " + message);
        }
    }
}
