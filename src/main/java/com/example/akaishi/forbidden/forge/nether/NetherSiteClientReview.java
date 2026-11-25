package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import com.example.akaishi.forbidden.nether.worldgen.PlannedNetherBiomeSource;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.Files;
import java.nio.file.Path;

/** Opt-in G08 review; stays interactive after three views. */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID,value=Dist.CLIENT)
public final class NetherSiteClientReview {
    private static JsonArray sites;private static int scene,ticks;private static boolean positioned,finished;private static volatile boolean ready;
    private static volatile MinecraftServer reviewServer;
    private static Boolean originalPauseOnLostFocus;
    private NetherSiteClientReview() { }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if(!Boolean.getBoolean("forbidden_hex.netherSiteReview")||event.phase!=TickEvent.Phase.END||finished)return;
        var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        if(server==null||mc.player==null||mc.level==null){if(reviewServer!=null)stop(mc);return;}
        if(!owned(server)||(reviewServer!=null&&reviewServer!=server)){if(reviewServer!=null)stop(mc);return;}
        if(mc.getOverlay()!=null)return;
        if(sites==null){var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            var all=JsonParser.parseString(Files.readString(root.getParent().getParent().resolve("site-first.json"))).getAsJsonObject().getAsJsonArray("sites");
            sites=new JsonArray();sites.add(all.get(0));sites.add(all.get(1));sites.add(all.get(5));
            reviewServer=server;originalPauseOnLostFocus=mc.options.pauseOnLostFocus;mc.options.pauseOnLostFocus=false;
        }
        var site=sites.get(scene).getAsJsonObject();int x=site.get("x").getAsInt(),z=site.get("z").getAsInt();double y=site.get("y").getAsDouble()+4;
        if(!positioned){positioned=true;ready=false;ticks=0;var uuid=mc.player.getUUID();server.execute(()->{
            if(reviewServer!=server||mc.getSingleplayerServer()!=server||!owned(server))return;
            var nether=java.util.Objects.requireNonNull(server.getLevel(Level.NETHER));var player=java.util.Objects.requireNonNull(server.getPlayerList().getPlayer(uuid));
            nether.getChunk(x>>4,z>>4);player.setGameMode(GameType.CREATIVE);player.teleportTo(nether,x+.5,y,z+.5,90,30);
            player.getAbilities().flying=true;player.onUpdateAbilities();player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,24000,0,false,false));ready=true;});return;}
        if(!ready||!mc.level.dimension().equals(Level.NETHER)||Math.abs(mc.player.getX()-x-.5)>1||Math.abs(mc.player.getY()-y)>1||Math.abs(mc.player.getZ()-z-.5)>1)return;
        if(++ticks<180)return;String role=site.get("role").getAsString();
        Screenshot.grab(mc.gameDirectory,"g08-"+role+"-"+System.currentTimeMillis()+".png",mc.getMainRenderTarget(),message->org.slf4j.LoggerFactory.getLogger(NetherSiteClientReview.class).info("NETHER_G08_CAPTURE {} {}",role,message.getString()));
        scene++;positioned=false;if(scene==sites.size()){stop(mc);org.slf4j.LoggerFactory.getLogger(NetherSiteClientReview.class).info("NETHER_G08_CLIENT_COMPLETE scenes=3");}
    }
    private static boolean owned(MinecraftServer server){
        var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var nether=server.getLevel(Level.NETHER);
        return root.endsWith(Path.of("build","nether-g08-run","saves","nether_g08"))&&nether!=null&&nether.getSeed()==20261112L
                &&nether.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator gen
                &&gen.stable(NetherWorldgen.G08_SETTINGS)&&gen.getBiomeSource() instanceof PlannedNetherBiomeSource;
    }
    private static void stop(Minecraft mc){
        finished=true;reviewServer=null;ready=false;
        if(originalPauseOnLostFocus!=null){mc.options.pauseOnLostFocus=originalPauseOnLostFocus;originalPauseOnLostFocus=null;}
    }
}
