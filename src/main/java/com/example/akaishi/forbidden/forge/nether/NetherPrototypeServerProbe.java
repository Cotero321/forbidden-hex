package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Opt-in dedicated-server save/restart probe, restricted to the named build-directory world. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class NetherPrototypeServerProbe {
    private NetherPrototypeServerProbe() { }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) throws Exception {
        String phase = System.getProperty("forbidden_hex.netherDefaultProbe", "");
        if (!Boolean.getBoolean("forbidden_hex.netherP0Probe") && phase.isEmpty()) return;
        boolean legacy = phase.equals("baseline") || phase.equals("legacy");
        if (!phase.isEmpty() && !legacy && !phase.equals("default")) throw new IllegalStateException("Unknown probe phase");
        var server = event.getServer();
        var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var expectedPath = phase.isEmpty() ? java.nio.file.Path.of("build", "nether-p0-run", "saves", "dual_layer_nether_p0")
                : java.nio.file.Path.of("build", legacy ? "nether-default-legacy-run" : "nether-default-new-run",
                "saves", legacy ? "nether_default_legacy" : "nether_default_new");
        if (!root.endsWith(expectedPath)) {
            throw new IllegalStateException("P0 probe requires its isolated build-directory world: " + root);
        }
        var nether = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        if (!(nether.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator)
                || !(legacy ? generator.stable(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.NETHER)
                    : phase.equals("default") ? NetherWorldgen.isLayered(generator) : generator.stable(NetherWorldgen.P0_SETTINGS))
                || nether.getSeed() != 20261112L) {
            throw new IllegalStateException("P0 probe refused a different generator or seed");
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        int min = 256, max = 0;
        int columns = 0;
        boolean g05 = generator.stable(NetherWorldgen.G05_SETTINGS);
        for (int[] coordinate : new int[][]{{0, 0}, {-1, -1}, {5, -3}}) {
            var chunk = nether.getChunk(coordinate[0], coordinate[1]);
            for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
                int x = coordinate[0] * 16 + dx, z = coordinate[1] * 16 + dz;
                if (!chunk.getBlockState(new BlockPos(x, 127, z)).is(Blocks.BEDROCK)
                        || !chunk.getBlockState(new BlockPos(x, 255, z)).isAir()) {
                    throw new IllegalStateException("Final generated chunk violates roof/sky boundary at " + x + "," + z);
                }
                int height = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, dx, dz) + 1;
                int expectedHeight = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                        nether, nether.getChunkSource().randomState());
                if (!legacy && (height < (g05 ? 135 : 140) || height > (g05 ? 185 : 177))) throw new IllegalStateException("Invalid upper height: " + height);
                if (!legacy && height != expectedHeight) throw new IllegalStateException("Upper ground changed after carvers/features");
                min = Math.min(min, height);
                max = Math.max(max, height);
                var baseColumn = g05 ? generator.getBaseColumn(x, z, nether, nether.getChunkSource().randomState()) : null;
                for (int y = 0; y < 256; y++) {
                    var block = chunk.getBlockState(new BlockPos(x, y, z));
                    if (!legacy && y >= 128 && (!block.getFluidState().isEmpty() || block.is(Blocks.BEDROCK))) {
                        throw new IllegalStateException("Upper fluid/bedrock leak in final chunk");
                    }
                    if (y >= 128 && block.isAir() != (g05 ? baseColumn.getBlock(y).isAir() : legacy || y >= expectedHeight)) {
                        throw new IllegalStateException("Lower carver/feature crossed into P0 upper terrain at " + x + "," + y + "," + z);
                    }
                    // Include properties: axis/states are part of the persistent terrain contract.
                    digest.update(block.toString().getBytes(StandardCharsets.UTF_8));
                    digest.update((byte) 0);
                }
                var biome = nether.getBiome(new BlockPos(x, height, z)).unwrapKey().orElseThrow().location();
                digest.update(biome.toString().getBytes(StandardCharsets.UTF_8));
                columns++;
            }
        }
        String hash = HexFormat.of().formatHex(digest.digest());
        var reportDirectory = root.getParent().getParent();
        var firstFile = reportDirectory.resolve("probe-first.json");
        boolean restarting = Files.exists(firstFile);
        if ((phase.equals("baseline") && restarting) || (phase.equals("legacy") && !restarting)) {
            throw new IllegalStateException("Legacy baseline/restart evidence does not match requested phase");
        }
        if (restarting) {
            var first = JsonParser.parseString(Files.readString(firstFile)).getAsJsonObject();
            if (!hash.equals(first.get("terrain_sha256").getAsString())) {
                throw new IllegalStateException("P0 saved terrain changed after restart");
            }
        }
        if (phase.equals("legacy")) {
            // Outside every baseline chunk and its decoration neighborhood: test newly explored
            // terrain as well as existing saved blocks after the normal preset has changed.
            var fresh = nether.getChunk(73, -41);
            for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
                int x = 73 * 16 + dx, z = -41 * 16 + dz;
                if (!fresh.getBlockState(new BlockPos(x, 127, z)).is(Blocks.BEDROCK)) {
                    throw new IllegalStateException("Legacy fresh chunk lost its original Nether roof");
                }
                for (int y = 128; y < 256; y++) {
                    if (!fresh.getBlockState(new BlockPos(x, y, z)).isAir()) {
                        throw new IllegalStateException("Legacy newly explored chunk switched to upper terrain");
                    }
                }
            }
        }
        server.saveEverything(false, true, true);
        JsonObject result = new JsonObject();
        result.addProperty("stage", restarting ? "restart" : "first_start");
        result.addProperty("default_probe_phase", phase);
        result.addProperty("generator_settings", generator.generatorSettings().unwrapKey().orElseThrow().location().toString());
        result.addProperty("seed", nether.getSeed());
        result.addProperty("columns", columns);
        result.addProperty("surface_first_air_min", min);
        result.addProperty("surface_first_air_max", max);
        result.addProperty("terrain_sha256", hash);
        result.addProperty("absolute_roof_and_open_sky", "pass");
        result.addProperty("upper_fluid_and_bedrock_exclusion", "pass");
        result.addProperty("upper_occupancy_after_carvers_features", "pass");
        result.addProperty("saved", true);
        if (phase.equals("legacy")) result.addProperty("legacy_newly_explored_columns", 256);
        Files.writeString(reportDirectory.resolve(restarting ? "probe-restart.json" : "probe-first.json"),
                new GsonBuilder().setPrettyPrinting().create().toJson(result), StandardCharsets.UTF_8);
        org.slf4j.LoggerFactory.getLogger(NetherPrototypeServerProbe.class).info("NETHER_P0_PROBE_PASS {}", result);
        server.halt(false);
    }
}
