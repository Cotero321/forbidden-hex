package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.visual.WardVisualEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Explicit developer fixture, never an ordinary casting endpoint. Only in an owned review save.
 * Uses real ServerPlayer hurt + the production journal/network/render path; grants no unlock.
 * World changes are restricted to the opt-in task copy; no automatic exit or camera control.
 */
@Mod.EventBusSubscriber(modid=AkaishiMod.MOD_ID,value=Dist.CLIENT)
public final class ClientWardVisualReview {
    private static Object world;
    private static long last=Long.MIN_VALUE;
    private static int tick;
    private ClientWardVisualReview() {}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(!Boolean.getBoolean("forbidden_hex.wardVisualReview") || event.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.getSingleplayerServer()==null || mc.isPaused())return;
        var server=mc.getSingleplayerServer();
        // Do not allow the property to change arbitrary existing worlds.
        if(!server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toString().contains("FH_Rework_08_Review"))return;
        if(world!=mc.level){world=mc.level;last=Long.MIN_VALUE;tick=0;}
        long now=mc.level.getGameTime();if(now==last)return;last=now;
        int phase=tick++%180;var id=mc.player.getUUID();
        if(phase!=0 && phase!=25 && phase!=55 && phase!=85 && phase!=115 && phase!=145)return;
        server.execute(()->{
            ServerPlayer p=server.getPlayerList().getPlayer(id);if(p==null)return;
            var state=MagicStates.state(p);if(state==null)return;
            long time=ReworkServerSessions.clock(p);
            if(phase==0){
                p.setGameMode(GameType.SURVIVAL);p.setInvulnerable(false);p.getFoodData().setFoodLevel(20);p.setHealth(p.getMaxHealth());
                state.reworkWard().clear();WardVisualEvents.flush(p,state.reworkWard(),Vec3.ZERO);
                state.reworkWard().install(time,ExactValue.of(7),150,time);WardVisualEvents.flush(p,state.reworkWard(),Vec3.ZERO);
            }else{
                p.invulnerableTime=0;
                // Source position ahead of the real player: estimated direction, no invented hit ray.
                var type=p.serverLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                        .getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK);
                var source=new net.minecraft.world.damagesource.DamageSource(type,p.position().add(p.getLookAngle().scale(3)).add(0,1,0));
                p.hurt(source,phase==115?5:1.5f);
            }
            org.slf4j.LoggerFactory.getLogger(ClientWardVisualReview.class).info("FH_WARD_REVIEW phase={} remaining={} end={}",phase,state.reworkWard().peek().remaining(),state.reworkWard().peek().end());
        });
    }
}
