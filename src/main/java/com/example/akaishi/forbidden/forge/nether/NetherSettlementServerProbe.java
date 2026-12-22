package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Explicit disposable fixture: natural FULL starts, persistence and bounded timings. Never runs in normal play. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class NetherSettlementServerProbe {
    private NetherSettlementServerProbe() { }

    @SubscribeEvent public static void started(ServerStartedEvent event) throws Exception {
        if (!Boolean.getBoolean("forbidden_hex.netherSettlementProbe")) return;
        var server = event.getServer();
        var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.toString().contains("nether-settlement-snapshot-v") && root.endsWith(Path.of("run", "saves", "nether_g14")), "Unrelated settlement fixture");
        var level = java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed() == 20261112L && server.getWorldData().worldGenOptions().generateStructures(), "Wrong fixture options");
        check(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator, "Wrong generator");
        var gen = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        check(gen.stable(NetherWorldgen.G14_SETTINGS), "Wrong G14 settings");
        var state = level.getChunkSource().randomState();
        var structure = (T1PassageStructure) level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .get(new ResourceLocation("forbidden_hex", "t1_passage_g14"));
        var out = root.getParent().getParent();
        var first = out.resolve("settlement-first.json");
        boolean restart = Files.exists(first);
        var report = new JsonObject();
        var gson = new GsonBuilder().setPrettyPrinting().create();
        var sites = new ArrayList<JsonObject>();
        var coldMillis = new ArrayList<Double>();
        int upper = 0, lower = 0, checkedBlocks = 0;
        long selectionStart = System.nanoTime();
        var fingerprint = MessageDigest.getInstance("SHA-256");
        var attempts = new ArrayList<String>();
        for (int[] region : new int[][]{{0,0},{-1,0},{0,-1},{1,0},{-1,-1},{1,1},{-1,1},{1,-1},{0,1}}) {
            var context = new Structure.GenerationContext(level.registryAccess(), gen, gen.getBiomeSource(), state,
                    level.getStructureManager(), level.getSeed(), new ChunkPos(region[0]*96,region[1]*96), level, structure.biomes()::contains);
            var selected = structure.selection(context);
            if (selected.plan() == null) { attempts.add(region[0]+","+region[1]+":no-shaft"); continue; }
            var p = selected.plan();
            var owner = new ChunkPos(p.x()>>4,p.z()>>4);
            var exact = new Structure.GenerationContext(level.registryAccess(), gen, gen.getBiomeSource(), state,
                    level.getStructureManager(), level.getSeed(), owner, level, structure.biomes()::contains);
            var stub = structure.findValidGenerationPoint(exact).orElseThrow();
            var planned = stub.getPiecesBuilder().build().pieces();
            var buildings = planned.stream().filter(piece -> piece instanceof NetherSettlementPiece)
                    .map(piece -> (NetherSettlementPiece)piece).toList();
            attempts.add(region[0]+","+region[1]+":"+buildings.size()+"-modules");
            if (buildings.isEmpty()) continue;
            var program = new LinkedHashMap<BlockPos,BlockState>();
            program.putAll(new T1PassageLayout(p).blocks());
            for (var piece : buildings) {
                var layout = new NetherSettlementLayout(piece.plan());
                for (var entry : layout.blocks().entrySet()) {
                    var previous = program.putIfAbsent(entry.getKey(),entry.getValue());
                    check(previous == null || previous.equals(entry.getValue()), "Conflicting structure programs at "+entry.getKey());
                }
                if (piece.plan().lower()) lower++; else upper++;
            }
            var chunks = new LinkedHashSet<ChunkPos>();
            program.keySet().stream().map(ChunkPos::new).sorted(Comparator.comparingLong(ChunkPos::toLong)).forEach(chunks::add);
            var reverse = new ArrayList<>(chunks);
            java.util.Collections.reverse(reverse);
            for (var cp : reverse) {
                long before = System.nanoTime();
                level.getChunk(cp.x,cp.z);
                coldMillis.add((System.nanoTime()-before)/1_000_000.0);
            }
            var start = level.getChunk(owner.x,owner.z).getStartForStructure(structure);
            check(start != null && start.isValid() && start.getPieces().size() == planned.size(), "Natural G14 start missing/changed");
            var masks = new java.util.HashMap<ChunkPos,List<NetherEcologyReservations.Mask>>();
            var planner = NetherPlanningContext.forG11(gen,state);
            for (var entry : program.entrySet()) {
                var pos = entry.getKey();
                var actual = level.getBlockState(pos);
                check(actual.getBlock() == entry.getValue().getBlock(), "FULL changed structure "+pos+" expected="+entry.getValue()+" actual="+actual);
                for (var property : entry.getValue().getProperties()) {
                    // Connectivity is recomputed by vanilla neighbors; orientation/material state is fixed.
                    if (property == net.minecraft.world.level.block.StairBlock.SHAPE
                            || actual.getBlock() instanceof net.minecraft.world.level.block.WallBlock) continue;
                    check(actual.getValue(property).equals(entry.getValue().getValue(property)), "FULL changed fixed state "+pos+"/"+property.getName());
                }
                check(actual.getFluidState().isEmpty(), "Fluid entered generated settlement "+pos);
                var cp = new ChunkPos(pos);
                var mask = masks.computeIfAbsent(cp,c -> NetherEcologyReservations.forPieces(planner,c,planned));
                check(mask.stream().anyMatch(m -> m.contains(pos)), "Settlement escaped ecology reservation "+pos);
                fingerprint.update((pos+":"+actual+"\n").getBytes(StandardCharsets.UTF_8));
                checkedBlocks++;
            }
            for (var cp : chunks) check(level.getChunk(cp.x,cp.z).getReferencesForStructure(structure).contains(owner.toLong()), "Missing G14 reference "+cp);
            int collisionSamples = walkCollisionSamples(level,new T1PassageLayout(p));
            int settlementSamples = 0;
            for (var piece : buildings) for (var pos : new NetherSettlementLayout(piece.plan()).route()) {
                check(!level.getBlockState(pos.below()).getCollisionShape(level,pos.below()).isEmpty(), "Final settlement floor missing "+pos);
                check(level.noCollision(new net.minecraft.world.phys.AABB(pos.getX()+.2,pos.getY(),pos.getZ()+.2,
                        pos.getX()+.8,pos.getY()+1.8,pos.getZ()+.8)), "Final settlement route collision "+pos);
                settlementSamples++;
            }
            var barrels = program.entrySet().stream().filter(e -> e.getValue().is(net.minecraft.world.level.block.Blocks.BARREL))
                    .map(java.util.Map.Entry::getKey).sorted(Comparator.comparingLong(BlockPos::asLong)).toList();
            check(!barrels.isEmpty(), "No usable settlement container");
            for (var pos : barrels) {
                check(level.getBlockEntity(pos) instanceof BarrelBlockEntity, "Barrel block entity missing");
                var barrel = (BarrelBlockEntity)level.getBlockEntity(pos);
                if (!restart) { check(barrel.isEmpty(), "New barrel was unexpectedly populated"); barrel.setItem(0,new ItemStack(Items.QUARTZ,7)); barrel.setChanged(); }
                else check(barrel.getItem(0).is(Items.QUARTZ) && barrel.getItem(0).getCount()==7, "Container persisted incorrectly at "+pos);
            }
            var site = new JsonObject();
            site.add("passage",gson.toJsonTree(p)); site.add("modules",gson.toJsonTree(buildings.stream().map(NetherSettlementPiece::plan).toList()));
            site.addProperty("chunks",chunks.size()); site.addProperty("blocks",program.size());
            site.addProperty("shaft_collision_samples",collisionSamples); site.addProperty("settlement_collision_samples",settlementSamples);
            site.add("barrels",gson.toJsonTree(barrels));
            if (buildings.stream().anyMatch(b->b.plan().upper())) {
                // Same +/-44 square as the former blanket mask, generated naturally, never manually planted.
                for (int cz=(p.z()-44)>>4;cz<=(p.z()+44)>>4;cz++)
                    for (int cx=(p.x()-44)>>4;cx<=(p.x()+44)>>4;cx++) level.getChunk(cx,cz);
                int grass = 0, openColumns = 0;
                var ecologyDigest = MessageDigest.getInstance("SHA-256");
                for (int z=p.z()-44;z<=p.z()+44;z++) for (int x=p.x()-44;x<=p.x()+44;x++) {
                    BlockPos top = null;
                    for (int y=255;y>=128;y--) {
                        var at = new BlockPos(x,y,z);
                        if (!level.getBlockState(at).isAir()) { top=at; break; }
                    }
                    if (top==null) continue;
                    var actual = level.getBlockState(top);
                    if (actual.is(com.example.akaishi.forbidden.nether.vegetation.NetherVegetation.ASH_GRASS.get())) {
                        check(!program.containsKey(top),"Grass entered the building or clearance "+top);
                        grass++;
                    }
                    var at = new BlockPos(x,p.upper(),z);
                    var mask = masks.computeIfAbsent(new ChunkPos(at),c->NetherEcologyReservations.forPieces(planner,c,planned));
                    if (mask.stream().noneMatch(m->m.contains(at))) openColumns++;
                    ecologyDigest.update((top+":"+actual+"\n").getBytes(StandardCharsets.UTF_8));
                }
                check(grass>=32 && openColumns>=5000,"Natural village fringe remains bare: grass="+grass+" open="+openColumns);
                site.addProperty("reclaimed_grass",grass);
                site.addProperty("unreserved_columns_in_former_square",openColumns);
                site.addProperty("ecology_digest",HexFormat.of().formatHex(ecologyDigest.digest()));
            }
            sites.add(site);
            if (upper >= 2 && lower >= 1) break;
        }
        report.add("attempts",gson.toJsonTree(attempts));
        report.addProperty("selection_and_generation_seconds",(System.nanoTime()-selectionStart)/1_000_000_000.0);
        report.addProperty("upper_modules",upper); report.addProperty("lower_modules",lower);
        report.addProperty("checked_blocks",checkedBlocks); report.add("sites",gson.toJsonTree(sites));
        report.add("chunk_load_millis",gson.toJsonTree(coldMillis));
        report.addProperty("restart",restart);
        report.addProperty("digest",HexFormat.of().formatHex(fingerprint.digest()));
        // Persist even unsuccessful surveys so a bounded empty search has actionable evidence.
        Files.writeString(out.resolve(restart?"settlement-restart-survey.json":"settlement-first-survey.json"),gson.toJson(report));
        check(upper >= 2 && lower >= 1,"Natural settlement coverage missing: "+attempts);
        if (restart) {
            var previous = JsonParser.parseString(Files.readString(first)).getAsJsonObject();
            check(previous.get("digest").equals(report.get("digest")) && previous.get("sites").equals(report.get("sites")),"G14 start/geometry changed after reload");
        }
        check(server.saveEverything(false,true,true), "G14 save incomplete");
        report.addProperty("status","PASS"); report.addProperty("saved",true);
        report.addProperty("performance_scope","Bounded synchronous FULL chunk loads; first-load vs reload only, not complete G13 tick/frame benchmark");
        Files.writeString(out.resolve(restart?"settlement-restart.json":"settlement-first.json"),gson.toJson(report));
        org.slf4j.LoggerFactory.getLogger(NetherSettlementServerProbe.class).info("NETHER_G14_SERVER_PASS restart={} upper={} lower={} blocks={}",restart,upper,lower,checkedBlocks);
        server.halt(false);
    }
    private static int walkCollisionSamples(net.minecraft.server.level.ServerLevel level, T1PassageLayout layout) {
        int samples = 0;
        var route = layout.route();
        for (int direction : new int[]{1, -1}) for (int lane = -1; lane <= 1; lane++) {
            for (int i = direction > 0 ? 1 : route.size() - 2; direction > 0 ? i < route.size() : i >= 0; i += direction) {
                var a = route.get(i - direction).feet();
                var b = route.get(i).feet();
                int dx = b.getX() - a.getX(), dz = b.getZ() - a.getZ();
                if (dx == 0 && dz == 0) continue;
                double oldFloor = Double.NaN;
                int count = 8 * (Math.abs(dx) + Math.abs(dz));
                for (int step = 0; step <= count; step++) {
                    double f = (double) step / count;
                    double x = a.getX() + .5 + dx * f + (dz != 0 ? lane : 0);
                    double z = a.getZ() + .5 + dz * f + (dx != 0 ? lane : 0);
                    double expected = a.getY() + (b.getY() - a.getY()) * f;
                    double floor = floor(level, x, z, expected);
                    check(Double.isFinite(floor) && floor >= expected - 1.01, "Unsupported collision route x=" + x + " z=" + z);
                    check(Double.isNaN(oldFloor) || Math.abs(floor - oldFloor) <= .6001, "Route requires jumping at " + x + "," + z + " old=" + oldFloor + " new=" + floor);
                    check(level.noCollision(new net.minecraft.world.phys.AABB(x - .3, floor + .001, z - .3, x + .3, floor + 1.801, z + .3)), "Player body blocked at " + x + "," + floor + "," + z);
                    oldFloor = floor;
                    samples++;
                }
            }
        }
        return samples;
    }

    private static double floor(net.minecraft.server.level.ServerLevel level, double x, double z, double expected) {
        double best = Double.NEGATIVE_INFINITY;
        for (int bx = (int) Math.floor(x - .3); bx <= (int) Math.floor(x + .3); bx++)
            for (int bz = (int) Math.floor(z - .3); bz <= (int) Math.floor(z + .3); bz++)
                for (int y = (int) Math.floor(expected) - 2; y <= (int) Math.floor(expected) + 1; y++) {
                    var p = new BlockPos(bx, y, bz);
                    for (var a : level.getBlockState(p).getCollisionShape(level, p).toAabbs()) {
                        if (bx + a.maxX > x - .3 && bx + a.minX < x + .3 && bz + a.maxZ > z - .3 && bz + a.minZ < z + .3 && y + a.maxY <= expected + 1.01)
                            best = Math.max(best, y + a.maxY);
                    }
                }
        return best;
    }

    private static void check(boolean condition,String message) { if (!condition) throw new IllegalStateException(message); }
}
