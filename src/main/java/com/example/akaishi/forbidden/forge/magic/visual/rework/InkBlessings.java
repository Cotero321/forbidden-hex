package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Layer;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.example.akaishi.forbidden.wand.WandItem;
import net.minecraft.client.Minecraft;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;
import static com.example.akaishi.forbidden.visual.api.math.FxEnvelope.smooth;

/** Short, server-confirmed onsets. Their fading strokes carry no estimate of remaining buffs. */
final class InkBlessings {
    private InkBlessings() {}

    static boolean paint(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        var event = cue.event();
        var descriptor = cue.style().descriptor();
        if (event.phase() != ReworkCastFx.Phase.APPLIED || event.amountRatio() <= 0 || descriptor == null)
            return false;
        var shape = descriptor.effects().get(event.effectIndex()).motif();
        var base = frame.poseStack().last().pose();
        float p = age / cue.ticks();
        float alpha = (.45f + .55f * smooth(age / 1.5f)) * (1 - smooth((p - .48f) / .52f));
        if (descriptor.inks().containsKey(WordKey.RESTRAIN.word().id())) alpha *= .5f;
        var paint = Paint.from(cue.style().ink());
        boolean fine = detail > .5f;
        switch (shape.primitive()) {
            case "inward_motes" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BLESSING_BLOOM))
                    heal(buffers, base, shape, event.amountRatio(), p, alpha, fine, paint);
            }
            case "guard_link" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_TETHER_SURGE))
                    knot(frame, buffers, event, p, alpha, fine, paint);
            }
            case "cleansing_ring" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BLESSING_BLOOM))
                    cleanse(buffers, base, shape, p, alpha, fine, paint);
            }
            case "outlet_satellites" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_EMPOWER_CORONA))
                    satellites(frame, buffers, event, shape, p, alpha, fine, paint);
            }
            case "counter_arc" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BLESSING_BLOOM))
                    counter(frame, buffers, event, shape, p, alpha, fine, paint);
            }
            case "safe_blink_path" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BLESSING_BLOOM))
                    fold(buffers, base, event, shape, age, p, alpha, fine, paint);
            }
            case "visible_scan" -> {
                // Only the caster sees a scan. No target positions or client-side entity search.
                var player = Minecraft.getInstance().player;
                if (player != null && player.getId() == event.casterId()) {
                    if (ReworkFxDirector.hasAsset(ReworkFxDirector.FX_ASTRAL_SCAN))
                        scanBoundary(buffers, base, shape, p, alpha * .50f, paint);
                    else
                        scan(buffers, base, shape, p, alpha, fine, paint);
                }
            }
            case "conceal_ripple" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_ASTRAL_SCAN))
                    veil(buffers, base, shape, p, alpha, fine, paint);
            }
            case "decoy_outline" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_ASTRAL_SCAN))
                    reveal(buffers, base, event.targetId() < 0, p, alpha, fine,
                            Paint.from(InkFlight.accent(descriptor, WordKey.DECOY, paint.body())));
            }
            default -> { return false; }
        }
        return true;
    }

    /** Each leaf travels up and back into the body. The paid fraction limits the number of leaves. */
    private static void heal(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, Layer shape, float fraction,
                             float p, float alpha, boolean fine, Paint paint) {
        int count = Math.max(1, Math.round((fine ? shape.count() : 3) * fraction));
        float r = (float)shape.size();
        float rise = smooth(p * 1.32f);
        float spread = .44f + .56f * fraction;
        int sap = VisualMath.mixRgb(paint.silk(), 0xC7FA78, .46f);
        // The roots open first. The leaf tips reach the body before the stems pull away.
        var leaves = InkLeaf.relief(buffers);
        for (int i = 0; i < count; i++) {
            float t = (p - (i % 3) * .067f) / .87f;
            if (t <= 0 || t >= 1) continue;
            float unfold = smooth(t * 4);
            float curl = smooth((t - .21f) * 1.39f);
            float lift = smooth((t - .11f) * 1.32f);
            float root = -.78f + .96f * lift;
            float h = (.68f + (i%2) * .24f) * unfold * (1 - .77f*curl);
            var pose = new Matrix4f(base).rotateY(i * 2.39996f + .87f*t);
            InkLeaf.WISP.mesh(leaves, pose, 2, fine ? 7 : 4, (u,v) -> {
                double a = (u - .5) * .97 + .54 * (1 - v);
                double radius = r * (1.25 - .66*curl + .27*Math.sin(Math.PI*v) - .41*(1-v)*curl);
                return new PathRibbon.Edge(new Vec3(radius*Math.sin(a),root + h*(1-v),radius*Math.cos(a)),
                        v < .43f ? sap : paint.body(), alpha * unfold);
            });
        }
        var pose = new Matrix4f(base).translate(0,-.61f+.81f*rise,0).rotateY(-.67f * p);
        for (int i = 0; i < 3; i++) {
            var bud = new Matrix4f(pose).rotateY(i*2.0944f).translate(0,0,r*(.91f-.31f*rise));
            float size = (.38f + .21f*rise) * spread;
            InkLeaf.BLOOM.stamp(leaves,bud,size,size*1.24f,paint.light(),sap,alpha*smooth(p*4));
        }
        if (fine) {
            var pollen = InkLeaf.motion(buffers);
            for (int i = 0; i < 3; i++) {
                var drift = new Matrix4f(pose).rotateY(i*2.0944f).translate(0,.24f*rise,r*.91f);
                InkLeaf.SPRAY.stamp(pollen,drift,1.18f*spread,.81f+rise*.53f,paint.light(),sap,alpha*spread);
            }
            var at = new Matrix4f(base).translate(0,-.73f+.54f*rise,0).rotateX(-1.57f);
            light(buffers,at,1.21f*spread,.41f*alpha,sap);
        }
    }

    /** Tie just the final span. The paid attachment already draws the intervening filament. */
    private static void knot(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkCastFx event, float p, float alpha,
                             boolean fine, Paint paint) {
        Vec3 back = event.a().subtract(event.b());
        if (back.lengthSqr() < .01) return;
        var axis = back.normalize();
        var side = axis.cross(Math.abs(axis.y) > .95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        var up = side.cross(axis);
        var base = frame.poseStack().last().pose();
        float reach = Math.min(1.17f, (float)back.length() * .84f);
        float tie = smooth((p - .06f) * 2.42f);
        float lift = .16f * smooth(p * 3);
        float width = Math.min(.77f, reach*.74f) * (1 - .43f*tie);
        float advance = .23f + .77f*smooth(p*3.08f);
        var ribbon = InkLeaf.motion(buffers);
        for (int i = -1; i <= 1; i += 2) {
            int s = i;
            InkLeaf.PLUME.mesh(ribbon,base,fine ? 21 : 12,2,(u,v) -> {
                double a = u * advance * Math.PI * 2;
                double w = (v-.5)*.32*width * (1.5 + Math.sin(a));
                var at = axis.scale(reach * (.51 + .24 * Math.cos(a)))
                        .add(side.scale(s*width*Math.sin(a) + w * Math.cos(a)))
                        .add(up.scale(lift + width*.49 * Math.sin(2*a) + w));
                return new PathRibbon.Edge(at,v < .55f ? paint.silk() : paint.body(),alpha);
            });
        }
        var at = axis.scale(reach * .75).add(up.scale(lift));
        var lock = new Matrix4f(base).translate((float)at.x,(float)at.y,(float)at.z)
                .rotate(frame.camera().rotation()).rotateZ(.83f * (1 - tie));
        float size = Math.min(reach*.65f,.63f) * (.51f+.49f*tie);
        if (fine) InkLeaf.SPRAY.stamp(ribbon,lock,size*2.21f,size*1.74f,paint.silk(),paint.body(),alpha*tie);
        InkLeaf.KNOT.stamp(InkLeaf.relief(buffers),lock,size,size,paint.light(),paint.silk(),alpha*tie);
        glint(paper(buffers),lock,0,0,size*.28f,alpha*tie,paint);
        if (fine) light(buffers,lock,size*1.42f,alpha*.52f,paint.body());
    }

    /** Three broken waterlines lift clear of the shoulders. Stars peel off the foremost edge. */
    private static void cleanse(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, Layer shape, float p, float alpha,
                                boolean fine, Paint paint) {
        var surface = InkLeaf.relief(buffers);
        for (int i = 0; i < shape.count(); i++) {
            float t = (p - .115f * i) / .77f;
            if (t < 0 || t >= 1) continue;
            float lift = smooth(t);
            float r = .52f + .24f * lift + .052f * i;
            float strength = alpha * (1 - smooth((t - .58f) / .42f));
            var band = new Matrix4f(base).translate(0,-.69f+1.71f*lift,0).rotateY(i*2.0944f+1.62f*t);
            for (int k = 0; k < 3; k++) {
                var breaker = new Matrix4f(band).rotateY(k*2.0944f);
                InkLeaf.CREST.mesh(surface,breaker,fine ? 9 : 6,2,(u,v) -> {
                    double a = 2.18*u;
                    double d = r + .13*(1-v);
                    double y = .11 * Math.sin(a*2.3 + t) + (.32 + .16*lift)*(1-v);
                    return new PathRibbon.Edge(new Vec3(d*Math.sin(a),y,d*Math.cos(a)),
                            v < .5f ? paint.light() : paint.body(),strength);
                });
            }
        }
        if (!fine) return;
        var drops = paper(buffers);
        for (int j = 0; j < 13; j++) {
            float t = (p - .071f*(j%4)) / .77f;
            if (t <= 0 || t >= 1) continue;
            var pose = new Matrix4f(base).rotateY(j*2.39996f+.91f*t)
                    .translate(0,-.51f+(1.46f+j%3*.27f)*smooth(t),.61f+.33f*t);
            float d = (.055f+.023f*(j%3)) * (float)Math.sin(t*Math.PI);
            gem(drops,pose,0,0,d*.54f,d*1.19f,paint.body(),paint.light(),alpha);
            if ((j%3)==1) glint(drops,pose,0,0,d*1.37f,alpha,paint);
        }
    }

    /** Held-wand check guards against conjuring a free-standing effect after an item swap. */
    private static void satellites(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkCastFx event, Layer shape,
                                   float p, float alpha, boolean fine, Paint paint) {
        if (!(frame.level().getEntity(event.casterId()) instanceof LivingEntity caster)
                || !caster.isAlive() || !(caster.getItemInHand(event.hand()).getItem() instanceof WandItem)) return;
        float pull = smooth((p - .56f) / .4f);
        float radius = (float)shape.size() * (.36f + .96f * smooth(p * 3) - .99f * pull);
        var face = new Matrix4f(frame.poseStack().last().pose()).rotate(frame.camera().rotation());
        var orbit = new Matrix4f(face).rotateZ(.45f).rotateX(.72f).rotateZ(p * 7);
        var glyphs = InkLeaf.relief(buffers);
        for (int i = 0; i < shape.count(); i++) {
            var arm = new Matrix4f(orbit).rotateZ(i * (float)(Math.PI*2/shape.count()));
            // Each crest tapers towards the previous orbital position, never towards another hand.
            InkLeaf.CREST.mesh(glyphs,arm,fine ? 9 : 5,2,(u,v) -> {
                double a = (u-1)*2.05;
                double d = radius*(1.32 - .57*v);
                return new PathRibbon.Edge(new Vec3(d*Math.cos(a),d*Math.sin(a),.035*(1-v)),
                        v < .5f ? paint.silk() : paint.body(),alpha);
            });
            float size = (float)shape.width() * (4.6f-2.47f*pull);
            var star = arm.translate(radius,0,0).rotateX(-.57f).rotateZ(-.43f);
            InkLeaf.CINDER.stamp(glyphs,star,size,size*1.11f,paint.light(),paint.silk(),alpha);
        }
        var spark = InkLeaf.motion(buffers);
        InkLeaf.FLARE.stamp(spark,face,.18f+.21f*pull,.2f+.34f*pull,paint.light(),paint.body(),.81f*alpha);
        if (fine) light(buffers,face,.36f,.49f*alpha,paint.silk());
    }

    /** A hooked arc draws back and locks in front of the chest. It cannot imply a retaliation. */
    private static void counter(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkCastFx event, Layer shape,
                                float p, float alpha, boolean fine, Paint paint) {
        var caster = frame.level().getEntity(event.casterId());
        float yaw = caster == null ? 0 : (float)Math.toRadians(caster.getViewYRot(frame.partialTick()));
        float open = smooth(p * 3.6f);
        float lock = smooth((p - .21f)*3.7f);
        var stance = new Matrix4f(frame.poseStack().last().pose()).rotateY(-yaw)
                .translate(0,.045f,.37f+.47f*open-.17f*lock).rotateZ(.86f*(1-open)-.21f*lock);
        float r = (float)shape.size()*(.78f+.63f*open-.29f*lock);
        var guard = InkLeaf.relief(buffers);
        for (int i = 0; i < 2; i++) {
            var side = new Matrix4f(stance).rotateZ(i*3.14159f).scale(r);
            InkLeaf.RECOIL.mesh(guard,side,fine ? 8 : 4,3,(u,v) -> {
                double x = (u-.5)*2.18;
                double y = .73 - .49*x*x + (.5-v)*1.12;
                double z = .39-.56*(x*x+.83*y*y) + .19 * (1-v);
                return new PathRibbon.Edge(new Vec3(x,y,z),v < .5 ? paint.light() : paint.body(),alpha);
            });
        }
        float w = r * (.54f+.32f*lock);
        var brace = new Matrix4f(stance).translate(0,0,.32f*r);
        InkLeaf.GUARD.mesh(guard,brace,4,2,(u,v) -> {
            double x = u-.5;
            var point = new Vec3(x*w,(.5-v)*1.24*w,(.17-.81*Math.abs(x))*w);
            return new PathRibbon.Edge(point,v < .5f ? paint.silk() : paint.body(),alpha*open);
        });
        if (fine) {
            var spray = InkLeaf.motion(buffers);
            var flash = new Matrix4f(brace).rotateZ(.75f*open);
            InkLeaf.RUPTURE.stamp(spray,flash,r*2.71f,r*2.71f,paint.silk(),paint.body(),.47f*alpha*open*(1-lock));
            InkLeaf.FLARE.stamp(spray,flash,w,w,paint.light(),paint.body(),.76f*alpha*lock);
            light(buffers,stance,r,.46f*alpha,paint.body());
        }
    }

    /** The actual start and landing centres bound the rails, also for shortened shifts. */
    private static void fold(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, ReworkCastFx event, Layer shape,
                             float age, float p, float alpha, boolean fine, Paint paint) {
        Vec3 path = event.b().subtract(event.a());
        float distance = (float)path.horizontalDistance();
        if (distance < .01f) return;
        var landing = new Matrix4f(base).rotateY((float)Math.atan2(path.x, path.z));
        float tail = 1 - smooth(age / shape.ticks());
        float spread = .51f + .39f * smooth(p * 3.8f);
        float close = smooth((p-.32f)*1.45f);
        var folds = InkLeaf.motion(buffers);
        // Keep both ends registered to the paid shift even for a very short rise or descent.
        for (int i = -1; i <= 1; i += 2) {
            int side = i;
            if (tail > 0) {
                var depart = new Matrix4f(landing).translate(0,-(float)path.y,-distance)
                        .rotateY(-side*.82f).scale(side,1,1).translate(.33f*tail,0,0);
                InkLeaf.PETAL.stamp(folds,depart,.77f*tail,1.91f,paint.silk(),paint.body(),alpha*tail);
                InkLeaf.PLUME.mesh(folds,landing,fine ? 11 : 6,2,(u,v) -> {
                    double a = tail*(1-u);
                    double width = .88*(1-.52*a);
                    double fold = Math.sin(Math.PI*u);
                    return new PathRibbon.Edge(new Vec3(side*(.26+.19*fold),
                            (1-v-.5)*width + side*.38*fold - a*path.y,-a*distance),
                            v > .5f ? paint.body() : paint.silk(),alpha*tail);
                });
            }
            var crease = new Matrix4f(landing).rotateY(side*(1.1f-.58f*smooth(p*2)))
                    .scale(side,1,1).translate(spread*(.51f-.31f*close),0,0);
            InkLeaf.MANTLE.stamp(folds,crease,spread*(.93f-.73f*close),2.07f,paint.silk(),paint.body(),alpha);
            if (fine) InkLeaf.SPRAY.stamp(folds,crease,1.02f,1.68f+.57f*p,paint.light(),paint.silk(),alpha);
        }
    }

    /** Crisp outer 8-block detection range ring when UE5 word_astral_scan owns the main visual. */
    private static void scanBoundary(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers,
                                     Matrix4f base, Layer shape, float p, float alpha, Paint paint) {
        float radius = (float) shape.size();
        float reach = radius * Math.min(1, .08f + 1.12f * p);
        var wave = new Matrix4f(base).rotateX(-1.5708f);
        var out = paper(buffers);
        double span = Math.PI * .5;
        for (int i = 0; i < 4; i++) {
            wave.rotateZ((float) span);
            arc(out, wave, 10, reach - .04f, .048f, .04, span - .08, paint, alpha);
            var tick = new Matrix4f(wave).translate(reach - .14f, 0, 0);
            gem(out, tick, 0, 0, .14f, .062f, paint.body(), paint.light(), alpha);
        }
    }

    private static void scan(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, Layer shape, float p, float alpha,
                             boolean fine, Paint paint) {
        float radius = (float)shape.size();
        float reach = radius * Math.min(1, .04f + 1.14f * p);
        float depth = Math.min(.81f,reach*.54f);
        var wave = new Matrix4f(base).rotateX(-1.5708f);
        int sectors = fine ? 8 : 4;
        double span = 2*Math.PI / sectors;
        var facing = InkLeaf.relief(buffers);
        for (int i = 0; i < sectors; i++) {
            wave.rotateZ((float)span);
            InkLeaf.CREST.mesh(facing,wave,fine ? 9 : 7,2,(u,v) -> {
                double a = span*u;
                double d = reach - v*depth;
                return new PathRibbon.Edge(new Vec3(d*Math.cos(a),d*Math.sin(a),.31*(1-v)),
                        v > .5f ? paint.body() : paint.silk(),alpha*(1-v*.67f));
            });
            if (i % (sectors/4) == 0) {
                var eye = new Matrix4f(wave).translate(Math.min(reach*.83f,.91f),0,0)
                        .rotateZ(1.5708f).rotateX(1.57f);
                InkLeaf.BEACON.stamp(facing,eye,.72f,.41f,paint.light(),paint.body(),alpha);
            }
        }
        var out = paper(buffers);
        for (int i = 0; i < sectors; i++) {
            wave.rotateZ((float)span);
            arc(out,wave,8,reach-.091f,.087f,.02,span-.04,paint,.96f*alpha);
            var tick = new Matrix4f(wave).translate(reach-.19f,0,0);
            gem(out,tick,0,0,.18f,.089f,paint.body(),paint.light(),alpha);
        }
    }

    /** Five dark folds close at the cast point and stay behind when the player moves. */
    private static void veil(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, Layer shape, float p, float alpha,
                             boolean fine, Paint paint) {
        float close = smooth(p*1.25f);
        float radius = (float)shape.size() * (1 - .79f*close);
        int dusk = VisualMath.mixRgb(paint.body(),0x17112E,.58f);
        var silk = InkLeaf.motion(buffers);
        for (int i = 0; i < 5; i++) {
            var leaf = new Matrix4f(base).translate(0,.052f-.29f*p,0)
                    .rotateY(1.2566371f*i+1.94f*p);
            InkLeaf.PLUME.mesh(silk,leaf,fine ? 9 : 6,3,(u,v) -> {
                double turn = u*2.31 + (v-.5)*.97;
                double d = radius*(.78+.28*Math.sin(u*Math.PI));
                double h = (u-.5)*1.51 + (.5-v)*1.08;
                return new PathRibbon.Edge(new Vec3(d*Math.sin(turn),h,d*Math.cos(turn)),
                        v > .5f ? dusk : paint.body(),.83f*alpha);
            });
            if (fine) {
                var trailing = new Matrix4f(leaf).translate(0,.41f-.74f*close,radius).rotateZ(p);
                InkLeaf.DUST.stamp(silk,trailing,.97f,.87f,paint.silk(),paint.body(),alpha*.67f);
            }
        }
    }

    /** 缃?uses the support point. 闄?uses the caster's centre. The existing decoy renderer owns the body. */
    private static void reveal(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, boolean feet, float p, float alpha,
                               boolean fine, Paint paint) {
        var pose = new Matrix4f(base).translate(0,feet ? .9f : 0,0);
        float peel = smooth((p-.16f)*1.29f);
        var mirrors = InkLeaf.relief(buffers);
        for (int i = 0; i < 3; i++) {
            var face = new Matrix4f(pose).rotateY(2.0944f*i+.47f*peel)
                    .translate(0,.24f+.41f*peel,.44f+.38f*peel);
            float w = .61f*(1-.81f*peel);
            InkLeaf.VEIL.stamp(mirrors,face,w,w,paint.light(),paint.body(),alpha*(1-peel));
        }
        for (int i = 0; i < (fine ? 12 : 6); i++) {
            float t = smooth(1.4f*p - (i%3)*.14f);
            var slice = new Matrix4f(pose).rotateY(i*2.39996f+t*.71f)
                    .translate(0,-.74f+(i%6)*.184f+.36f*t,.52f+.37f*t)
                    .rotateZ(t*1.54f+i*.52f).rotateY(t*2.12f);
            float w = .32f*(1-t);
            InkLeaf.PLATE.stamp(mirrors,slice,w,w*1.51f,paint.silk(),paint.body(),alpha);
        }
        if (fine) {
            var scatter = InkLeaf.motion(buffers);
            for (int i = 0; i < 3; i++) {
                var cloud = new Matrix4f(pose).rotateY(i*2.0944f).translate(0,peel*.36f,.43f);
                InkLeaf.SPRAY.stamp(scatter,cloud,1.34f,1.97f,paint.light(),paint.silk(),alpha*peel);
            }
        }
    }
}
