package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.*;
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

/** Explicit task-owned review: overview, hall, then normal input across an internal partition seam. */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID,value=Dist.CLIENT)
public final class NetherPalaceClientReview {
    private static volatile MinecraftServer owner;
    private static volatile boolean positioned;
    private static PalacePrototypeLayout.Plan transform;
    private static int stage,ticks;private static boolean finished;private static Boolean originalPause;
    private NetherPalaceClientReview() { }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event)throws Exception {
        if(!Boolean.getBoolean("forbidden_hex.netherPalaceReview")||event.phase!=TickEvent.Phase.END||finished)return;
        var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        if(server==null||mc.player==null||mc.level==null){if(owner!=null)stop(mc);return;}
        if(!owned(server)||(owner!=null&&owner!=server)){if(owner!=null)stop(mc);return;}
        if(mc.screen!=null||mc.getOverlay()!=null){mc.options.keyUp.setDown(false);return;}
        if(transform==null){
            var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();var report=JsonParser.parseString(Files.readString(root.getParent().getParent().resolve("palace-first.json"))).getAsJsonObject();
            transform=new PalacePrototypeLayout.Plan(report.get("core_x").getAsInt(),report.get("core_z").getAsInt(),report.get("quarter_turns").getAsInt(),0,0);
            owner=server;originalPause=mc.options.pauseOnLostFocus;mc.options.pauseOnLostFocus=false;
            position(mc,server,256,220,420,true,180,34);return;
        }
        if(!positioned||!mc.level.dimension().equals(Level.NETHER))return;
        if(stage==0){if(++ticks<100)return;capture(mc,"overview");stage=1;ticks=0;position(mc,server,64,152,64,false,0,8);return;}
        if(stage==1){if(++ticks<80)return;capture(mc,"hall");stage=2;ticks=0;position(mc,server,116,152,64,false,-90,10);return;}
        if(stage==2){
            if(mc.player.getAbilities().flying){fail(mc,"Unexpected flight on seam route");return;}
            var goal=transform.world(140,152,64);double dx=goal.getX()+.5-mc.player.getX(),dz=goal.getZ()+.5-mc.player.getZ();
            if(dx*dx+dz*dz<.08&&Math.abs(mc.player.getY()-152)<.1){
                mc.options.keyUp.setDown(false);org.slf4j.LoggerFactory.getLogger(NetherPalaceClientReview.class).info("NETHER_G10_WALK_PASS sourceU116to140 cross128=true flying=false position={}",mc.player.position());stage=3;ticks=0;return;
            }
            if(++ticks>600){fail(mc,"Seam walk timed out");return;}
            mc.player.setYRot((float)Math.toDegrees(Math.atan2(-dx,dz)));mc.player.setXRot(10);
            mc.options.keyUp.setDown(true);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);return;
        }
        if(stage==3){if(++ticks<60)return;capture(mc,"seam_walked");stop(mc);org.slf4j.LoggerFactory.getLogger(NetherPalaceClientReview.class).info("NETHER_G10_CLIENT_COMPLETE scenes=3 normalSeamWalk=true");}
    }
    private static void position(Minecraft mc,MinecraftServer server,int u,int y,int v,boolean flying,float yaw,float pitch){
        positioned=false;var pos=transform.world(u,y,v);var id=mc.player.getUUID();var turns=transform.quarterTurns();
        server.execute(()->{if(owner!=server||!owned(server))return;var player=java.util.Objects.requireNonNull(server.getPlayerList().getPlayer(id));var level=java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));
            level.getChunk(pos.getX()>>4,pos.getZ()>>4);player.setGameMode(GameType.CREATIVE);player.teleportTo(level,pos.getX()+.5,pos.getY(),pos.getZ()+.5,yaw+90*turns,pitch);
            player.getAbilities().flying=flying;player.onUpdateAbilities();player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,24000,0,false,false));positioned=true;});
    }
    private static boolean owned(MinecraftServer server){var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();var n=server.getLevel(Level.NETHER);
        return root.endsWith(Path.of("build","nether-g10-run","saves","nether_g10"))&&n!=null&&n.getSeed()==20261112L&&n.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator gen&&gen.stable(NetherWorldgen.G10_SETTINGS)&&gen.getBiomeSource() instanceof PlannedNetherBiomeSource;}
    private static void capture(Minecraft mc,String role){Screenshot.grab(mc.gameDirectory,"g10-"+role+"-"+System.currentTimeMillis()+".png",mc.getMainRenderTarget(),m->org.slf4j.LoggerFactory.getLogger(NetherPalaceClientReview.class).info("NETHER_G10_CAPTURE {} {}",role,m.getString()));}
    private static void fail(Minecraft mc,String reason){org.slf4j.LoggerFactory.getLogger(NetherPalaceClientReview.class).error("NETHER_G10_CLIENT_FAIL {}",reason);stop(mc);}
    private static void stop(Minecraft mc){mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);if(originalPause!=null)mc.options.pauseOnLostFocus=originalPause;owner=null;finished=true;}
}
