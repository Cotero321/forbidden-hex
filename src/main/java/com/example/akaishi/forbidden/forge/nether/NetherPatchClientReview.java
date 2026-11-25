package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.brewing.BrewingPlants;
import com.example.akaishi.forbidden.nether.worldgen.LayeredNetherPatchFeature;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Explicit fixture-only camera placements, then an ordinary interactive client until manually closed. */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID,value=Dist.CLIENT)
public final class NetherPatchClientReview {
    private static volatile MinecraftServer owner;
    private static volatile boolean positioned;
    private static JsonArray samples;
    private static int scene,ticks;
    private static boolean finished;
    private static Boolean originalPause;
    private NetherPatchClientReview() { }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if(!Boolean.getBoolean("forbidden_hex.netherPatchReview")||event.phase!=TickEvent.Phase.END||finished)return;
        var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        if(server==null||mc.level==null||mc.player==null){if(owner!=null)stop(mc);return;}
        if(!owned(server)||(owner!=null&&owner!=server)){if(owner!=null)stop(mc);return;}
        if(mc.screen!=null||mc.getOverlay()!=null)return;
        if(samples==null){
            owner=server;originalPause=mc.options.pauseOnLostFocus;mc.options.pauseOnLostFocus=false;
            var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            var all=JsonParser.parseString(Files.readString(root.getParent().getParent().resolve("patch-first.json"))).getAsJsonObject().getAsJsonArray("samples");
            samples=new JsonArray();
            var gen=(NoiseBasedChunkGenerator)java.util.Objects.requireNonNull(server.getLevel(Level.NETHER)).getChunkSource().getGenerator();
            var kinds=gen.stable(com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.G11D_SETTINGS)
                    ? List.of("duskroot_log","duskroot_foliage","ash_grass","soul_bell","sulfur_bloom","hanging_roots","thin_ash_layer","scree_rubble","dark_crust_lichen","dry_grass_tuft")
                    : gen.stable(com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.G11C_SETTINGS)
                    ? List.of("duskroot_log","duskroot_foliage","ash_grass","soul_bell","sulfur_bloom","hanging_roots")
                    : List.of("hanging_roots","brown_mushroom","sulfur_ore","quartz_ore","nether_gold_ore");
            for(String kind:kinds){
                for(var element:all)if(element.getAsJsonObject().get("kind").getAsString().equals(kind))samples.add(element);
            }
            if(samples.size()!=kinds.size())throw new IllegalStateException("Missing G11 scenes: expected "+kinds.size()+" got "+samples.size());
            position(mc,server);return;
        }
        if(!positioned||!mc.level.dimension().equals(Level.NETHER))return;
        if(++ticks<100)return;
        String kind=samples.get(scene).getAsJsonObject().get("kind").getAsString();
        Screenshot.grab(mc.gameDirectory,"g11-"+kind+"-"+System.currentTimeMillis()+".png",mc.getMainRenderTarget(),message->
                org.slf4j.LoggerFactory.getLogger(NetherPatchClientReview.class).info("NETHER_G11_CAPTURE {} {}",kind,message.getString()));
        scene++;ticks=0;
        if(scene==samples.size()){
            stop(mc);org.slf4j.LoggerFactory.getLogger(NetherPatchClientReview.class).info("NETHER_G11_CLIENT_COMPLETE scenes={} interactive=true",samples.size());
        } else position(mc,server);
    }

    private static void position(Minecraft mc,MinecraftServer server){
        positioned=false;var sample=samples.get(scene).getAsJsonObject();var id=mc.player.getUUID();
        var target=new BlockPos(sample.get("x").getAsInt(),sample.get("y").getAsInt(),sample.get("z").getAsInt());
        boolean ceiling=sample.get("kind").getAsString().equals("hanging_roots");
        server.execute(()->{
            if(owner!=server||!owned(server))return;
            var level=java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));var player=java.util.Objects.requireNonNull(server.getPlayerList().getPlayer(id));
            level.getChunk(target.getX()>>4,target.getZ()>>4);
            double[] camera=null;
            for(int r:new int[]{2,3,4})for(int[] direction:new int[][]{{0,1},{1,0},{0,-1},{-1,0}}){
                double x=target.getX()+.5+direction[0]*r,z=target.getZ()+.5+direction[1]*r,y=target.getY()+(ceiling?-3:0)+.05;
                if(camera==null&&level.noCollision(new AABB(x-.3,y,z-.3,x+.3,y+1.8,z+.3)))camera=new double[]{x,y,z};
            }
            if(camera==null)throw new IllegalStateException("No natural collision-free G11 camera "+target);
            double dx=target.getX()+.5-camera[0],dz=target.getZ()+.5-camera[2],dy=target.getY()+.4-(camera[1]+1.62);
            float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz)),pitch=(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz)));
            player.setGameMode(GameType.CREATIVE);player.teleportTo(level,camera[0],camera[1],camera[2],yaw,pitch);
            player.getAbilities().flying=true;player.onUpdateAbilities();player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,24000,0,false,false));
            int slot=0;for(String herb:List.of("hellroot","parasitic_vine","ember_moss","glint_weed"))player.getInventory().setItem(slot++,new ItemStack(BrewingPlants.seed(herb),16));
            player.inventoryMenu.broadcastChanges();positioned=true;
            org.slf4j.LoggerFactory.getLogger(NetherPatchClientReview.class).info("NETHER_G11_CAMERA kind={} target={} camera={},{},{}",sample.get("kind").getAsString(),target,camera[0],camera[1],camera[2]);
        });
    }
    private static boolean owned(MinecraftServer server){var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();var n=server.getLevel(Level.NETHER);
        return root.endsWith(Path.of("build","nether-g11-run","saves","nether_g11"))&&n!=null&&n.getSeed()==20261112L&&n.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator gen&&LayeredNetherPatchFeature.supports(gen);}
    private static void stop(Minecraft mc){if(originalPause!=null)mc.options.pauseOnLostFocus=originalPause;owner=null;finished=true;}
}
