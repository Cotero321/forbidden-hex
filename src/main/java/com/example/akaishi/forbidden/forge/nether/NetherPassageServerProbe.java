package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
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

/** Explicit isolated G09 full FEATURES/structure references/collision/save fixture. Never active on normal servers. */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID)
public final class NetherPassageServerProbe {
    private NetherPassageServerProbe() { }
    @SubscribeEvent public static void started(ServerStartedEvent event)throws Exception {
        if(!Boolean.getBoolean("forbidden_hex.netherPassageProbe"))return;
        var server=event.getServer();var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.endsWith(Path.of("build","nether-g09-run","saves","nether_g09")),"Unrelated G09 fixture");
        var level=java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed()==20261112L&&server.getWorldData().worldGenOptions().generateStructures(),"Wrong G09 seed/structure flag");
        check(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator,"Wrong generator");
        var gen=(NoiseBasedChunkGenerator)level.getChunkSource().getGenerator();
        check(gen.stable(NetherWorldgen.G09_SETTINGS)&&gen.getBiomeSource() instanceof PlannedNetherBiomeSource,"Wrong G09 profile");
        var structure=(T1PassageStructure)level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(new ResourceLocation("forbidden_hex","t1_passage_g09"));
        var state=level.getChunkSource().randomState();T1PassageStructure.Selection selected=null;
        var rejected=new java.util.ArrayList<String>();
        for(int[] r:new int[][]{{0,0},{-1,0},{0,-1},{1,0},{-1,-1},{1,1},{-1,1},{1,-1},{0,1}}){
            var context=new Structure.GenerationContext(level.registryAccess(),gen,gen.getBiomeSource(),state,level.getStructureManager(),level.getSeed(),new ChunkPos(r[0]*96,r[1]*96),level,structure.biomes()::contains);
            var selection=structure.selection(context);if(selection.plan()!=null){selected=selection;break;}
            rejected.add(r[0]+","+r[1]+":"+selection.rejected());
        }
        check(selected!=null,"No G09 winner in nine bounded regions: "+rejected);
        var p=selected.plan();var layout=new T1PassageLayout(p);var startPos=new ChunkPos(p.x()>>4,p.z()>>4);
        var chunks=layout.blocks().keySet().stream().map(ChunkPos::new).distinct().sorted(java.util.Comparator.comparingLong(ChunkPos::toLong)).toList();
        // Reverse loading exercises real starts/references/FEATURES, not a manual layout paste.
        for(int i=chunks.size()-1;i>=0;i--){var cp=chunks.get(i);level.getChunk(cp.x,cp.z);}
        var start=level.getChunk(startPos.x,startPos.z).getStartForStructure(structure);
        check(start!=null&&start.isValid()&&start.getPieces().size()==1&&start.getPieces().get(0) instanceof T1PassagePiece,"Natural start missing");
        check(((T1PassagePiece)start.getPieces().get(0)).plan().equals(p),"Natural start selection differs");
        var digest=MessageDigest.getInstance("SHA-256");int writes=0,openings=0;
        for(var entry:layout.blocks().entrySet()){
            var pos=entry.getKey();var actual=level.getBlockState(pos);var expected=entry.getValue();
            check(actual.getBlock()==expected.getBlock(),"FEATURES changed T1 block at "+pos+" expected="+expected+" actual="+actual);
            check(actual.getFluidState().isEmpty(),"Fluid in generated passage at "+pos);
            if(expected.getBlock() instanceof StairBlock)check(actual.getValue(StairBlock.FACING)==expected.getValue(StairBlock.FACING),"Stair rotation changed");
            if(pos.getY()==127&&!actual.is(Blocks.BEDROCK))openings++;
            digest.update((pos+":"+BuiltInRegistries.BLOCK.getKey(actual.getBlock())+"\n").getBytes(StandardCharsets.UTF_8));writes++;
        }
        check(openings>0,"Committed piece did not cross bedrock");
        for(var cp:chunks)check(level.getChunk(cp.x,cp.z).getReferencesForStructure(structure).contains(startPos.toLong()),"Missing structure reference "+cp);
        int samples=walkCollisionSamples(level,layout);
        // No program writes means no authorization to open the divider outside the piece's exact mask.
        for(int x=layout.box().minX()-2;x<=layout.box().maxX()+2;x++)for(int z=layout.box().minZ()-2;z<=layout.box().maxZ()+2;z++){
            var pos=new BlockPos(x,127,z);if(!layout.blocks().containsKey(pos))check(level.getBlockState(pos).is(Blocks.BEDROCK),"Unowned divider opening "+pos);
        }
        String hash=HexFormat.of().formatHex(digest.digest());var out=root.getParent().getParent();var first=out.resolve("passage-first.json");boolean restart=Files.exists(first);
        var gson=new GsonBuilder().setPrettyPrinting().create();var report=new JsonObject();
        report.addProperty("status","PASS");report.addProperty("restart",restart);report.addProperty("settings","forbidden_hex:dual_layer_nether_g09_v1");
        report.add("plan",gson.toJsonTree(p));report.addProperty("chunks",chunks.size());report.addProperty("program_blocks",writes);report.addProperty("divider_program_blocks",openings);
        report.addProperty("walk_collision_samples",samples);report.addProperty("block_digest",hash);report.addProperty("survey_computations",structure.surveyComputations());report.addProperty("noise_columns",structure.columnComputations());
        report.addProperty("selection_surveyed",selected.surveyed());report.addProperty("selection_nanos",selected.surveyNanos());report.addProperty("actual_structure_start",true);report.addProperty("references_complete",true);
        if(restart){var old=JsonParser.parseString(Files.readString(first)).getAsJsonObject();check(old.get("block_digest").getAsString().equals(hash)&&old.get("plan").equals(report.get("plan")),"G09 saved start/program changed");}
        check(server.saveEverything(false,true,true),"G09 save incomplete");report.addProperty("saved",true);
        Files.writeString(out.resolve(restart?"passage-restart.json":"passage-first.json"),gson.toJson(report));
        org.slf4j.LoggerFactory.getLogger(NetherPassageServerProbe.class).info("NETHER_G09_SERVER_PASS restart={} chunks={} collisionSamples={} hash={}",restart,chunks.size(),samples,hash);
        server.halt(false);
    }
    public static int walkCollisionSamples(ServerLevel level,T1PassageLayout layout){
        int samples=0;var route=layout.route();
        for(int direction:new int[]{1,-1})for(int lane=-1;lane<=1;lane++){
            for(int i=direction>0?1:route.size()-2;direction>0?i<route.size():i>=0;i+=direction){
                var a=route.get(i-direction).feet();var b=route.get(i).feet();int dx=b.getX()-a.getX(),dz=b.getZ()-a.getZ();
                if(dx==0&&dz==0)continue;
                double oldFloor=Double.NaN;int count=8*(Math.abs(dx)+Math.abs(dz));
                for(int step=0;step<=count;step++){
                    double f=(double)step/count,x=a.getX()+.5+dx*f+(dz!=0?lane:0),z=a.getZ()+.5+dz*f+(dx!=0?lane:0),expected=a.getY()+(b.getY()-a.getY())*f;
                    double floor=floor(level,x,z,expected);
                    check(Double.isFinite(floor)&&floor>=expected-1.01,"Unsupported collision route x="+x+" z="+z);
                    check(Double.isNaN(oldFloor)||Math.abs(floor-oldFloor)<=.6001,"Route requires jumping at "+x+","+z+" old="+oldFloor+" new="+floor);
                    check(level.noCollision(new AABB(x-.3,floor+.001,z-.3,x+.3,floor+1.801,z+.3)),"Player body blocked at "+x+","+floor+","+z);
                    oldFloor=floor;samples++;
                }
            }
        }
        return samples;
    }
    private static double floor(ServerLevel level,double x,double z,double expected){
        double best=Double.NEGATIVE_INFINITY;
        for(int bx=(int)Math.floor(x-.3);bx<=(int)Math.floor(x+.3);bx++)for(int bz=(int)Math.floor(z-.3);bz<=(int)Math.floor(z+.3);bz++)
            for(int y=(int)Math.floor(expected)-2;y<=(int)Math.floor(expected)+1;y++){
                var p=new BlockPos(bx,y,bz);for(var a:level.getBlockState(p).getCollisionShape(level,p).toAabbs()){
                    if(bx+a.maxX>x-.3&&bx+a.minX<x+.3&&bz+a.maxZ>z-.3&&bz+a.minZ<z+.3&&y+a.maxY<=expected+1.01)best=Math.max(best,y+a.maxY);
                }
            }
        return best;
    }
    private static void check(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
