package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkProjectiles;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import net.minecraft.core.BlockPos;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.visual.api.math.FxEnvelope.smooth;

final class InkStates {
    private InkStates() {}

    // Two ticks of grace over the server's 20-tick refresh. A late observer without
    // the original COMMIT can only rely on the mask's normal lifetime.
    private static final int ORBIT_TTL = 22;

    static int orbitTicks(long stop, long now) {
        return stop == 0 ? ORBIT_TTL : (int)Math.max(0, Math.min(ORBIT_TTL, stop - now));
    }

    static void paint(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue,
                      float age, float detail, Vec3 origin) {
        var e = cue.event();
        var style = cue.style();
        int rgb = style.ink();
        boolean dark = com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.darkBody(style.inkId());
        float p = age / cue.ticks(), alpha = Math.min(1,(cue.ticks()-age)/2);
        var matrix = frame.poseStack().last().pose();
        var d = style.descriptor();
        switch (e.phase()) {
            case LINK -> {
                // The delay belongs to the authorized hop, not to a search for the next target.
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_TETHER_SURGE))
                    InkStream.pulse(frame, buffers, cue, e.a(), age, detail, WordKey.CHAIN);
            }
            case ORBIT -> {
                if (d==null || !(frame.level().getEntity(e.casterId()) instanceof LivingEntity owner)
                        || !owner.isAlive() || owner.isRemoved()) return;
                double radius=ReworkWorldAmounts.hp(d.effects().get(0).space().range());
                var offset=e.b().subtract(e.a());
                double phase=Math.atan2(offset.z,offset.x)+age*Math.PI*2/ReworkProjectiles.ORBIT_PERIOD;
                int branches=d.effects().get(0).space().branches();
                float plume = cue.ticks() < ORBIT_TTL ? smooth((cue.ticks() - age) / 6) : 1;
                for(int i=0;i<branches;i++) {
                    if ((e.reason() & 1<<i)==0) continue;
                    double a=phase+Math.PI*2*i/branches;
                    Vec3 at=origin.add(Math.cos(a)*radius,0,Math.sin(a)*radius);
                    BlockPos block = BlockPos.containing(at);
                    if (!frame.level().hasChunkAt(block)) continue;
                    var shape = frame.level().getBlockState(block).getCollisionShape(frame.level(),block);
                    Vec3 local = at.subtract(block.getX(),block.getY(),block.getZ());
                    if (shape.toAabbs().stream().anyMatch(box -> box.inflate(1e-7).contains(local))) continue;
                    InkFlight.orbit(frame,buffers,owner,at,origin,style,(float)a,alpha,plume,detail);
                }
            }
            case ARM, ECHO -> {
                if (d==null) return;
                if (InkFields.linearBoundary(frame,buffers,cue,age,alpha,detail)) return;
                if (e.phase()==com.example.akaishi.forbidden.magic.rework.ReworkCastFx.Phase.ECHO
                        && d.singleTarget()) {
                    // A single-target echo cannot splash onto a neighbour.
                    var seal = new Matrix4f(matrix).rotate(frame.camera().rotation()).rotateZ(p*2.1f);
                    float r = InkBlast.SINGLE_RADIUS * (1 - .7f*p*p);
                    if (ReworkFxDirector.hasAsset(ReworkFxDirector.FX_ARM_SIGIL)) {
                        InkBrush.arc(InkBrush.paper(buffers), seal, 16, r, .036f, 0, Math.PI * 2,
                                InkBrush.Paint.from(rgb), alpha * .55f);
                    } else {
                        InkLeaf.CINDER.stamp(InkLeaf.relief(buffers),seal,r*1.64f,r*1.81f,0xFFF3DA,rgb,alpha);
                        var spray = InkLeaf.motion(buffers);
                        InkLeaf.RUPTURE.stamp(spray,seal,r*2,r*2,0xD9E2FD,rgb,alpha*.84f);
                    }
                    return;
                }
                float radius=Math.max(.18f,ReworkWorldAmounts.hp(d.effects().get(0).space().radius()));
                var ground=new Matrix4f(matrix).translate(0,InkFields.groundLift(frame,origin),0).rotateX((float)-Math.PI/2);
                boolean echo=e.phase()==com.example.akaishi.forbidden.magic.rework.ReworkCastFx.Phase.ECHO;
                WordKey timing = echo ? WordKey.ECHO : WordKey.TRIGGER;
                String ink = d.inks().getOrDefault(timing.word().id(), style.inkId());
                var entry = MagicInkTable.get(ink);
                int accent = entry == null ? rgb : entry.rgb();
                boolean shade = ReworkFxDescriptor.darkBody(ink);
                float rimScale = ReworkFxDirector.hasAsset(ReworkFxDirector.FX_ARM_SIGIL) ? .64f : 1f;
                if (echo) {
                    // The footprint never shrinks. Only the two broken pieces turn back in.
                    InkFields.groundArc(frame,buffers,matrix,origin,radius,.044f,.59f*alpha*rimScale,rgb,dark,0,360,detail);
                    InkSigil.recall(frame,buffers,matrix,origin,radius,p,alpha*rimScale,detail,accent,rgb);
                    return;
                }
                InkSigil.anchors(frame,buffers,matrix,origin,d.effects().get(0).space(),radius,age,alpha*rimScale,detail,accent);
                float gap = 90 * Math.max(0, 1 - age);
                InkFields.groundArc(frame,buffers,matrix,origin,radius,.072f,alpha*.87f*rimScale,
                        rgb,dark,gap/2,360-gap,detail);
                if (d.effects().get(0).space().dimensions().containsKey("innerRadius")) {
                    float inner = ReworkWorldAmounts.hp(d.effects().get(0).space().dimensions().get("innerRadius"));
                    InkFields.groundArc(frame,buffers,matrix,origin,inner+.050f,.050f,alpha*.73f*rimScale,
                            accent,shade,gap/2,360-gap,detail);
                }
                var paint = InkBrush.Paint.from(accent);
                int count=detail>.5f?8:4;
                for(int i=0;i<count;i++) {
                    if (i==0 && gap>0) continue;
                    float a = (float)(i*Math.PI*2/count);
                    var mark = new Matrix4f(ground).translate((float)Math.cos(a)*radius,
                            (float)Math.sin(a)*radius,0).rotateZ(a);
                    InkBrush.gem(InkBrush.paper(buffers),mark,-.05f,0,.079f,.032f,
                            paint.body(),paint.light(),alpha*.62f*rimScale);
                }
            }
            case EROSION -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_SEVER_EROSION))
                    erosion(frame, buffers, cue, age, detail, true);
            }
            default -> { }
        }
    }

    /** The initial stain only sticks. A separate server receipt tears a strip away on each paid pulse. */
    static void erosion(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue,
                        float age, float detail, boolean peel) {
        var event = cue.event();
        if (!(frame.level().getEntity(event.targetId()) instanceof LivingEntity target)
                || !target.isAlive() || target.isRemoved() || peel && (target.isInvisible() || target.isCrouching())
                || target.position().distanceToSqr(event.b()) > 100) return;
        float p = age / cue.ticks();
        float width = target.getBbWidth(), height = target.getBbHeight();
        float size = Math.max(.13f,Math.min(.49f,Math.min(width*.51f,height*.31f)));
        float fade = (1 - smooth((p-.42f)/.58f)) * (.45f + .55f*smooth(p*5));
        float split = peel ? smooth(p*1.87f) : 0;
        float shrink = peel ? .82f+.18f*split : 1.64f-.64f*smooth(p*2.45f);
        var paint = InkBrush.Paint.from(cue.style().ink());
        var center = peel ? target.getPosition(frame.partialTick()).add(0, height*.5, 0) : event.b();
        var face = InkContact.contactFace(frame, event, center).scale(size);
        // Bind once to the initial stain. Periodic paid tears do not renew its lifetime.
        if (!peel && !target.isInvisible() && !target.isCrouching())
            InkNib.sustain(buffers, face, cue.style(), 1.42f, p, fade, detail);
        int pulse = peel ? event.reason() : 0;
        int count = detail > .5f ? 4 : 2;
        var body = new Matrix4f(face).rotateZ(.42f+.57f*pulse).scale(shrink);
        var ink = InkLeaf.motion(buffers);
        float blot = 3.21f - 1.15f*split;
        InkLeaf.HAZE.stamp(ink,body,blot,blot,paint.body(),paint.bank(),fade);
        if (detail > .5f) {
            var dust = new Matrix4f(face).translate(0,-1.46f*split*split,0);
            InkLeaf.DUST.stamp(ink,dust,2.93f,2.51f+1.34f*split,paint.silk(),paint.body(),fade*(.47f+.53f*split));
        }
        var crust = InkLeaf.relief(buffers);
        InkLeaf.SCAR.stamp(crust,body,1.93f,2.16f,paint.silk(),paint.body(),fade*(1-split));
        if (!peel) return;
        // Detach only for a paid tick. Broken chips retain their original azimuth before gravity takes over.
        for (int i = 0; i < count; i++) {
            float angle = i*6.2831853f/count + .72f*pulse;
            float t = Math.max(0,p-.054f*i);
            float x = (float)Math.cos(angle)*(.49f+.61f*split);
            float y = (float)Math.sin(angle)*.64f + t*.38f - t*t*3.91f;
            var strip = new Matrix4f(face).translate(x,y,0)
                    .rotateZ(angle*.28f + (i%2 == 0 ? 1 : -1)*t*2.51f).rotateY(1.41f*t);
            InkLeaf.PLATE.stamp(crust,strip,.71f,1.34f,paint.silk(),paint.body(),fade*split);
        }
        if (detail > .5f) InkBrush.light(buffers,face,1.47f,.41f*fade*(1-split),paint.body());
    }
}
