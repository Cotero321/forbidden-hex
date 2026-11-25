package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** Explicit full-pipeline fixture, never active in ordinary play. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class NetherTerrainServerProbe {
    private NetherTerrainServerProbe() { }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) throws Exception {
        if (!Boolean.getBoolean("forbidden_hex.netherTerrainProbe")) return;
        var server = event.getServer();
        Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.endsWith(Path.of("build", "nether-g05-run", "saves", "nether_g05")), "Unrelated G05 fixture");
        ServerLevel level = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed() == NetherTerrainGameTests.SEED && level.getChunkSource().getGenerator()
                instanceof NoiseBasedChunkGenerator gen && gen.stable(NetherWorldgen.G05_SETTINGS), "Wrong saved G05 generator/seed");
        var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        var state = level.getChunkSource().randomState();
        Map<String, BlockPos> sites = new LinkedHashMap<>();
        for (int x = -2048; x <= 2048; x += 64) for (int z = -2048; z <= 2048; z += 64) {
            var context = new DensityFunction.SinglePointContext(x, 160, z);
            double c = state.router().continents().compute(context), e = state.router().erosion().compute(context);
            double h = state.router().depth().compute(context), drop = state.router().ridges().compute(context);
            var pos = new BlockPos(x, (int) h, z);
            if (c < -.2 && e < .3 && drop < .1) sites.putIfAbsent("plain", pos);
            if (c > .45 && e < .3 && drop < .1) sites.putIfAbsent("hill", pos);
            if (e > .7 && drop < .1) sites.putIfAbsent("table", pos);
            if (drop > 4 && h < 160) sites.putIfAbsent("valley", pos);
        }
        var walk = java.util.Objects.requireNonNull(NetherTerrainGameTests.findWalkableEntrance(generator, state,
                pos -> level.getChunk(pos.x, pos.z)), "No walking entrance fixture");
        sites.put("cave", walk.path().get(walk.path().size() - 1));
        sites.put("entrance", walk.mouth());
        check(sites.size() == 6, "Missing landscape fixture");
        var digest = MessageDigest.getInstance("SHA-256");
        var siteJson = new JsonArray();
        int columns = 0, cavityCells = 0, roofColumns = 0, minimumRoof = 256, min = 256, max = 0;
        var caveRunHistogram = new java.util.TreeMap<Integer, Integer>();
        var widthHistogram = new java.util.TreeMap<Integer, Integer>();
        int floorClippedRuns = 0;
        double error = 0;
        for (var entry : sites.entrySet()) {
            ChunkPos pos = new ChunkPos(entry.getValue());
            var chunk = level.getChunk(pos.x, pos.z);
            var site = new JsonObject();
            site.addProperty("role", entry.getKey());
            site.addProperty("x", entry.getValue().getX());
            site.addProperty("z", entry.getValue().getZ());
            site.addProperty("fixture_y", entry.getValue().getY());
            if (entry.getKey().equals("cave")) {
                var last = walk.path().get(walk.path().size() - 1);
                var previous = walk.path().get(walk.path().size() - 2);
                site.addProperty("yaw", Math.toDegrees(Math.atan2(last.getX() - previous.getX(), previous.getZ() - last.getZ())));
            }
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, entry.getValue().getX(), entry.getValue().getZ());
            site.addProperty("ground_y", ground);
            siteJson.add(site);
            for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
                int x = pos.getMinBlockX() + dx, z = pos.getMinBlockZ() + dz;
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, dx, dz) + 1;
                var base = generator.getBaseColumn(x, z, level, state);
                check(top == generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, state), "Feature/carver changed G05 surface");
                check(top >= 135 && top <= 185, "Surface outside G05 limits");
                check(chunk.getBlockState(new BlockPos(x, 127, z)).is(Blocks.BEDROCK), "Roof breached");
                check(chunk.getBlockState(new BlockPos(x, 255, z)).isAir(), "Second ceiling");
                min = Math.min(min, top); max = Math.max(max, top);
                int highestCave = -1, lowestCave = -1, run = 0;
                for (int y = 0; y < 256; y++) {
                    var b = chunk.getBlockState(new BlockPos(x, y, z));
                    if (y >= 128) {
                        check(b.isAir() == base.getBlock(y).isAir(), "Lower carver/feature changed upper occupancy");
                        check(b.getFluidState().isEmpty() && !b.is(Blocks.BEDROCK), "Upper fluid/bedrock leak");
                        if (y < 135) check(!b.isAir(), "Shallow cave floor guard breached");
                    }
                    if (y >= 135 && y < top && b.isAir()) {
                        cavityCells++; highestCave = y; if (lowestCave < 0) lowestCave = y; run++;
                    }
                    else if (run > 0) { caveRunHistogram.merge(run, 1, Integer::sum); run = 0; }
                    digest.update(b.toString().getBytes(StandardCharsets.UTF_8)); digest.update((byte) 0);
                }
                if (!NetherTerrainGameTests.entranceAllowed(state, x, z)) {
                    error = Math.max(error, Math.abs(top - state.router().depth().compute(new DensityFunction.SinglePointContext(x, 160, z))));
                    if (highestCave >= 0) {
                        int roof = top - highestCave - 1;
                        check(roof >= 3, "Final ordinary cave roof thinner than three blocks");
                        minimumRoof = Math.min(minimumRoof, roof); roofColumns++;
                        if (lowestCave == 135) floorClippedRuns++;
                        if (highestCave - lowestCave >= 1) {
                            // Bounded axis cross-section through the second air block, not tunnel length.
                            int sampleY = lowestCave + 1;
                            int spanX = 1, spanZ = 1;
                            for (int sign : new int[]{-1, 1}) {
                                for (int distance = 1; distance <= 8; distance++) {
                                    var p = new BlockPos(x + sign * distance, sampleY, z);
                                    level.getChunk(p.getX() >> 4, p.getZ() >> 4);
                                    if (!level.getBlockState(p).isAir()) break;
                                    spanX++;
                                }
                                for (int distance = 1; distance <= 8; distance++) {
                                    var p = new BlockPos(x, sampleY, z + sign * distance);
                                    level.getChunk(p.getX() >> 4, p.getZ() >> 4);
                                    if (!level.getBlockState(p).isAir()) break;
                                    spanZ++;
                                }
                            }
                            widthHistogram.merge(Math.min(spanX, spanZ), 1, Integer::sum);
                        }
                    }
                }
                columns++;
            }
        }
        check(cavityCells > 0 && roofColumns > 0, "Caves/roof never tested");
        var walkJson = new JsonArray();
        for (BlockPos p : walk.path()) {
            // Repeat against the final FEATURES-complete world, including real floor materials.
            level.getChunk(p.getX() >> 4, p.getZ() >> 4);
            check(level.getBlockState(p.below()).isSolidRender(level, p.below())
                    && level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir(), "Final walk lacks support/headroom");
            var node = new JsonArray(); node.add(p.getX()); node.add(p.getY()); node.add(p.getZ()); walkJson.add(node);
        }
        Path output = root.getParent().getParent();
        Path first = output.resolve("terrain-first.json");
        boolean restart = Files.exists(first);
        String hash = HexFormat.of().formatHex(digest.digest());
        if (restart) check(hash.equals(JsonParser.parseString(Files.readString(first)).getAsJsonObject().get("terrain_sha256").getAsString()), "Saved terrain changed");
        var result = new JsonObject();
        result.addProperty("stage", restart ? "restart" : "first");
        result.addProperty("settings", generator.generatorSettings().unwrapKey().orElseThrow().location().toString());
        result.addProperty("columns", columns);
        result.addProperty("cavity_air_cells", cavityCells);
        result.addProperty("ordinary_cave_roof_columns", roofColumns);
        result.addProperty("minimum_ordinary_roof_thickness", minimumRoof);
        result.addProperty("first_air_min", min); result.addProperty("first_air_max", max);
        result.addProperty("raw_height_first_air_max_error", error);
        result.addProperty("terrain_sha256", hash);
        result.add("sites", siteJson);
        result.add("supported_surface_to_cave_walk", walkJson);
        result.add("cave_vertical_run_histogram", new GsonBuilder().create().toJsonTree(caveRunHistogram));
        result.add("ordinary_cave_axis_cross_section_histogram", new GsonBuilder().create().toJsonTree(widthHistogram));
        result.addProperty("floor_y135_clipped_cave_columns", floorClippedRuns);
        result.addProperty("upper_final_occupancy_floor_roof_fluid", "pass");
        server.saveEverything(false, true, true);
        Files.writeString(output.resolve(restart ? "terrain-restart.json" : "terrain-first.json"),
                new GsonBuilder().setPrettyPrinting().create().toJson(result), StandardCharsets.UTF_8);
        org.slf4j.LoggerFactory.getLogger(NetherTerrainServerProbe.class).info("NETHER_G05_SERVER_PASS {}", result);
        server.halt(false);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
