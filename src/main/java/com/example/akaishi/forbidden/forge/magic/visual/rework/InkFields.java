package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkSchedule;
import com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan.Footprint;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.multiplayer.ClientLevel;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.function.DoubleFunction;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** Placement strokes in world space. Contact and successful application have separate receipts. */
final class InkFields {
    private InkFields() {}

    // Snow's visible top is one eighth above its collision surface. Follow only that discrepancy,
    // never snap a paid footprint up a step or search through terrain for a new support.
    static float groundLift(VisualPipelineFrame frame, Vec3 at) {
        var pos = BlockPos.containing(at.x, at.y + .001, at.z);
        if (frame.level().hasChunkAt(pos)) {
            var state = frame.level().getBlockState(pos);
            if (state.is(Blocks.SNOW)) {
                double snow = pos.getY() + state.getValue(SnowLayerBlock.LAYERS) * .125 - at.y;
                if (snow > 0 && snow <= .126) return .025f + (float)snow;
            }
        }
        return .025f;
    }

    /** A dark inner bank and a light edge at the server radius. */
    static void groundArc(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, Vec3 at, float radius, float width,
                          float alpha, int rgb, boolean dark, float start, float sweep, float detail) {
        int segments = Math.max(4, Math.round((detail > .5f ? 48 : 32) * sweep / 360));
        groundStroke(frame, buffers, matrix, at, segments, sweep == 360, alpha, rgb, dark, t -> {
            double angle = Math.toRadians(start + sweep * t);
            var radial = new Vec3(Math.cos(angle), 0, -Math.sin(angle));
            return new Bank(radial.scale(Math.max(0, radius - width)), radial.scale(radius));
        });
    }

    private record Bank(Vec3 inner, Vec3 outer) {}

    private static void groundStroke(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, Vec3 at, int segments,
                                     boolean loop, float alpha, int rgb, boolean dark, DoubleFunction<Bank> path) {
        // Both ends of a segment crossing the lip of a snow layer must clear it. Otherwise interpolation
        // buries the stroke for up to half a block. A neighbouring sample can raise it by at most 1/8.
        var banks = new Bank[segments + 1];
        var height = new float[segments + 1];
        for (int i = 0; i <= segments; i++) {
            var bank = path.apply((double)i / segments);
            banks[i] = bank;
            height[i] = groundLift(frame, at.add(bank.outer()));
        }
        var view = frame.camera().getPosition().subtract(at);
        int shade = VisualMath.mixRgb(rgb, 0x10152A, dark ? .18f : .66f);
        int tip = VisualMath.mixRgb(rgb, 0xFFF4DD, dark ? .46f : .69f);
        var surface = buffers;
        PathRibbon.emit(surface, matrix, segments, 1, 1, t -> {
            int i = (int)Math.round(t * segments);
            Bank bank = banks[i];
            float before = height[i > 0 ? i - 1 : loop ? segments - 1 : i];
            float after = height[i < segments ? i + 1 : loop ? 1 : i];
            float lift = Math.max(height[i], Math.max(before, after));
            // Raise the far edge. A fixed bevel on the near side disappears at shallow viewing angles.
            Vec3 across = bank.outer().subtract(bank.inner()).normalize();
            double tilt = .041 * across.dot(view.subtract(bank.outer()).normalize());
            return new PathRibbon.Section(
                    new PathRibbon.Edge(bank.inner().add(0, lift + Math.max(0, tilt), 0), shade, alpha),
                    new PathRibbon.Edge(bank.outer().add(0, lift + Math.max(0, -tilt), 0), tip, alpha));
        });
    }

    static boolean warning(ReworkFxDirector.Cue cue) {
        return cue.event().phase() == ReworkCastFx.Phase.PULSE && cue.event().amountRatio() == 0
                && InkFlight.rain(cue.style().descriptor());
    }

    static int pulseTicks(ReworkFxDirector.Style style, ReworkCastFx event) {
        var d = style.descriptor();
        if (InkFlight.rain(d)) {
            if (event.amountRatio() != 0) return 5;
            // This server supplies the column's support as A and the launch point as B.
            // Older receipts with the caster as A must not create a warning at their feet.
            Vec3 span = event.b().subtract(event.a());
            if (event.targetId() != ReworkCastFx.FIELD_GEOMETRY || span.horizontalDistanceSqr() > 1e-8
                    || span.y <= 0 || span.y > 8.001) return 0;
            return (int)Math.ceil(span.y * 2);
        }
        if (style.delivery().equals(WordKey.CHANNEL.label())) return 10;
        if (d == null) return 4;
        var effect = d.effects().get(event.effectIndex());
        var clock = effect.clock();
        if (effect.space().footprint() == Footprint.VORTEX) {
            int k = event.reason();
            if (k < 0 || k >= clock.pulses().size()) return 0;
            return Math.max(1, clock.pulses().get(k).localWindowTicks());
        }
        if (effect.space().footprint() == Footprint.RISE) return 10;
        if (effect.space().footprint() == Footprint.WAVE) return 2;
        boolean echo = clock.topology() == ReworkSchedule.Topology.ECHO;
        // A falling echo also emits a launch pulse. Only the contacts leave ink.
        if (event.amountRatio() == 0 && (echo || clock.anchor() == ReworkSchedule.Anchor.TRIGGER)) return 0;
        return echo || clock.anchor() == ReworkSchedule.Anchor.TRIGGER ? 6 : 4;
    }

    static boolean supportLost(ClientLevel level, ReworkCastFx event) {
        // Recheck the short vertical column once per tick. Don't move the mark to a new, unconfirmed face.
        if (!level.hasChunkAt(BlockPos.containing(event.a()))) return true;
        var caster = level.getEntity(event.casterId());
        if (caster == null) return true;
        var hit = level.clip(new ClipContext(event.b(), event.a().add(0, -.001, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        return hit.getType() != HitResult.Type.BLOCK || hit.getLocation().distanceToSqr(event.a()) > 1e-8;
    }

    static boolean pulse(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        var style = cue.style();
        var d = style.descriptor();
        if (d == null) return false;
        var e = cue.event();
        var effect = d.effects().get(e.effectIndex());
        boolean rain = InkFlight.rain(d);
        boolean echo = effect.clock().topology()==ReworkSchedule.Topology.ECHO;
        boolean trigger = effect.clock().anchor()==ReworkSchedule.Anchor.TRIGGER;
        if (!rain && !echo && !trigger) return false;
        float p = age/cue.ticks();
        float ease = 1-(1-p)*(1-p);
        var matrix = frame.poseStack().last().pose();
        boolean preview = warning(cue);
        var at = preview ? e.a() : e.b();
        var contact = new Matrix4f(matrix).translate(0,(float)(at.y-e.b().y),0);
        var ground = new Matrix4f(contact).translate(0,groundLift(frame,at),0).rotateX((float)-Math.PI/2);
        var key = rain ? WordKey.RAIN : echo ? WordKey.ECHO : WordKey.TRIGGER;
        String ink = d.inks().getOrDefault(key.word().id(),style.inkId());
        var entry = MagicInkTable.get(ink);
        int accent = entry == null ? style.ink() : entry.rgb();
        boolean dark = ReworkFxDescriptor.darkBody(ink);
        if (rain) {
            rain(frame,buffers,cue,ground,preview,p,ease,detail,accent);
            return true;
        }
        if (trigger && e.targetId() == ReworkCastFx.FIELD_GEOMETRY && Math.abs(e.a().y-e.b().y) < 1e-5
                && e.a().distanceToSqr(e.b()) <= 16 * 16) {
            var start = e.a().subtract(e.b());
            var tip = start.scale(1-ease);
            var nib = new Matrix4f(matrix).translate((float)tip.x,groundLift(frame,e.b().add(tip))+.02f,(float)tip.z);
            var view = frame.camera().getPosition().subtract(e.b()).subtract(tip);
            Vec3 stroke = start.scale(Math.min(ease,.82f));
            ribbon(buffers,nib,stroke,view,VisualMath.mixRgb(accent,0x10152A,.46f),
                    1-p*p,.039f,true,EnergyGeometry.WHITE);
            ribbon(buffers,nib,stroke,view,accent,1-p*p,.074f,true);
            nib.rotate(frame.camera().rotation());
            dot(buffers,nib,.051f*(1-p*p),1-p,accent,dark);
            body(buffers,nib,ink,.13f*(1-p),1-p,accent);
        }
        float radius = .07f + ease * (echo ? .68f : .48f);
        float width = Math.min(radius*.6f,.058f-.022f*p);
        float turn = echo && e.reason()==1 ? -32 : 32;
        boolean ue5 = ReworkFxDirector.hasAsset(ReworkFxDirector.FX_FIELD_SANCTUM);
        for (int i=0; i<3; i++) {
            float angle = 120*i+turn*ease+e.reason()*47;
            groundArc(frame,buffers,contact,at,radius,width,(1-p*p)*(ue5 ? .58f : .95f),
                    style.ink(),effect.darkBody(),angle,102-44*p,.5f);
            if (detail>.5f && !ue5) {
                var flick = new Matrix4f(ground).rotateZ((float)Math.toRadians(angle))
                        .translate(radius+.075f*ease,0,.24f*p*(1-p)).scale(1.45f,.55f,1);
                body(buffers,flick,ink,.063f,1-p,accent);
            }
        }
        return true;
    }

    /** The open calyx marks the verified column only. Splash at a real landing, never a predicted target. */
    private static void rain(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, Matrix4f ground,
                             boolean warning, float t, float ease, float detail, int accent) {
        int k = cue.event().reason();
        var d = cue.style().descriptor();
        float weight = InkFlight.rainWeight(d,k);
        float reach = .375f * ReworkWorldAmounts.hp(d.effects().get(0).space().radius());
        float size = Math.min(reach,.43f+.19f*weight);
        var p = InkBrush.Paint.from(accent);
        var sheet = InkLeaf.surface(buffers);
        if (warning) {
            float r = size * (.79f-.41f*ease);
            // Three inward folds at the support close around an empty centre.
            for (int i=0; i<3; i++) {
                var cup = new Matrix4f(ground).rotateZ(i*2.0944f+k*.48f+.66f*ease);
                InkLeaf.LUNE.mesh(sheet,cup,4,2,(u,v) -> {
                    double angle = (u-.5)*1.83;
                    double x = r*(1-.66*v);
                    double z = r*(1-v)*(.21+.16*t);
                    return new PathRibbon.Edge(new Vec3(x*Math.cos(angle),x*Math.sin(angle),z),
                            v>.5f ? p.silk() : p.body(),.86f+.14f*t);
                });
            }
            if (detail > .5f) {
                var out = InkBrush.paper(buffers);
                for (int i=0; i<3; i++) {
                    var key = new Matrix4f(ground).rotateZ(i*2.0944f+k*.48f+.66f*ease+1.0472f)
                            .translate(.75f*r,0,.092f*r);
                    InkBrush.gem(out,key,0,0,.24f*r,.123f*r,p.silk(),p.light(),.83f+.17f*t);
                }
            }
            return;
        }
        float rise = 4*t*(1-t);
        float r = size*(.18f+.79f*ease);
        float fade = 1-t*t;
        if (ReworkFxDirector.hasAsset(ReworkFxDirector.FX_SKYFALL_PLUNGE)) {
            InkBrush.arc(InkBrush.paper(buffers), ground, 16, Math.max(.12f, r), .040f, 0, Math.PI * 2, p, fade * .52f);
            return;
        }
        // Leave the middle open once the head passes. Pitch unequal fans back into the air.
        for (int i=0; i<3; i++) {
            var cup = new Matrix4f(ground).rotateZ(i*2.0944f+k*.48f);
            float lift = size * (i == 0 ? .97f : i == 1 ? .63f : .74f);
            InkLeaf.SPLASH.mesh(sheet,cup,detail > .5f ? 5 : 3,2,(u,v) -> {
                double a = (u-.5)*2.23+.32*v;
                double x = r*(1-v*(.79-.47*ease));
                double z = lift*(1-v)*(.17+.83*rise);
                int dye = v == 0 ? p.light() : v == 1 ? p.body() : p.silk();
                return new PathRibbon.Edge(new Vec3(x*Math.cos(a),x*Math.sin(a),z),dye,fade);
            });
        }
        if (detail > .5f) {
            var mist = InkLeaf.motion(buffers);
            float w = 2*r;
            InkLeaf.SPRAY.stamp(mist,new Matrix4f(ground).translate(0,0,.38f*size*rise),
                    w,w,p.silk(),accent,fade);
            var flash = new Matrix4f(frame.poseStack().last().pose()).rotate(frame.camera().rotation());
            InkLeaf.FLARE.stamp(mist,flash,size*1.48f,size,p.light(),p.body(),fade*(1-ease));
        }
    }

    /** A and B are the ends of the visible centreline. Both long edges share its clipped extent. */
    static boolean linearBoundary(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, float age, float alpha,
                                  float detail) {
        var e = cue.event();
        if (e.phase()!=ReworkCastFx.Phase.ARM) return false;
        var effect = cue.style().descriptor().effects().get(0);
        var space = effect.space();
        boolean curtain = space.footprint()==Footprint.CURTAIN;
        if (!curtain && space.footprint()!=Footprint.LINE) return false;
        var line = e.a().subtract(e.b());
        float length = ReworkWorldAmounts.hp(space.dimensions().get(curtain ? "width" : "lineLength"));
        if (e.targetId() != ReworkCastFx.FIELD_GEOMETRY || Math.abs(line.y) > 1e-5
                || line.length() > length + .001) return true;
        float half = curtain ? ReworkWorldAmounts.hp(space.dimensions().get("thickness"))*.5f
                : ReworkWorldAmounts.hp(space.radius());
        var matrix = frame.poseStack().last().pose();
        var up = new Vec3(0,1,0);
        var side = line.normalize().cross(up).scale(half);
        int rgb = cue.style().ink();
        float progress = e.amountRatio() > 0 ? 1 : Math.min(age, 1);
        var drawn = line.scale(.65 + .35 * progress);
        float angle = (float)Math.toDegrees(Math.atan2(-line.z, line.x));
        float boundary = alpha * (curtain ? 1 : .62f);
        for (int sign = -1; sign <= 1; sign += 2) {
            var offset = side.scale(sign);
            straightEdge(frame,buffers,matrix,e.b(),offset,drawn,rgb,boundary,effect.darkBody());
            var cap = sign < 0 ? drawn : Vec3.ZERO;
            if (curtain) {
                straightEdge(frame,buffers,matrix,e.b(),cap.add(offset),offset.scale(-2),rgb,alpha,effect.darkBody());
            } else {
                // The line test uses a distance to a clamped axis: each end has a semicircular cap.
                var end = new Matrix4f(matrix).translate((float)cap.x,0,(float)cap.z);
                groundArc(frame,buffers,end,e.b().add(cap),half+.018f,.036f,boundary*.88f,rgb,effect.darkBody(),
                        angle+sign*90,180,.5f);
            }
        }
        float height = curtain ? ReworkWorldAmounts.hp(space.dimensions().get("height")) : 0;
        // ARM refresh replaces the receipt when the span is clipped. Don't unfold again.
        float elapsed = e.amountRatio() > 0 ? age + Math.max(6,100-e.reason()) : age;
        InkSigil.ends(frame,buffers,matrix,e.b(),drawn,half,height,elapsed,alpha,detail,rgb);
        return true;
    }

    private static void straightEdge(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, Vec3 at,
                                     Vec3 from, Vec3 line, int rgb, float alpha, boolean dark) {
        if (line.lengthSqr() < 1e-6) return;
        int segments = Math.min(48, (int)Math.ceil(line.length()*4));
        var side = line.cross(new Vec3(0,1,0)).normalize().scale(.022);
        groundStroke(frame, buffers, matrix, at, segments, false, alpha*.93f, rgb, dark, t -> {
            var pos = from.add(line.scale(t));
            return new Bank(pos.subtract(side), pos.add(side));
        });
    }
}
