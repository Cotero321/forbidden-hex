package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Explicit isolated FULL 32x32 chunk palace prototype fixture, including all 16 naturally generated starts. */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID)
public final class NetherPalaceServerProbe {
    private NetherPalaceServerProbe() { }
    @SubscribeEvent public static void started(ServerStartedEvent event)throws Exception {
        if(!Boolean.getBoolean("forbidden_hex.netherPalaceProbe"))return;
        // g10 (default, unchanged) or g14: same checks against the profile's own settings, planner and structure.
        String tag=System.getProperty("forbidden_hex.netherPalaceProfile","g10");check(tag.equals("g10")||tag.equals("g14"),"Unknown palace profile "+tag);boolean g14=tag.equals("g14");
        var server=event.getServer();var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.endsWith(g14?Path.of("build","nether-g14-palace-run","saves","nether_g14"):Path.of("build","nether-g10-run","saves","nether_g10")),"Unrelated "+tag+" fixture");
        var level=java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed()==20261112L&&server.getWorldData().worldGenOptions().generateStructures(),"Wrong seed or structures flag");
        check(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator,"Wrong generator");
        var gen=(NoiseBasedChunkGenerator)level.getChunkSource().getGenerator();
        check(gen.stable(g14?NetherWorldgen.G14_SETTINGS:NetherWorldgen.G10_SETTINGS)&&gen.getBiomeSource() instanceof PlannedNetherBiomeSource,"Wrong "+tag+" profile");
        var randomState=level.getChunkSource().randomState();
        var palace=(g14?NetherPlanningContext.forG11(gen,randomState):NetherPlanningContext.forG10(gen,randomState)).palace(0,0);
        check(palace.partitions().size()==16,"No complete palace plan");int coreX=(int)palace.core().minX(),coreZ=(int)palace.core().minZ();
        var structure=level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(new ResourceLocation("forbidden_hex","palace_partition_"+tag));
        // Reverse checkerboard generation forces references and split boundary writes, rather than manual pasting.
        for(int parity=1;parity>=0;parity--)for(int z=31;z>=0;z--)for(int x=31;x>=0;x--)if(((x+z)&1)==parity){
            level.getChunk((coreX>>4)+x,(coreZ>>4)+z);
            if(x==0)org.slf4j.LoggerFactory.getLogger(NetherPalaceServerProbe.class).info("NETHER_G10_PROGRESS parity={} row={}",parity,z);
        }
        var digest=MessageDigest.getInstance("SHA-256");long[] writes={0};int starts=0,references=0,divider=0;
        java.util.Set<Integer> layouts=new java.util.HashSet<>();
        for(var part:palace.partitions()){
            var p=new PalacePrototypeLayout.Plan(coreX,coreZ,palace.quarterTurns(),part.gridX(),part.gridZ());
            var cp=new ChunkPos(part.startX()>>4,part.startZ()>>4);var start=level.getChunk(cp.x,cp.z).getStartForStructure(structure);
            check(start!=null&&start.isValid()&&start.getPieces().size()==1&&start.getPieces().get(0) instanceof PalacePartitionPiece,"Missing natural partition start "+part.id());
            var piece=(PalacePartitionPiece)start.getPieces().get(0);
            check(piece.plan().equals(p),"Saved partition plan changed");starts++;layouts.add(piece.layout());
            for(int z=0;z<8;z++)for(int x=0;x<8;x++){
                var chunk=level.getChunk((p.minX()>>4)+x,(p.minZ()>>4)+z);check(chunk.getReferencesForStructure(structure).contains(cp.toLong()),"Missing partition reference");references++;
                // Chunk corners protect the divider independently of the upper-level write mask.
                check(level.getBlockState(new BlockPos(((p.minX()>>4)+x)<<4,127,((p.minZ()>>4)+z)<<4)).is(Blocks.BEDROCK),"Divider changed");divider++;
            }
            java.util.function.BiConsumer<BlockPos,net.minecraft.world.level.block.state.BlockState> verify=(pos,expected)->{
                var actual=level.getBlockState(pos);check(actual.equals(expected),"Natural program state differs at "+pos+" expected="+expected+" actual="+actual);
                check(actual.getFluidState().isEmpty(),"Fluid in palace");
                digest.update((pos+":"+actual+"\n").getBytes(StandardCharsets.UTF_8));writes[0]++;
            };
            // 分块按自己落盘的版本核对：1 = G10 传输原型，2 = 精修王庭蓝图
            if(piece.layout()==PalacePartitionPiece.BLUEPRINT)com.example.akaishi.forbidden.nether.worldgen.PalaceBlueprint.get().visit(p,p.box(),verify);
            else new PalacePrototypeLayout(p).visit(p.box(),verify);
        }
        check(layouts.size()==1,"Mixed palace layouts in one palace: "+layouts);
        boolean blueprint=layouts.contains(PalacePartitionPiece.BLUEPRINT);
        int routeSamples=0;
        var transform=new PalacePrototypeLayout.Plan(coreX,coreZ,palace.quarterTurns(),0,0);
        // 原型道路网只存在于版本 1；蓝图的通行另由王座殿几何与实机验收负责
        if(!blueprint)for(int line:new int[]{8,64,192,256,320,448,503})for(int i=8;i<=503;i++)for(boolean horizontal:new boolean[]{true,false})for(int lane=-1;lane<=1;lane++){
            var p=transform.world(horizontal?i:line+lane,152,horizontal?line+lane:i);
            check(level.getBlockState(p.below()).isSolid(),"Unsupported internal route "+p);
            check(level.noCollision(new AABB(p.getX()+.2,152.001,p.getZ()+.2,p.getX()+.8,153.801,p.getZ()+.8)),"Blocked internal route "+p);routeSamples++;
        }
        String hash=HexFormat.of().formatHex(digest.digest());var gson=new GsonBuilder().setPrettyPrinting().create();var report=new JsonObject();
        report.addProperty("status","PASS");report.addProperty("settings","forbidden_hex:dual_layer_nether_"+tag+"_v1");report.addProperty("core_x",coreX);report.addProperty("core_z",coreZ);report.addProperty("quarter_turns",palace.quarterTurns());
        report.addProperty("full_chunks",1024);report.addProperty("natural_starts",starts);report.addProperty("partition_references",references);report.addProperty("program_states",writes[0]);report.addProperty("block_state_digest",hash);
        report.addProperty("divider_samples",divider);report.addProperty("internal_route_collision_samples",routeSamples);report.addProperty("real_palace_template",blueprint);
        var out=root.getParent().getParent();var first=out.resolve("palace-first.json");boolean restart=Files.exists(first);report.addProperty("restart",restart);
        if(restart){var old=JsonParser.parseString(Files.readString(first)).getAsJsonObject();check(old.get("block_state_digest").getAsString().equals(hash)&&old.get("core_x").getAsInt()==coreX&&old.get("core_z").getAsInt()==coreZ&&old.get("quarter_turns").getAsInt()==palace.quarterTurns(),"Saved palace changed");}
        check(server.saveEverything(false,true,true),"G10 save incomplete");report.addProperty("saved",true);
        Files.writeString(out.resolve(restart?"palace-restart.json":"palace-first.json"),gson.toJson(report));
        org.slf4j.LoggerFactory.getLogger(NetherPalaceServerProbe.class).info("NETHER_{}_SERVER_PASS restart={} starts={} fullChunks=1024 states={} collision={} hash={}",tag.toUpperCase(java.util.Locale.ROOT),restart,starts,writes[0],routeSamples,hash);
        server.halt(false);
    }
    private static void check(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
