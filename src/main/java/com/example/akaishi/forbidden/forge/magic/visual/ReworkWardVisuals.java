package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.forge.magic.visual.rework.InkBatches;
import com.example.akaishi.forbidden.forge.magic.visual.rework.InkWard;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectPlayer;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.visual.WardVisualEvent;
import com.example.akaishi.forbidden.magic.visual.WardVisualEvents;
import com.example.akaishi.forbidden.magic.visual.WardVisualMath;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;

/** Owned by SpellVisualEventHandler: same world lifetime, render pass and shared particle gate.
 * Silhouette is sparse world geometry. PixelFX only supplies the small hit-plane detail.
 */
public final class ReworkWardVisuals {
    private static final int MAX_STATES=128, MAX_HITS=64;
    private static final ResourceLocation PIPELINE_ID=new ResourceLocation("forbidden_hex","rework_ward");
    private static final ResourceLocation FX_BARRIER_RIPPLE = ResourceLocation.tryBuild("forbidden_hex", "word_barrier_ripple");
    private static final InkBatches BATCHES = new InkBatches();
    private static final class State {
        WardVisualEvent event;long received, expires;int ageAtReceipt;boolean resolved;
        State(WardVisualEvent event,long now,int lag){this.event=event;received=now;ageAtReceipt=event.ageTicks()+lag;expires=now+Math.max(0,event.remainingTicks()-lag);}
    }
    private record Hit(WardVisualEvent event,long started) {}
    private final LinkedHashMap<UUID,State> states=new LinkedHashMap<>();
    private final ArrayList<Hit> hits=new ArrayList<>();

    /** Local absorption confirmation, outside the wand brackets; never a damage simulation. */
    public void paintGui(GuiGraphics gui,float partial) {
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.screen!=null || mc.isPaused() || mc.options.hideGui
                || !mc.options.getCameraType().isFirstPerson()
                || com.example.akaishi.forbidden.forge.client.hud.WandCoreSelector.isOpen()) return;
        float strongest=0;
        for(Hit hit:hits) {
            if(!hit.event().owner().equals(mc.player.getUUID()) || missing(mc.level,hit.event()))continue;
            float age=mc.level.getGameTime()-hit.started()+partial;
            if(age<0 || age>=8)continue;
            strongest=Math.max(strongest,(1-age/8f)*(.68f+.27f*hit.event().absorbedRatio()));
        }
        if(strongest<=0)return;
        int color=((int)(255*strongest)<<24)|0x9cbfbb;
        int x=gui.guiWidth()/2,y=gui.guiHeight()/2;
        com.example.akaishi.forbidden.forge.client.hud.WandHudPainter.ringArc(gui,x,y,31,.18f,.14f,color,1);
        com.example.akaishi.forbidden.forge.client.hud.WandHudPainter.ringArc(gui,x,y,31,.68f,.14f,color,1);
    }

    public void clear() { states.clear();hits.clear(); }

    public void register() {
        VisualEffectPlayer.registerBloomContributor(PIPELINE_ID,
                () -> Minecraft.getInstance().level != null && hasWorldEffects(),
                pass -> renderPipeline(pass.frame(), pass));
    }
    public void accept(WardVisualEvent event) {
        ClientLevel level=Minecraft.getInstance().level;
        if (level==null || !level.dimension().location().equals(event.dimension())) return;
        long now=level.getGameTime();
        State old=states.get(event.owner());
        if (old!=null && old.event.identity().equals(event.identity()) && event.revision()<=old.event.revision()) return;
        Entity entity=level.getEntity(event.entityId());
        if (entity!=null && !entity.getUUID().equals(event.owner())) return;
        int lag=(int)Math.max(0,Math.min(201,now-event.worldTick()));
        State state=new State(event,now,lag);state.resolved=entity!=null;
        states.remove(event.owner());states.put(event.owner(),state);
        while(states.size()>MAX_STATES) states.remove(states.keySet().iterator().next());
        com.example.akaishi.forbidden.forge.magic.sound.WordSoundPlayer.ward(event,entity,lag);
        // A received terminal event never replays the initial creation flash.
        if (event.kind()==WardVisualEvent.Kind.HIT && lag+event.hitAgeTicks()<WardVisualEvent.HIT_TICKS) {
            if (hits.size()>=MAX_HITS) hits.remove(0);
            hits.add(new Hit(event,now-lag-event.hitAgeTicks()));
            // Do not create a fresh full-life particle burst for an old, almost-finished hit.
            if(lag+event.hitAgeTicks()>2 || entity==null || skipWorld(entity) || event.normal().lengthSqr()<.5)return;
            Vec3 center=surface(entity,1,event.normal());
            float detail=ClientVisualBudget.detailScale(level,center);
            if(detail<=0)return;
            float scale = 0.56f + 0.28f * Math.min(1f, event.absorbedRatio());
            VisualEffectPlayer.play(FX_BARRIER_RIPPLE, center,
                    VisualEffectPlayer.Params.optical(0x278F89, 0x9DECDC, scale, 0.92f, event.normal(), 12, 0.42f));
            int count=Math.max(2,Math.round(5*detail));
            Random random=new Random(event.identity().getLeastSignificantBits()^event.revision());
            for (int i=0;i<count;i++) {
                Vec3 d=new Vec3(random.nextDouble()-.5,random.nextDouble()*.6,random.nextDouble()-.5)
                        .add(event.normal().scale(.7)).normalize();
                // photon() performs exactly one reservation per real particle in the existing quota.
                AkaishiMagicParticles.photon(level,0x91aaa8,center.x,center.y,center.z,d.x*.035,d.y*.035,d.z*.035,.08f,.7f);
            }
        }
    }
    public void tick(ClientLevel level) {
        long now=level.getGameTime();
        states.values().removeIf(s->{
            Entity e=level.getEntity(s.event.entityId());
            if(e!=null && e.getUUID().equals(s.event.owner()) && !e.isRemoved() && e.isAlive()){s.resolved=true;return now>s.expires+200;}
            return s.resolved || now-s.received>20;
        });
        hits.removeIf(h->now-h.started()>=WardVisualEvent.HIT_TICKS || missing(level,h.event()));
    }
    private static boolean missing(ClientLevel level,WardVisualEvent e) {
        Entity entity=level.getEntity(e.entityId());
        return entity==null || entity.isRemoved() || !entity.getUUID().equals(e.owner()) || !entity.isAlive();
    }
    boolean hasWorldEffects() {
        return !states.isEmpty() || !hits.isEmpty();
    }

    private void renderPipeline(VisualPipelineFrame frame,
                                VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        BATCHES.reset();
        paint(frame, frame.poseStack(), BATCHES, frame.level(),
                frame.camera().getPosition(), frame.partialTick());
        BATCHES.flush(pass);
    }

    private void paint(VisualPipelineFrame frame, PoseStack pose, EnergyGeometry.Sink buffers, ClientLevel level, Vec3 camera, float partial) {
        long now=level.getGameTime();
        int wardLights = 0;
        for(State s:states.values()) {
            if(!s.event.active() || s.expires-now<=partial || missing(level,s.event)) continue;
            Entity entity=level.getEntity(s.event.entityId());
            // Do not wrap the first-person camera in a shield shell.
            if(skipWorld(entity)) continue;
            Vec3 center=anchor(entity,partial);
            float detail=ClientVisualBudget.detailScale(level,center);
            if(detail<=0) continue;
            float age=now-s.received+partial+s.ageAtReceipt;
            if (wardLights < 2) {
                float strength = 0.28f * (0.5f + 0.5f * s.event.remainingRatio());
                com.example.akaishi.forbidden.visual.api.client.post.SceneOptics.submit(frame,
                        new com.example.akaishi.forbidden.visual.api.client.post.SceneOptics.Field(
                                center, 1.85f, age, 0x278F89,
                                strength * 0.85f, strength * 0.55f, strength * 0.16f,
                                strength * 0.12f, 0f, strength * 0.15f));
                wardLights++;
            }
            pose.pushPose();pose.translate(center.x-camera.x,center.y-camera.y,center.z-camera.z);
            InkWard.guard(buffers,
                    pose.last().pose(),entity.getBbWidth(),entity.getBbHeight(),age,s.expires-now-partial,
                    s.event.remainingRatio(),detail);
            pose.popPose();
        }
        for(Hit hit:hits) {
            WardVisualEvent e=hit.event();
            if(missing(level,e)) continue;
            Entity entity=level.getEntity(e.entityId());
            // The owner sees a short HUD cue; a world quad can project over the health bar.
            if(skipWorld(entity)) continue;
            float age=now-hit.started()+partial;
            if(age<0 || age>=WardVisualEvent.HIT_TICKS) continue;
            Vec3 center=anchor(entity,partial), normal=e.normal();
            float detail=ClientVisualBudget.detailScale(level,center);
            if(detail<=0)continue;
            if(normal.lengthSqr()<.5) {
                // Environmental/no-direction damage: a restrained horizontal ripple, no fake hit point.
                pose.pushPose();pose.translate(center.x-camera.x,center.y-camera.y,center.z-camera.z);
                pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(90));
                InkWard.ripple(buffers,
                        pose.last().pose(),entity.getBbWidth(),age);
                pose.popPose();continue;
            }
            Vec3 point=surface(entity,partial,normal);
            pose.pushPose();pose.translate(point.x-camera.x,point.y-camera.y,point.z-camera.z);
            pose.mulPose(new Quaternionf().rotationTo(0,0,1,(float)normal.x,(float)normal.y,(float)normal.z));
            InkWard.absorb(buffers,
                    pose.last().pose(),age,e.absorbedRatio(),detail);
            pose.popPose();
        }
    }
    private static boolean skipWorld(Entity entity) {
        Minecraft mc=Minecraft.getInstance();
        if(entity==mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) return true;
        return entity!=mc.player && (entity.isInvisible() || entity.isCrouching());
    }
    private static Vec3 anchor(Entity entity,float partial) {
        return entity.getPosition(partial).add(0,entity.getBbHeight()*.52,0);
    }
    private static Vec3 surface(Entity entity,float partial,Vec3 normal) {
        return anchor(entity,partial).add(WardVisualMath.surfaceOffset(normal,entity.getBbWidth(),entity.getBbHeight()));
    }
}
