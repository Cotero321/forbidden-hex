package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Layer;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.example.akaishi.forbidden.wand.WandItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;
import static com.example.akaishi.forbidden.visual.api.math.FxEnvelope.smooth;

/** Short, server-confirmed onsets. Their fading strokes carry no estimate of remaining buffs. */
final class InkBlessings {
    private InkBlessings() {}

    static boolean paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail) {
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
            case "inward_motes" -> heal(buffers, base, shape, event.amountRatio(), p, alpha, fine, paint);
            case "guard_link" -> knot(frame, buffers, event, p, alpha, fine, paint);
            case "cleansing_ring" -> cleanse(buffers, base, shape, p, alpha, fine, paint);
            case "outlet_satellites" -> satellites(frame, buffers, event, shape, p, alpha, fine, paint);
            case "counter_arc" -> counter(frame, buffers, event, shape, p, alpha, fine, paint);
            case "safe_blink_path" -> fold(buffers, base, event, shape, age, p, alpha, fine, paint);
            case "visible_scan" -> {
                // Only the caster sees a scan. No target positions or client-side entity search.
                var player = Minecraft.getInstance().player;
                if (player != null && player.getId() == event.casterId())
                    scan(buffers, base, shape, p, alpha, fine, paint);
            }
            case "conceal_ripple" -> veil(buffers, base, shape, p, alpha, fine, paint);
            case "decoy_outline" -> reveal(buffers, base, event.targetId() < 0, p, alpha, fine, paint);
            default -> { return false; }
        }
        return true;
    }

    /** Each leaf travels up and back into the body. The paid fraction limits the number of leaves. */
    private static void heal(BufferSource buffers, Matrix4f base, Layer shape, float fraction,
                             float p, float alpha, boolean fine, Paint paint) {
        var out = paper(buffers);
        int count = Math.max(1, Math.round((fine ? shape.count() : 3) * fraction));
        var sap = new Paint(paint.bank(), paint.body(), VisualMath.mixRgb(paint.silk(), 0xB4FF88, .45f), paint.light());
        for (int i = 0; i < count; i++) {
            float t = (p - (i % 3) * .072f) / .86f;
            if (t < 0 || t >= 1) continue;
            float curl = smooth((t - .16f) * 1.33f);
            float grow = smooth(t * 4) * (1 - .64f * curl);
            float r = (float)shape.size() * (1.46f - .98f * curl);
            float y = -.73f + 1.31f * smooth(t) - .22f * t*t;
            var turn = new Matrix4f(base).rotateY(i * 2.39996f - 1.05f * t);
            var bud = new Matrix4f(turn).translate(r, y, 0).rotateZ(1.06f + 1.73f*curl);
            leaf(out, bud, .41f * grow, .106f * grow, alpha, sap);
            if (fine) {
                curve(out, turn, 10, sap.body(), sap.silk(), alpha*grow, .018,
                        r-.19, y-.27, r-.01, y-.14, r+.08, y-.07, r, y);
                glint(out, bud, .19f*grow, .135f, (.037f + i%2*.035f)*grow, alpha, sap);
            }
        }
        for (int i = 0; i < 2; i++) {
            var arc = new Matrix4f(base).translate(0, -.56f + p*.94f, 0)
                    .rotateY(i*3.14159f + p*2.38f).rotateX(-1.27f);
            crescent(out, arc, fine ? 16 : 8, .67f-.29f*smooth(p), .048f*(1-p),
                    -.27, 2.72, paint.body(), sap.light(), alpha);
        }
        if (fine) for (int i = 0; i < 2; i++) {
            var halo = new Matrix4f(base).rotateY(i*3.14159f+.53f).translate(0,-.47f+.82f*p,.37f);
            light(buffers, halo, .56f, .39f*alpha, sap.silk());
        }
    }

    /** Tie just the final span. The paid attachment already draws the intervening filament. */
    private static void knot(Frame frame, BufferSource buffers, ReworkCastFx event, float p, float alpha,
                             boolean fine, Paint paint) {
        Vec3 back = event.a().subtract(event.b());
        if (back.lengthSqr() < .01) return;
        var axis = back.normalize();
        var side = axis.cross(Math.abs(axis.y) > .95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        var up = side.cross(axis);
        var base = frame.poseStack().last().pose();
        var surface = paper(buffers);
        double reach = Math.min(1.17, back.length() * .8);
        double lift = .17 * smooth(p * 3);
        for (int i = 0; i < 2; i++) {
            double wing = (i == 0 ? -1 : 1) * (.83 - .41 * smooth(p * 2.33f));
            for (int band = 0; band < (fine ? 2 : 1); band++) {
                boolean silk = band == 1;
                PathRibbon.emit(surface, base, fine ? 22 : 12, .22 + .78 * smooth(p * 3), 0, u -> {
                    double a = u * Math.PI * 2;
                    var at = axis.scale(reach * (.55 + .27 * Math.cos(a)))
                            .add(side.scale(wing * Math.sin(a))).add(up.scale(lift + .28 * Math.sin(2 * a)));
                    var half = up.add(side.scale(.23 * Math.sin(a))).scale(.055 * Math.sin(u * Math.PI));
                    return silk ? stroke(at.add(half.scale(.73)), half.scale(.28), paint.silk(), paint.light(), alpha)
                            : stroke(at, half, paint.bank(), paint.body(), alpha);
                });
            }
        }
        Vec3 at = axis.scale(reach * .82).add(up.scale(lift));
        var lock = new Matrix4f(base).translate((float)at.x,(float)at.y,(float)at.z)
                .rotate(frame.camera().rotation()).rotateZ(.7854f);
        float size = .17f * smooth((p-.11f)*3);
        gem(surface,lock,0,0,size,size,paint.bank(),paint.silk(),alpha);
        glint(surface,lock,0,0,size*1.22f,alpha,paint);
        if (fine) light(buffers,lock,size*2.83f,alpha*.65f,paint.body());
    }

    /** Three broken waterlines lift clear of the shoulders. Stars peel off the foremost edge. */
    private static void cleanse(BufferSource buffers, Matrix4f base, Layer shape, float p, float alpha,
                                boolean fine, Paint paint) {
        var out = paper(buffers);
        for (int i = 0; i < shape.count(); i++) {
            float t = (p - .115f * i) / .77f;
            if (t < 0 || t >= 1) continue;
            float lift = smooth(t);
            float r = .47f + .22f * lift + .041f * i;
            float strength = alpha * (1 - smooth((t - .58f) / .42f));
            var band = new Matrix4f(base).translate(0,-.72f+1.64f*lift,0).rotateY(i*2.0944f+1.3f*t);
            PathRibbon.emit(out, band, fine ? 23 : 12, 1, 1, u -> {
                double angle = 4.89*u;
                var axis = new Vec3(Math.cos(angle),0,Math.sin(angle));
                double wave = .073 * Math.sin(2*angle + t*2.45);
                var width = axis.scale(shape.width()).add(0,.084*(1-lift*.62),0);
                return stroke(axis.scale(r).add(0,wave,0), width.scale(4*u*(1-u)), paint.bank(),paint.silk(),strength);
            });
            if (!fine) continue;
            var edge = new Matrix4f(band).rotateX(1.5708f);
            crescent(out, edge, 17, r+.049f, .013f, .23, 4.28, paint.silk(),paint.light(),strength);
            for (int k = 0; k < 3; k++) {
                var drop = new Matrix4f(band).rotateY(-.78f-k*1.42f)
                        .translate(r+.036f, .082f+.29f*lift + .058f*k,0).rotateY(1.24f);
                glint(out,drop,0,0,k == 1 ? .11f : .052f,strength,paint);
                gem(out,drop,0,-.13f,.011f,.14f,paint.body(),paint.silk(),strength);
            }
        }
    }

    /** Held-wand check guards against conjuring a free-standing effect after an item swap. */
    private static void satellites(Frame frame, BufferSource buffers, ReworkCastFx event, Layer shape,
                                   float p, float alpha, boolean fine, Paint paint) {
        if (!(frame.level().getEntity(event.casterId()) instanceof LivingEntity caster)
                || !caster.isAlive() || !(caster.getItemInHand(event.hand()).getItem() instanceof WandItem)) return;
        float pull = smooth((p - .56f) / .4f);
        float radius = (float)shape.size() * (.36f + .96f * smooth(p * 3) - .99f * pull);
        var face = new Matrix4f(frame.poseStack().last().pose()).rotate(frame.camera().rotation());
        var orbit = new Matrix4f(face).rotateZ(.45f).rotateX(.72f).rotateZ(p * 7);
        var out = paper(buffers);
        for (int i = 0; i < shape.count(); i++) {
            var arm = new Matrix4f(orbit).rotateZ(i * (float)(Math.PI * 2 / shape.count()));
            crescent(out,arm,11,radius,.023f,-2.16,2.21,paint.bank(),paint.silk(),alpha);
            if (fine) crescent(out,arm,8,radius+.025f,.007f,-1.47,1.33,paint.body(),paint.light(),alpha);
            var star = arm.translate(radius, 0, 0).rotateZ(.7854f);
            float size = (float)shape.width() * (1.42f-.94f*pull);
            gem(out,star,0,0,size,size,paint.bank(),paint.body(),alpha);
            glint(out,star,0,0,size*1.57f,alpha,paint);
        }
        glint(out,face,0,0,.18f*pull,alpha,paint);
        if (fine) light(buffers,face,.33f,.38f*alpha,paint.silk());
    }

    /** A hooked arc draws back and locks in front of the chest. It cannot imply a retaliation. */
    private static void counter(Frame frame, BufferSource buffers, ReworkCastFx event, Layer shape,
                                float p, float alpha, boolean fine, Paint paint) {
        var caster = frame.level().getEntity(event.casterId());
        float yaw = caster == null ? 0 : (float)Math.toRadians(caster.getViewYRot(frame.partialTick()));
        float open = smooth(p * 3.6f);
        var stance = new Matrix4f(frame.poseStack().last().pose()).rotateY(-yaw)
                .translate(0, .06f, .38f + .25f * open).rotateZ(.46f * (1 - open));
        float r = (float)shape.size() * (.66f + .34f * open);
        var out = paper(buffers);
        for (int i = 0; i < 2; i++) {
            var side = new Matrix4f(stance).rotateZ(i*3.14159f).rotateY(.58f).scale(r);
            float span = 1.4f+1.24f*open;
            crescent(out,side,16,1,.143f,-.76,span,paint.bank(),paint.body(),alpha);
            crescent(out,side,14,1.095f,.036f,-.57,span*.92,paint.silk(),paint.light(),alpha);
            var hook = new Matrix4f(side).rotateZ(span-.76f).translate(1,0,0);
            curve(out,hook,10,paint.bank(),paint.light(),alpha,.077, 0,-.45, .09,.38,-.51,.06,-.39,-.24);
            if (fine) {
                glint(out,hook,-.39f,-.24f,.21f,alpha,paint);
                curve(out,side,9,paint.body(),paint.silk(),alpha,.044, .63,-.34, .84,.14,.37,.51,.03,.52);
            }
        }
        var lock = new Matrix4f(stance).rotateZ(.7854f);
        gem(out,lock,0,0,.124f,.124f,paint.bank(),paint.body(),alpha*open);
        glint(out,lock,0,0,.181f,alpha*open,paint);
        if (fine) light(buffers,stance,r,.47f*alpha,paint.body());
    }

    /** The actual start and landing centres bound the rails, also for shortened shifts. */
    private static void fold(BufferSource buffers, Matrix4f base, ReworkCastFx event, Layer shape,
                             float age, float p, float alpha, boolean fine, Paint paint) {
        Vec3 path = event.b().subtract(event.a());
        float distance = (float)path.horizontalDistance();
        if (distance < .01f) return;
        var landing = new Matrix4f(base).rotateY((float)Math.atan2(path.x, path.z));
        float tail = 1 - smooth(age / shape.ticks());
        float spread = .47f + .31f * smooth(p * 3.8f);
        var out = paper(buffers);
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            if (tail > 0) {
                // The two folds face each other. Only one crease spans the full journey.
                var depart = new Matrix4f(landing).translate(0,-(float)path.y,-distance)
                        .rotateY(-side*.92f).scale(side*.57f,.91f,1);
                curve(out,depart,14,paint.bank(),paint.silk(),tail,.084,
                        .03,-.89,1.28,-.31,.68,.42,.06,.99);
                for (int j = 0; j < (fine ? 2 : 1); j++) {
                    boolean major = j == 0;
                    float swing = major ? side*.32f : -side*.46f;
                    float amount = tail * (major ? (side < 0 ? .91f : 1) : (side < 0 ? .61f : .47f));
                    var rail = new Matrix4f(landing).translate(side*.31f,0,0);
                    PathRibbon.emit(out, rail, 14, 1, 0, u -> {
                        double t = amount*u;
                        double turn = Math.sin(Math.PI*u);
                        double rise = swing*(1.08+Math.sin(u*6.28-1.87))*(1-u*.68);
                        var at = new Vec3(side*(.075*turn-.11*u),rise-t*path.y,-distance*t);
                        double width = (major ? .079 : .031)*turn*(1.48-u);
                        return stroke(at,new Vec3(width*side*.46,width,0),paint.bank(),
                                major ? paint.silk() : paint.light(),tail*(major ? .92f : .61f));
                    });
                }
            }
            var crease = new Matrix4f(landing).rotateY(side * (1.18f - .67f * smooth(p * 2)))
                    .scale(side*spread, .96f, 1);
            curve(out,crease,14,paint.bank(),paint.body(),alpha,.097, .04,-.91,1.07,-.31,.74,.41,.17,1.09);
            curve(out,crease,11,paint.silk(),paint.light(),alpha,.029, .03,-.78,1.1,-.34,.91,.61,.18,1.06);
            if (fine) for (int j = 0; j < 4; j++) {
                var chip = new Matrix4f(crease).translate(.56f,-.52f+.32f*j+.28f*p,0).rotateY(1.32f*p);
                gem(out,chip,0,0,.077f,.23f*(1-p),paint.body(),paint.light(),alpha);
            }
        }
    }

    private static void scan(BufferSource buffers, Matrix4f base, Layer shape, float p, float alpha,
                             boolean fine, Paint paint) {
        float reach = (float)shape.size() * Math.min(1, .04f + 1.14f * p);
        var out = paper(buffers);
        var wave = new Matrix4f(base).rotateX(-1.5708f);
        int sectors = fine ? 8 : 4;
        double span = 2*Math.PI / sectors;
        for (int i = 0; i < sectors; i++) {
            wave.rotateZ((float)span);
            crescent(out,wave,9,reach-.12f,.12f,0,span,paint.body(),paint.silk(),alpha*.76f);
            if (fine) crescent(out,wave,8,reach-.32f,.036f,.13,span-.22,paint.bank(),paint.light(),alpha);
            gem(out,wave,reach-.15f,0,.15f,.065f,paint.body(),paint.light(),alpha);
            var eye = new Matrix4f(wave).translate(Math.min(reach*.8f, .96f),0,0).rotateX(1.57f);
            if ((i & 1) == 0) {
                for (int s = -1; s <= 1; s += 2)
                    curve(out,eye,9,paint.bank(),paint.silk(),alpha,.024, -.29,0,-.1,.23*s,.15,.19*s,.29,0);
                glint(out,eye,0,0,.13f*(1-p),alpha,paint);
            }
        }
    }

    /** Five dark folds close at the cast point and stay behind when the player moves. */
    private static void veil(BufferSource buffers, Matrix4f base, Layer shape, float p, float alpha,
                             boolean fine, Paint paint) {
        var out = paper(buffers);
        float radius = (float)shape.size() * (1 - .82f * smooth(p));
        int dusk = VisualMath.mixRgb(paint.body(), 0x161129, .67f);
        for (int i = 0; i < 5; i++) {
            var leaf = new Matrix4f(base).translate(0,.47f-1.08f*p,0)
                    .rotateY(1.2566371f*i+1.37f*p).translate(radius*.72f,0,0).rotateY(1.29f).scale(radius);
            curve(out,leaf,14,paint.bank(),dusk,alpha*.92f,.246, -.73,-.97,1.53,-.88,-.52,.63,1.03,.91);
            curve(out,leaf,11,dusk,paint.silk(),alpha*.88f,.037, -.66,-.88,1.18,-.88,-.7,.53,1.08,.98);
            if (fine) {
                curve(out,leaf,9,paint.bank(),paint.body(),alpha,.065, .14,-.19,.98,-.48,.1,.68,1.48,.78);
                gem(out,leaf,.89f,.74f,.043f,.17f,paint.body(),paint.light(),alpha);
            }
        }
    }

    /** 置 uses the support point. 附 uses the caster's centre. The existing decoy renderer owns the body. */
    private static void reveal(BufferSource buffers, Matrix4f base, boolean feet, float p, float alpha,
                               boolean fine, Paint paint) {
        var out = paper(buffers);
        var pose = new Matrix4f(base).translate(0,feet ? .9f : 0,0);
        int count = fine ? 12 : 6;
        for (int i = 0; i < count; i++) {
            float t = smooth(1.4f*p - (i%3)*.14f);
            var slice = new Matrix4f(pose).rotateY(i*2.39996f + t*.27f)
                    .translate(.49f + .36f*t,-.77f + (i%6)*.266f + .31f*t,0).rotateY(1.57f);
            gem(out,slice,0,0,.237f*(1-t),.133f,paint.bank(),paint.body(),alpha);
            curve(out,slice,5,paint.body(),paint.silk(),alpha,.015, -.3,.01,-.07,.09,.14,-.06,.27,.03);
        }
    }
}
