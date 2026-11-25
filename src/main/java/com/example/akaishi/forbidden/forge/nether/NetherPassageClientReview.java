package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.google.gson.Gson;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Explicit isolated review. One initial teleport; both journeys use ordinary forward input and collision. */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID,value=Dist.CLIENT)
public final class NetherPassageClientReview {
    private static volatile MinecraftServer ownedServer;
    private static T1PassageLayout.Plan plan;
    private static List<T1PassageLayout.Step> route;
    private static int waypoint,stage,ticks,stuck;
    private static double lastX,lastZ;
    private static boolean finished;
    private static volatile boolean teleported;
    private static Boolean originalPause;
    private NetherPassageClientReview() { }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event)throws Exception {
        if(!Boolean.getBoolean("forbidden_hex.netherPassageReview")||event.phase!=TickEvent.Phase.END||finished)return;
        var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        if(server==null||mc.player==null||mc.level==null){if(ownedServer!=null)stop(mc);return;}
        if(!owned(server)||(ownedServer!=null&&ownedServer!=server)){if(ownedServer!=null)stop(mc);return;}
        if(mc.getOverlay()!=null||mc.screen!=null){mc.options.keyUp.setDown(false);return;}
        if(plan==null){
            var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            var report=JsonParser.parseString(Files.readString(root.getParent().getParent().resolve("passage-first.json"))).getAsJsonObject();
            plan=new Gson().fromJson(report.get("plan"),T1PassageLayout.Plan.class);route=new T1PassageLayout(plan).route();
            ownedServer=server;originalPause=mc.options.pauseOnLostFocus;mc.options.pauseOnLostFocus=false;
            var uuid=mc.player.getUUID();server.execute(()->{
                if(ownedServer!=server||!owned(server))return;
                var player=java.util.Objects.requireNonNull(server.getPlayerList().getPlayer(uuid));var level=java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
                var p=plan.lowerExit();level.getChunk(p.getX()>>4,p.getZ()>>4);player.setGameMode(GameType.CREATIVE);
                player.teleportTo(level,p.getX()+.5,p.getY(),p.getZ()+.5,180,10);player.getAbilities().flying=false;player.onUpdateAbilities();
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,24000,0,false,false));teleported=true;
            });return;
        }
        if(!teleported||!mc.level.dimension().equals(Level.NETHER))return;
        if(mc.player.getAbilities().flying){fail(mc,"Flight became active");return;}
        if(stage==0){if(++ticks<80)return;capture(mc,"lower_start");stage=1;waypoint=0;ticks=0;lastX=mc.player.getX();lastZ=mc.player.getZ();return;}
        if(stage==2||stage==4){
            mc.options.keyUp.setDown(false);if(++ticks<60)return;
            capture(mc,stage==2?"upper_walked":"lower_returned");
            if(stage==4){stop(mc);org.slf4j.LoggerFactory.getLogger(NetherPassageClientReview.class).info("NETHER_G09_CLIENT_COMPLETE walkedUp=true walkedDown=true initialTeleports=1");return;}
            var reverse=new ArrayList<>(route);Collections.reverse(reverse);route=List.copyOf(reverse);stage=3;waypoint=0;ticks=0;stuck=0;return;
        }
        if(++ticks>6000){fail(mc,"Walk timeout waypoint="+waypoint);return;}
        while(waypoint<route.size()){
            var p=route.get(waypoint).feet();double dx=p.getX()+.5-mc.player.getX(),dz=p.getZ()+.5-mc.player.getZ();
            if(dx*dx+dz*dz<.075&&Math.abs(mc.player.getY()-p.getY())<.65){waypoint++;continue;}
            mc.player.setYRot((float)Math.toDegrees(Math.atan2(-dx,dz)));mc.player.setXRot(12);
            mc.options.keyUp.setDown(true);mc.options.keyDown.setDown(false);mc.options.keyLeft.setDown(false);mc.options.keyRight.setDown(false);
            mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
            if(Math.hypot(mc.player.getX()-lastX,mc.player.getZ()-lastZ)<.003)stuck++;else stuck=0;
            lastX=mc.player.getX();lastZ=mc.player.getZ();
            if(stuck>200)fail(mc,"Walk blocked at waypoint="+waypoint+" pos="+mc.player.position()+" target="+p);
            return;
        }
        mc.options.keyUp.setDown(false);
        org.slf4j.LoggerFactory.getLogger(NetherPassageClientReview.class).info("NETHER_G09_WALK_PASS direction={} waypoints={} position={} flying={}",stage==1?"up":"down",route.size(),mc.player.position(),mc.player.getAbilities().flying);
        stage=stage==1?2:4;ticks=0;
    }
    private static boolean owned(MinecraftServer server){var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();var n=server.getLevel(Level.NETHER);
        return root.endsWith(Path.of("build","nether-g09-run","saves","nether_g09"))&&n!=null&&n.getSeed()==20261112L
                &&n.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator gen&&gen.stable(NetherWorldgen.G09_SETTINGS)&&gen.getBiomeSource() instanceof PlannedNetherBiomeSource;}
    private static void capture(Minecraft mc,String role){Screenshot.grab(mc.gameDirectory,"g09-"+role+"-"+System.currentTimeMillis()+".png",mc.getMainRenderTarget(),m->org.slf4j.LoggerFactory.getLogger(NetherPassageClientReview.class).info("NETHER_G09_CAPTURE {} {}",role,m.getString()));}
    private static void fail(Minecraft mc,String reason){org.slf4j.LoggerFactory.getLogger(NetherPassageClientReview.class).error("NETHER_G09_CLIENT_FAIL {}",reason);stop(mc);}
    private static void stop(Minecraft mc){mc.options.keyUp.setDown(false);mc.options.keyDown.setDown(false);mc.options.keyLeft.setDown(false);mc.options.keyRight.setDown(false);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        if(originalPause!=null){mc.options.pauseOnLostFocus=originalPause;originalPause=null;}ownedServer=null;finished=true;}
}
