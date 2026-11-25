package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.visual.*;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.*;

/** Real native damage and actual S2C payload encoding; only outbound transport is stubbed. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkWardVisualGameTests {
    private static final class Rig implements AutoCloseable {
        final ServerPlayer player;final List<WardVisualEvent> events=new ArrayList<>();
        boolean failSend;
        Rig(GameTestHelper h) {
            player=new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"ward-visual"));
            player.connection=new ServerGamePacketListenerImpl(player.getServer(),new Connection(PacketFlow.SERVERBOUND),player){
                @Override public void send(Packet<?> packet){capture(packet);}
                @Override public void send(Packet<?> packet,PacketSendListener listener){capture(packet);}
            };
            BlockPos anchor=h.absolutePos(new BlockPos(1,2,1));
            int y=Math.max(anchor.getY()+32,h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,anchor.getX(),anchor.getZ())+4);
            player.moveTo(Vec3.atBottomCenterOf(new BlockPos(anchor.getX(),y,anchor.getZ())));player.setNoGravity(true);
            for(int i=0;i<61;i++)player.tick();
            player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);player.setHealth(100);player.invulnerableTime=0;
            h.assertTrue(player.hurt(player.damageSources().generic(),.25f)&&player.getHealth()<100,"Native fixture cannot take damage");
            player.setHealth(100);player.invulnerableTime=0;
            h.getLevel().addNewPlayer(player);
        }
        private void capture(Packet<?> packet) {
            if(!(packet instanceof ClientboundCustomPayloadPacket p)
                    || !p.getIdentifier().equals(new net.minecraft.resources.ResourceLocation("architectury","network")))return;
            FriendlyByteBuf copy=new FriendlyByteBuf(p.getData().copy());
            try{
                // Architectury Forge envelopes the logical channel inside architectury:network.
                if(!copy.readResourceLocation().equals(WardVisualEvents.CHANNEL))return;
                if(failSend)throw new IllegalStateException("intentional ward transport failure");
                var e=WardVisualEvent.read(copy);if(e.owner().equals(player.getUUID()))events.add(e);
            }
            finally{copy.release();}
        }
        ReworkPersonalWard ward(){return MagicStates.state(player).reworkWard();}
        long now(){return ReworkServerSessions.clock(player);}
        void install(){ward().install(1,ExactValue.of(5),80,now());WardVisualEvents.flush(player,ward(),Vec3.ZERO);events.clear();}
        void hit(float damage){player.invulnerableTime=0;player.hurt(player.damageSources().generic(),damage);}
        public void close(){player.discard();}
    }
    private ReworkWardVisualGameTests() {}
    @GameTest(template="brewing_empty")
    public static void ward_visual_protocol_roundtrip_preserves_state_and_hit_age(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            var e=event(r,WardVisualEvent.Kind.HIT,3,.5f,true);
            FriendlyByteBuf bytes=new FriendlyByteBuf(Unpooled.buffer());
            try{e.write(bytes);var decoded=WardVisualEvent.read(bytes);h.assertTrue(decoded.equals(e)&&bytes.readableBytes()==0,"Ward protocol changed data");}
            finally{bytes.release();}h.succeed();
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_illegal_payload_rejected(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            int rejected=0;
            for(float ratio:new float[]{Float.NaN,Float.POSITIVE_INFINITY,-1,1.1f}) {
                try{event(r,WardVisualEvent.Kind.HIT,0,ratio,true);}catch(IllegalArgumentException expected){rejected++;}
            }
            try{event(r,WardVisualEvent.Kind.HIT,15,.5f,true);}catch(IllegalArgumentException expected){rejected++;}
            h.assertTrue(rejected==5,"Invalid ward packet accepted");h.succeed();
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_native_absorption_publishes_exactly_one_hit_and_terminal(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            r.install();r.hit(2);
            h.assertTrue(r.events.size()==1&&r.events.get(0).kind()==WardVisualEvent.Kind.HIT
                    &&Math.abs(r.events.get(0).remainingRatio()-.6f)<.0001f&&r.events.get(0).active(),"Partial native hit feedback missing/replayed");
            h.assertTrue(r.player.getHealth()==100&&r.ward().peek().remaining().equals(ExactValue.of(3)),"Feedback altered absorption");
            r.events.clear();r.hit(8);
            h.assertTrue(r.events.size()==1&&r.events.get(0).kind()==WardVisualEvent.Kind.HIT&&!r.events.get(0).active(),"Exhaustion double-burst or missing terminal");
            r.events.clear();r.hit(1);h.assertTrue(r.events.isEmpty()&&r.player.getHealth()==94,"Exhausted shield re-hit/changed health");h.succeed();
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_cancelled_final_damage_has_no_hit(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            r.install();Consumer<LivingDamageEvent> listener=e->{if(e.getEntity()==r.player)e.setCanceled(true);};
            try{MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,listener);r.hit(3);
                h.assertTrue(r.events.isEmpty()&&r.ward().peek().remaining().equals(ExactValue.of(5)),"Cancelled hit produced absorption feedback");h.succeed();
            }finally{MinecraftForge.EVENT_BUS.unregister(listener);}
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_nested_hits_have_increasing_revision_and_conserved_used(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            r.install();boolean[] nested={false};Consumer<LivingDamageEvent> listener=e->{if(e.getEntity()==r.player&&!nested[0]){nested[0]=true;r.hit(2);}};
            try{MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,listener);r.hit(7);
                h.assertTrue(r.events.size()==2&&r.events.get(0).revision()<r.events.get(1).revision()
                        &&Math.abs(r.events.get(0).absorbedRatio()+r.events.get(1).absorbedRatio()-1)<.0001f,"Nested feedback replayed/spent wrong remainder");h.succeed();
            }finally{MinecraftForge.EVENT_BUS.unregister(listener);}
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_transport_failure_cannot_change_native_damage_or_retry(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            r.install();r.failSend=true;r.hit(7);
            h.assertTrue(r.player.getHealth()==98&&r.ward().peek().end()==ReworkPersonalWard.End.EXHAUSTED,"Transport changed native hurt result");
            r.failSend=false;WardVisualEvents.flush(r.player,r.ward(),Vec3.ZERO);
            h.assertTrue(r.events.isEmpty()&&r.ward().drainVisualTransitions().isEmpty(),"Failed optional packet replayed");h.succeed();
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_read_triggered_expiry_and_weak_install_not_replayed(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            r.install();r.ward().install(2,ExactValue.of(5),160,r.now());WardVisualEvents.flush(r.player,r.ward(),Vec3.ZERO);
            h.assertTrue(r.events.isEmpty(),"Weak install produced creation");
            r.ward().snapshot(r.now()+80);WardVisualEvents.flush(r.player,r.ward(),Vec3.ZERO);WardVisualEvents.flush(r.player,r.ward(),Vec3.ZERO);
            h.assertTrue(r.events.size()==1&&r.events.get(0).kind()==WardVisualEvent.Kind.EXPIRED,"Read expiry lost/replayed");h.succeed();
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_stale_hit_is_state_sync_without_new_pulse(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            r.ward().install(1,ExactValue.of(5),80,r.now()-20);r.ward().absorb(2,r.now()-20);
            WardVisualEvents.flush(r.player,r.ward(),Vec3.ZERO);
            h.assertTrue(r.events.stream().noneMatch(e->e.kind()==WardVisualEvent.Kind.HIT)
                    &&r.events.stream().anyMatch(e->e.kind()==WardVisualEvent.Kind.SYNC),"Stale impact replayed as fresh");h.succeed();
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_tracking_snapshot_never_mutates_or_restarts_state(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            r.install();var before=r.ward().peek();
            ReworkSessionLifecycle.tracking(new PlayerEvent.StartTracking(r.player,r.player));
            h.assertTrue(r.events.size()==1&&r.events.get(0).kind()==WardVisualEvent.Kind.SYNC
                    &&r.events.get(0).revision()==before.revision()&&before.equals(r.ward().peek()),"Tracking refreshed/burst/changed ward");h.succeed();
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_direction_failure_preserves_absorption_return(GameTestHelper h) {
        try(Rig r=new Rig(h)) {
            r.install();var type=r.player.serverLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK);
            var source=new net.minecraft.world.damagesource.DamageSource(type){
                @Override public Vec3 getSourcePosition(){throw new IllegalStateException("intentional direction failure");}
            };
            float residual=WardVisualEvents.absorb(r.player,r.ward(),source,7,r.now());
            h.assertTrue(residual==2&&r.ward().peek().end()==ReworkPersonalWard.End.EXHAUSTED
                    &&r.events.size()==1&&r.events.get(0).normal().equals(Vec3.ZERO),"Direction failure changed residual or lost fallback hit");h.succeed();
        }
    }
    @GameTest(template="brewing_empty")
    public static void ward_visual_surface_outside_box_for_all_directions_and_crouch(GameTestHelper h) {
        for(double height:new double[]{1.8,1.5,.6})for(Vec3 n:new Vec3[]{new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(0,1,0),new Vec3(0,-1,0),new Vec3(0,0,1),new Vec3(0,0,-1),new Vec3(1,3,2).normalize()}) {
            Vec3 p=new Vec3(0,height*.52,0).add(WardVisualMath.surfaceOffset(n,.6,height));
            h.assertTrue(Math.abs(p.x)>.3||Math.abs(p.z)>.3||p.y>height||p.y<0,"Hit plane estimated inside host box: "+n);
        }
        h.assertTrue(WardVisualMath.surfaceOffset(Vec3.ZERO,.6,1.8).equals(Vec3.ZERO),"No-source damage invented direction");h.succeed();
    }
    private static WardVisualEvent event(Rig r,WardVisualEvent.Kind kind,int hitAge,float ratio,boolean active) {
        return new WardVisualEvent(r.player.level().dimension().location(),r.player.getUUID(),r.player.getId(),r.ward().visualIdentity(),
                2,r.player.level().getGameTime(),kind,r.player.position(),new Vec3(0,0,1),active?80:0,2,hitAge,ratio,.2f,active);
    }
}
