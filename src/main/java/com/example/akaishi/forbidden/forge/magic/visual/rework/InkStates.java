package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkProjectiles;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;
import static com.example.akaishi.forbidden.visual.api.math.FxEnvelope.smooth;

final class InkStates {
    private InkStates() {}

    // Two ticks of grace over the server's 20-tick refresh. A late observer without
    // the original COMMIT can only rely on the mask's normal lifetime.
    private static final int ORBIT_TTL = 22;

    static int orbitTicks(long stop, long now) {
        return stop == 0 ? ORBIT_TTL : (int)Math.max(0, Math.min(ORBIT_TTL, stop - now));
    }

    static void paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue,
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
                        && d.singleTarget() && d.delivery().equals(WordKey.PROJECT.label())) {
                    // 你投爆回 has no splash. Only the original contact can echo.
                    var seal = new Matrix4f(matrix).rotate(frame.camera().rotation()).rotateZ(p*2.1f);
                    float r = InkBlast.SINGLE_RADIUS * (1 - .7f*p*p);
                    for (int i=0; i<3; i++) arc(buffers,seal,r,r*.83f,alpha*.8f,rgb,true,i*120,84-48*p);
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
                InkSigil.anchors(frame,buffers,matrix,origin,d.effects().get(0).space(),radius,age,alpha,detail,accent);
                float gap = echo ? 180 : 90 * Math.max(0, 1 - age);
                InkFields.groundArc(frame,buffers,matrix,origin,radius,.082f,alpha*(echo?.96f:.87f),
                        rgb,dark,gap/2,360-gap,detail);
                if (!echo && d.effects().get(0).space().dimensions().containsKey("innerRadius")) {
                    float inner = ReworkWorldAmounts.hp(d.effects().get(0).space().dimensions().get("innerRadius"));
                    InkFields.groundArc(frame,buffers,matrix,origin,inner+.055f,.055f,alpha*.73f,
                            accent,shade,gap/2,360-gap,detail);
                }
                // Keep the original footprint still while the opposite stroke curls back.
                float curl = echo ? p*p : 0;
                float reach = radius * (1 - curl);
                if (echo && reach > .035f)
                    InkFields.groundArc(frame,buffers,matrix,origin,reach,.053f,alpha*(.56f+.4f*p),
                            accent,shade,-90+135*curl,180-120*curl,detail);
                int count=detail>.5f?8:4;
                for(int i=0;i<count;i++) {
                    if (!echo && i==0 && gap>0) continue;
                    float t = i/(float)(count-1);
                    float a = echo ? (float)Math.toRadians(-90+135*curl+t*(180-120*curl))
                            : (float)(i*Math.PI*2/count);
                    var mark = new Matrix4f(ground).translate((float)Math.cos(a)*reach,
                            (float)Math.sin(a)*reach,0).rotateZ(a);
                    float size = echo ? Math.min(.032f + .045f*t, reach * .12f) : .05f;
                    var paint = InkBrush.Paint.from(accent);
                    InkBrush.gem(InkBrush.paper(buffers),mark,-size,0,size*1.58f,size*.64f,
                            paint.body(),paint.light(),alpha*(echo ? .91f : .62f));
                }
            }
            case EROSION -> erosion(frame, buffers, cue, age, detail, true);
            default -> { }
        }
    }

    /** The initial stain only sticks. A separate server receipt tears a strip away on each paid pulse. */
    static void erosion(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue,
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
        var out = InkBrush.paper(buffers);
        var center = peel ? target.getPosition(frame.partialTick()).add(0, height*.5, 0) : event.b();
        var face = InkContact.contactFace(frame, event, center).scale(size);
        // Bind once to the initial stain. Periodic paid tears do not renew its lifetime.
        if (!peel && !target.isInvisible() && !target.isCrouching())
            InkNib.sustain(buffers, face, cue.style(), 1.42f, p, fade, detail);
        int pulse = peel ? event.reason() : 0;
        int count = detail > .5f ? 4 : 2;
        for (int i = 0; i < count; i++) {
            float turn = i * 6.2831853f/count + .72f*pulse + .43f*shrink;
            var arm = new Matrix4f(face).rotateZ(turn).scale(shrink);
            InkBrush.crescent(out, arm, 9, .83f, .19f*(1-.81f*split), -.63, 1.39,
                    paint.bank(),paint.body(),fade);
            InkBrush.curve(out,arm,8,paint.body(),paint.silk(),fade,.064,
                    .75,-.44,1.13,-.08,.74,.36,.29,.51);
            if (!peel) continue;
            float t = Math.max(0,p-.054f*i);
            float x = (float)Math.cos(turn)*(.75f+.34f*split);
            float y = (float)Math.sin(turn)*.67f - t*t*2.87f;
            var strip = new Matrix4f(face).translate(x,y,0).rotateZ(turn*.28f + (i%2==0?1:-1)*t*3.45f);
            InkBrush.gem(out,strip,0,0,.177f*split,.47f*split,paint.bank(),paint.silk(),fade);
            if (detail > .5f)
                InkBrush.gem(out,strip,.28f,-.44f,.082f*split,.14f*split,paint.body(),paint.light(),fade);
        }
        // A broken seam, never a full target outline.
        for (int i = 0; i < 2; i++) {
            var seam = new Matrix4f(face).rotateZ(i*3.14159f).translate(-.25f*split,0,0);
            InkBrush.curve(out,seam,6,paint.bank(),paint.silk(),fade,.113,
                    -.42,.96,.24,.49,-.47,.34,.27,-.07);
            InkBrush.gem(out,seam,.12f,.1f,.14f,.051f,paint.silk(),paint.light(),fade);
        }
        if (detail > .5f && peel) InkBrush.light(buffers,face,1.4f,.43f*fade*(1-split),paint.body());
    }
}
