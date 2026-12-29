package com.example.akaishi.forbidden.magic.visual;

import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.magic.rework.*;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/** Post-mutation, best-effort bridge. Journal is drained BEFORE optional network callbacks.
 * Transport failure cannot turn successful native absorption into failed damage/payment.
 */
public final class WardVisualEvents {
    public static final ResourceLocation CHANNEL=new ResourceLocation("forbidden_hex","ward_visual_v1");
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(WardVisualEvents.class);
    private static long nextLogNanos;
    private WardVisualEvents() {}
    public static void registerClient(Consumer<WardVisualEvent> receiver) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C,CHANNEL,(buf,context)->{
            WardVisualEvent value=WardVisualEvent.read(buf);context.queue(()->receiver.accept(value));
        });
    }
    public static float absorb(ServerPlayer player,ReworkPersonalWard ward,DamageSource source,float damage,long now) {
        flush(player,ward,Vec3.ZERO);
        float residual=ward.absorb(damage,now);
        Vec3 normal=Vec3.ZERO;
        try { normal=direction(player,source); } catch(RuntimeException error) { report(error); }
        flush(player,ward,normal);
        return residual;
    }
    /** May also drain mutations caused by read-triggered expiry or load/clone cleanup. */
    public static void flush(ServerPlayer player,ReworkPersonalWard ward,Vec3 normal) {
        var pending=ward.drainVisualTransitions();
        if (pending.isEmpty()) return;
        try {
            long now=ReworkServerSessions.clock(player);
            for (var transition:pending) {
                var s=transition.state();
                int left=s.active()?(int)Math.max(0,Math.min(200,s.expiresTick()-now)):0;
                // Superseded/expired creations are not replayed after a delayed drain.
                if (transition.change()==ReworkPersonalWard.Change.CREATED && (left==0 || !ward.peek().active()
                        || s.startedTick()!=ward.peek().startedTick() || s.castIntent()!=ward.peek().castIntent())) continue;
                WardVisualEvent.Kind kind=switch(transition.change()) {
                    case CREATED -> WardVisualEvent.Kind.CREATED;
                    case HIT -> WardVisualEvent.Kind.HIT;
                    case ENDED -> s.end()==ReworkPersonalWard.End.EXPIRED?WardVisualEvent.Kind.EXPIRED:WardVisualEvent.Kind.CLEARED;
                };
                long elapsed=transition.tick()<0?0:Math.max(0,now-transition.tick());
                // An old hit can refresh current state, but must not replay a fresh impact.
                if (kind==WardVisualEvent.Kind.HIT && elapsed>=WardVisualEvent.HIT_TICKS) kind=WardVisualEvent.Kind.SYNC;
                if (kind==WardVisualEvent.Kind.SYNC && s.revision()!=ward.peek().revision()) continue;
                float ratio=ratio(s.remaining(),s.initial());
                boolean active=left>0 && ratio>0;
                var event=new WardVisualEvent(player.level().dimension().location(),player.getUUID(),player.getId(),ward.visualIdentity(),
                        s.revision(),player.level().getGameTime(),kind,player.position().add(0,player.getBbHeight()*.52,0),
                        kind==WardVisualEvent.Kind.HIT?normal:Vec3.ZERO,active?left:0,
                        (int)Math.max(0,Math.min(200,now-s.startedTick())),kind==WardVisualEvent.Kind.HIT?(int)elapsed:0,active?ratio:0,
                        kind==WardVisualEvent.Kind.HIT?Math.max(Float.MIN_NORMAL,ratio(transition.absorbed(),s.initial())):0,active);
                for (ServerPlayer observer:player.serverLevel().players()) {
                    if (observer!=player && observer.distanceToSqr(player)>96d*96d) continue;
                    send(observer,event);
                }
            }
        } catch (RuntimeException error) { report(error); }
    }
    /** Tracking snapshot: same revision, no artificial creation/hit and no resource mutation. */
    public static void syncTo(ServerPlayer owner,ServerPlayer observer,ReworkPersonalWard ward) {
        try {
            long now=ReworkServerSessions.clock(owner);
            var s=ward.snapshot(now);
            if(!s.active() || owner.level()!=observer.level()) return;
            var event=new WardVisualEvent(owner.level().dimension().location(),owner.getUUID(),owner.getId(),ward.visualIdentity(),
                    s.revision(),owner.level().getGameTime(),WardVisualEvent.Kind.SYNC,
                    owner.position().add(0,owner.getBbHeight()*.52,0),Vec3.ZERO,
                    (int)Math.max(0,Math.min(200,s.expiresTick()-now)),(int)Math.max(0,Math.min(200,now-s.startedTick())),
                    0,Math.max(Float.MIN_NORMAL,ratio(s.remaining(),s.initial())),0,true);
            send(observer,event);
        } catch(RuntimeException error) { report(error); }
    }
    private static void send(ServerPlayer observer,WardVisualEvent event) {
        try {
            var bytes=new FriendlyByteBuf(Unpooled.buffer());event.write(bytes);
            EngineNetwork.sendToPlayer(observer,CHANNEL,bytes);
        } catch(RuntimeException error) { report(error); }
    }
    private static float ratio(ExactValue amount,ExactValue total) {
        return total.signum()<=0?0:ReworkWorldAmounts.hp(amount.divide(total).clamp(ExactValue.ZERO,ExactValue.ONE));
    }
    private static Vec3 direction(ServerPlayer player,DamageSource source) {
        Vec3 point=source.getSourcePosition();
        if (point==null) return Vec3.ZERO;
        Vec3 delta=point.subtract(player.position().add(0,player.getBbHeight()*.52,0));
        double n=delta.lengthSqr();
        return Double.isFinite(n)&&n>1e-8?delta.scale(1/Math.sqrt(n)):Vec3.ZERO;
    }
    private static void report(RuntimeException error) {
        long now=System.nanoTime();
        if (now-nextLogNanos>=0) { nextLogNanos=now+30_000_000_000L;LOG.warn("Ward presentation unavailable; gameplay already committed",error); }
    }
}
