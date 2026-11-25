package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.worldgen.EcologicalNetherBiomeSource;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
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
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/** Explicit isolated full-pipeline G06 fixture. Ordinary servers never execute this code. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class NetherEcologyServerProbe {
    private NetherEcologyServerProbe() { }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) throws Exception {
        if (!Boolean.getBoolean("forbidden_hex.netherEcologyProbe")) return;
        var server = event.getServer();
        var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.endsWith(Path.of("build", "nether-g06-run", "saves", "nether_g06")), "Unrelated G06 probe world");
        var level = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed() == NetherTerrainGameTests.SEED && level.getChunkSource().getGenerator()
                instanceof NoiseBasedChunkGenerator generator && generator.stable(NetherWorldgen.G06_SETTINGS), "Wrong saved G06 generator/seed");
        var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        var state = level.getChunkSource().randomState();
        var sites = NetherEcologyGameTests.sites((EcologicalNetherBiomeSource) generator.getBiomeSource(), state);
        check(sites.size() == 13, "Not all 13 biomes reachable");
        var digest = MessageDigest.getInstance("SHA-256");
        var siteJson = new JsonArray();
        Map<String, Integer> materials = new TreeMap<>();
        java.util.Set<ChunkPos> scanned = new java.util.HashSet<>();
        int columns = 0, occupancyColumns = 0, turfColumns = 0, transitionSoilColumns = 0;
        for (var site : sites.entrySet()) {
            var cp = new ChunkPos(site.getValue());
            var chunk = level.getChunk(cp.x, cp.z); // FULL: surface, carvers, Features and structures have all run.
            int viewX = site.getValue().getX(), viewZ = site.getValue().getZ();
            int viewY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, viewX, viewZ);
            if (site.getValue().getY() < 128) {
                boolean found = false;
                boolean showSilt = site.getKey().endsWith("/rootbound_caves");
                int minimum = showSilt ? -16 : 0, maximum = showSilt ? 32 : 16;
                search: for (int dx = minimum; dx < maximum; dx++) for (int dz = minimum; dz < maximum; dz++) for (int y = 33; y <= 117; y++) {
                    var p = new BlockPos(cp.getMinBlockX() + dx, y, cp.getMinBlockZ() + dz);
                    var floor = level.getBlockState(p.below());
                    if ((!showSilt || floor.is(NetherTerrainBlocks.SOUL_SILT.get()))
                            && floor.isCollisionShapeFullBlock(level, p.below())
                            && level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
                            && level.getBlockState(p.above(2)).isAir() && level.getBlockState(p.offset(0, 1, 4)).isAir()
                            && level.getBiome(p).unwrapKey().orElseThrow().location().toString().equals(site.getKey())) {
                        viewX = p.getX(); viewY = y; viewZ = p.getZ(); found = true; break search;
                    }
                }
                // A biome may occupy a solid column; do not invent a traversable cave at that point.
                check(found, "No safe lower cave viewpoint in selected biome chunk: " + site.getKey());
            }
            var entry = new JsonObject();
            entry.addProperty("role", site.getKey().substring(site.getKey().lastIndexOf('/') + 1).replace(':', '_'));
            entry.addProperty("biome", site.getKey()); entry.addProperty("x", viewX); entry.addProperty("y", viewY); entry.addProperty("z", viewZ);
            entry.addProperty("upper", site.getValue().getY() >= 128); siteJson.add(entry);
            entry.addProperty("actual_biome", level.getBiome(new BlockPos(viewX, viewY, viewZ)).unwrapKey().orElseThrow().location().toString());
            entry.addProperty("floor_block", BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(viewX, viewY - 1, viewZ)).getBlock()).toString());
            check(entry.get("actual_biome").getAsString().equals(site.getKey()), "Viewpoint is in a different biome");
            if (!scanned.add(cp)) continue;
            for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
                int x = cp.getMinBlockX() + dx, z = cp.getMinBlockZ() + dz;
                check(chunk.getBlockState(new BlockPos(x, 127, z)).is(Blocks.BEDROCK), "Y127 divider hole");
                check(chunk.getBlockState(new BlockPos(x, 128, z)).is(NetherTerrainBlocks.CINDERSTONE.get()), "Deep upper cinderstone missing");
                check(chunk.getBlockState(new BlockPos(x, 255, z)).isAir(), "Y255 second ceiling");
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                var topBlock = chunk.getBlockState(new BlockPos(x, top, z));
                if (topBlock.is(NetherTerrainBlocks.ASHEN_TURF.get())) {
                    int soil = 0;
                    while (chunk.getBlockState(new BlockPos(x, top - soil - 1, z)).is(NetherTerrainBlocks.ASH_SOIL.get())) soil++;
                    if (soil < 3 || soil > 6) {
                        var topPos = new BlockPos(x, top, z);
                        boolean biomeEdge = false;
                        for (int dy = 1; dy <= 7; dy++) biomeEdge |= !level.getBiome(topPos).equals(level.getBiome(topPos.below(dy)));
                        check(biomeEdge, "Final non-boundary turf soil thickness: " + soil);
                        transitionSoilColumns++;
                    }
                    turfColumns++;
                }
                var base = (dx % 4 == 0 && dz % 4 == 0) ? generator.getBaseColumn(x, z, level, state) : null;
                if (base != null) occupancyColumns++;
                for (int y = 0; y < 256; y++) {
                    var b = chunk.getBlockState(new BlockPos(x, y, z));
                    if (y >= 128) {
                        check(!b.is(Blocks.BEDROCK) && b.getFluidState().isEmpty(), "Upper fluid/bedrock leak");
                        check(b.isAir() || BuiltInRegistries.BLOCK.getKey(b.getBlock()).getNamespace().equals("forbidden_hex"), "Unexpected upper material: " + b);
                        if (base != null) check(b.isAir() == base.getBlock(y).isAir(), "Final upper occupancy changed after noise");
                    }
                    String id = BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString();
                    if (id.startsWith("forbidden_hex:")) materials.merge(id, 1, Integer::sum);
                    digest.update(b.toString().getBytes(StandardCharsets.UTF_8)); digest.update((byte) 0);
                }
                columns++;
            }
        }
        check(turfColumns > 100, "No final turf/soil coverage");
        String hash = HexFormat.of().formatHex(digest.digest());
        Path out = root.getParent().getParent();
        boolean restart = Files.exists(out.resolve("ecology-first.json"));
        if (restart) {
            var old = JsonParser.parseString(Files.readString(out.resolve("ecology-first.json"))).getAsJsonObject();
            check(old.get("terrain_digest").getAsString().equals(hash) && old.getAsJsonArray("sites").equals(siteJson), "G06 terrain/viewpoints changed after save/restart");
        }
        var report = new JsonObject();
        report.addProperty("status", "pass"); report.addProperty("stage", restart ? "restart" : "first");
        report.addProperty("settings", "forbidden_hex:dual_layer_nether_g06_v1"); report.addProperty("seed", level.getSeed());
        report.addProperty("columns", columns); report.addProperty("occupancy_columns", occupancyColumns); report.addProperty("turf_columns", turfColumns);
        report.addProperty("unique_chunks", scanned.size());
        report.addProperty("soil_columns_at_3d_biome_edges", transitionSoilColumns);
        report.addProperty("terrain_digest", hash); report.add("sites", siteJson);
        report.add("custom_material_counts", new com.google.gson.Gson().toJsonTree(materials));
        Files.writeString(out.resolve(restart ? "ecology-restart.json" : "ecology-first.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report));
        server.saveEverything(false, true, true);
        org.slf4j.LoggerFactory.getLogger(NetherEcologyServerProbe.class).info("NETHER_G06_SERVER_PASS stage={} columns={} hash={}", restart ? "restart" : "first", columns, hash);
        server.halt(false);
    }

    private static void check(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
}
