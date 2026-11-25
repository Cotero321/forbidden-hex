package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.*;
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

/** Explicit disposable G08 full-pipeline save/restart fixture; no ordinary-server automation. */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID)
public final class NetherSiteServerProbe {
    private NetherSiteServerProbe() { }
    @SubscribeEvent public static void started(ServerStartedEvent event) throws Exception {
        if(!Boolean.getBoolean("forbidden_hex.netherSiteProbe"))return;
        var server=event.getServer();var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.endsWith(Path.of("build","nether-g08-run","saves","nether_g08")),"Unrelated G08 world");
        var level=java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed()==20261112L&&level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator,"Wrong G08 seed/generator");
        var gen=(NoiseBasedChunkGenerator)level.getChunkSource().getGenerator();
        check(gen.stable(NetherWorldgen.G08_SETTINGS)&&gen.getBiomeSource() instanceof PlannedNetherBiomeSource,"Wrong saved G08 profile");
        check(!server.getWorldData().worldGenOptions().generateStructures(),"Fixture must demonstrate structures-off natural terrain");
        var state=level.getChunkSource().randomState();var planner=NetherPlanningContext.forG08(gen,state);
        var plan=planner.palace(0,0);var negative=planner.palace(-1,-1);
        int x=(int)plan.core().minX(),z=(int)plan.core().minZ();
        int[][] points={{x+256,z+256},{x-64,z+256},{x-256,z+256},{x+640,z+256},{x+1024,z+1024},
                {(int)negative.core().minX()+256,(int)negative.core().minZ()+256}};
        var digest=MessageDigest.getInstance("SHA-256");var sites=new JsonArray();int columns=0,occupancy=0;
        var seen=new java.util.HashSet<ChunkPos>();
        for(int i=0;i<points.length;i++) {
            int px=points[i][0],pz=points[i][1];var cp=new ChunkPos(new BlockPos(px,160,pz));
            var chunk=level.getChunk(cp.x,cp.z);
            var entry=new JsonObject();entry.addProperty("role",new String[]{"basin_core","transition","outside_west","outer_boundary","outside_far","negative_basin"}[i]);
            entry.addProperty("x",px);entry.addProperty("z",pz);entry.addProperty("y",level.getHeight(Heightmap.Types.WORLD_SURFACE,px,pz));sites.add(entry);
            check(seen.add(cp),"Duplicate G08 fixture chunk");
            for(int dx=0;dx<16;dx++)for(int dz=0;dz<16;dz++) {
                int bx=cp.getMinBlockX()+dx,bz=cp.getMinBlockZ()+dz;
                check(chunk.getBlockState(new BlockPos(bx,127,bz)).is(Blocks.BEDROCK),"Divider opened before structure commit");
                int top=level.getHeight(Heightmap.Types.WORLD_SURFACE,bx,bz);check(top>=135,"Structures-off basin breached inherited shallow-cave floor");
                var base=(dx%4==0&&dz%4==0)?gen.getBaseColumn(bx,bz,level,state):null;
                for(int y=127;y<256;y++) {
                    var p=new BlockPos(bx,y,bz);var block=chunk.getBlockState(p);
                    if(y>=128)check(block.getFluidState().isEmpty(),"Upper fluid in final G08 world");
                    if(y>=128&&y<135)check(!block.isAir(),"G08 deep floor lost");
                    if(y==255)check(block.isAir(),"G08 second ceiling");
                    if(base!=null&&y>=135)check(base.getBlock(y).isAir()==block.isAir(),"G08 final/noise air occupancy differs");
                    digest.update((bx+","+y+","+bz+":"+BuiltInRegistries.BLOCK.getKey(block.getBlock())+"\n").getBytes(StandardCharsets.UTF_8));
                }
                if(base!=null)occupancy++;columns++;
            }
        }
        var surveys=new JsonArray();int found=0,checked=0;var sampler=NetherSiteSampler.forG08(gen,state,level);
        for(int[] region:new int[][]{{0,0},{-1,0},{0,-1},{1,0}}) {
            for(var candidate:planner.passages(region[0],region[1])) {
                var survey=sampler.passage(candidate);checked++;
                surveys.add(new GsonBuilder().create().toJsonTree(survey));
                if(survey.status()==NetherSiteSampler.Status.GEOMETRY_CANDIDATE)found++;
                if(found>=4)break;
            }
            if(found>=4)break;
        }
        check(found>0,"No geometry candidate in bounded64 survey");
        String hash=HexFormat.of().formatHex(digest.digest());
        var directory=root.getParent().getParent();var first=directory.resolve("site-first.json");var report=new JsonObject();
        report.addProperty("status","PASS");report.addProperty("settings","forbidden_hex:dual_layer_nether_g08_v1");
        report.addProperty("structures_enabled",false);report.addProperty("chunks",seen.size());report.addProperty("columns",columns);
        report.addProperty("occupancy_columns",occupancy);report.addProperty("survey_candidates",checked);report.addProperty("geometry_candidates",found);
        report.addProperty("terrain_digest",hash);report.add("sites",sites);report.add("surveys",surveys);
        boolean restart=Files.exists(first);
        if(restart){var old=JsonParser.parseString(Files.readString(first)).getAsJsonObject();check(old.get("terrain_digest").getAsString().equals(hash)&&old.getAsJsonArray("sites").equals(sites)
                &&old.getAsJsonArray("surveys").equals(surveys),"G08 save/restart terrain/site/survey changed");}
        check(server.saveEverything(false,true,true),"G08 save did not complete");
        report.addProperty("saved",true);
        Files.writeString(directory.resolve(restart?"site-restart.json":"site-first.json"),new GsonBuilder().setPrettyPrinting().create().toJson(report));
        org.slf4j.LoggerFactory.getLogger(NetherSiteServerProbe.class).info("NETHER_G08_SERVER_PASS restart={} columns={} geometry={} digest={}",restart,columns,found,hash);
        server.halt(false);
    }
    private static void check(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
