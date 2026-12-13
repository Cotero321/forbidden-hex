package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkSchedule;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.ssakuracotero.umbralib.api.client.geometry.EnergyGeometry;
import com.ssakuracotero.umbralib.api.client.geometry.PathRibbon;
import com.ssakuracotero.umbralib.api.client.render.EnergyRenderTypes;
import com.ssakuracotero.umbralib.api.client.render.PostCompositeLayer.Frame;
import com.ssakuracotero.umbralib.api.client.render.VisualMaterials;
import com.ssakuracotero.umbralib.api.math.FxEnvelope;
import com.ssakuracotero.umbralib.api.math.VisualMath;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** Camera-facing ink strokes on authoritative, collision-clipped segments. */
final class InkFlight {
    private InkFlight() {}

    static boolean burst(ReworkFxDescriptor d) {
        return d != null && d.effects().get(0).clock().topology() == ReworkSchedule.Topology.BURST;
    }

    static boolean rain(ReworkFxDescriptor d) {
        return d != null && d.effects().get(0).clock().topology() == ReworkSchedule.Topology.RAIN;
    }

    /** Relative to an even split. The six and twelve stroke tables use the same visual range. */
    static float rainWeight(ReworkFxDescriptor d, int index) {
        var clock = d.effects().get(0).clock();
        var pulses = clock.pulses();
        if (!clock.rampBound() || index < 0 || index >= pulses.size()) return 1;
        var fraction = pulses.get(index).amountFactor();
        return fraction.numerator().floatValue() * pulses.size() / fraction.denominator().floatValue();
    }

    private static int accent(ReworkFxDescriptor d, WordKey key, int fallback) {
        var ink = d.inks().get(key.word().id());
        var entry = ink == null ? null : MagicInkTable.get(ink);
        return entry == null ? fallback : entry.rgb();
    }

    static void prepare(BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float progress) {
        notches(buffers,matrix,cue,0,0,.35f+.4f*progress);
    }

    // Each angled notch peels away only on a confirmed release.
    static void release(BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float age) {
        notches(buffers,matrix,cue,cue.event().reason(),Math.min(1,age/3),Math.min(1,cue.ticks()-age));
    }

    private static void notches(BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue,
                                int shot, float peel, float opacity) {
        var d = cue.style().descriptor();
        int count = d.effects().get(0).clock().pulses().size();
        boolean ramp = d.inks().containsKey(WordKey.RAMP.word().id());
        int edge = accent(d, WordKey.BURST, cue.style().ink());
        int hook = accent(d, WordKey.RAMP, edge);
        int shade = VisualMath.mixRgb(edge, 0x10162A, .63f);
        int gleam = VisualMath.mixRgb(hook, 0xFFF6DA, .46f);
        var level = Minecraft.getInstance().level;
        var event = cue.event();
        boolean left = level != null && level.getEntity(event.casterId()) instanceof LivingEntity owner
                && ((owner.getMainArm() == HumanoidArm.LEFT) == (event.hand() == InteractionHand.MAIN_HAND));
        float side = left ? -1 : 1;
        for (int i = shot; i < count; i++) {
            float t = i == shot ? peel : 0;
            float length = ramp ? .036f + i * .018f : .052f;
            float fade = (1 - t) * opacity;
            if (fade <= 0) continue;
            var nib = new Matrix4f(matrix).rotateZ(side * (-.48f + i * .48f))
                    .translate(side * (.128f + t * t * .078f), 0, 0).scale(side, 1, 1).rotateZ(.36f - t);
            // One tapered hook per unspent pulse. The dark bank keeps pale inks legible against sky and snow.
            var band = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.PULSE_FRONT, EnergyGeometry.WHITE));
            PathRibbon.emit(band, nib, 5, 1, 1, u -> {
                double x = length * (u - .6);
                double y = .011 * (1 - 2*u) + length * .43 * Math.pow(u, 4);
                double width = .002 + .012 * Math.sin(Math.PI * u);
                return new PathRibbon.Section(new PathRibbon.Edge(new Vec3(x,y-width,0), shade, fade),
                        new PathRibbon.Edge(new Vec3(x,y+width,0), edge, fade));
            });
            dot(buffers,nib.translate(length*.4f,length*.43f-.011f,0),.009f,fade,gleam,false);
        }
    }

    static void paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, Vec3 visualOutlet, float age, float detail) {
        var e = cue.event();
        var style = cue.style();
        var d = style.descriptor();
        int rgb = style.ink();
        String ink = style.inkId();
        boolean dark = ReworkFxDescriptor.darkBody(ink);
        boolean rain = rain(d);
        boolean star = ink.equals("xing");
        float size = rain ? .83f * rainWeight(d,e.reason())
                : burst(d) && d.inks().containsKey(WordKey.RAMP.word().id()) ? .74f + .26f * e.reason() : 1;
        float fade = 1 - age / cue.ticks();
        // A head-on stroke is strongly foreshortened. Keep its silhouette until the tail fades.
        float width = (star ? .067f : .086f) * size * (.45f + .55f * fade);
        var fullSpan = (visualOutlet == null ? e.a() : visualOutlet).subtract(e.b());
        float tipProgress = Math.min(1, rain || visualOutlet != null ? age : age / 2);
        // A local departure is captured once. Retract its tail towards the confirmed endpoint.
        float withdraw = visualOutlet == null ? 0 : FxEnvelope.smooth((age - .7f) / (cue.ticks() - .7f));
        var span = fullSpan.scale(tipProgress - withdraw);
        var tipOffset = fullSpan.scale(1-tipProgress);
        var drawMatrix = move(frame.poseStack().last().pose(),tipOffset);
        var eye = frame.camera().getPosition().subtract(e.b()).subtract(tipOffset);
        var matrix = drawMatrix;
        if (star) {
            // Standard alpha holds the violet silhouette. Only the narrow star thread adds light.
            ribbon(buffers,matrix,span,eye,VisualMath.mixRgb(rgb,0x181437,.38f),.86f*fade,
                    width*.47f,true,EnergyGeometry.WHITE);
            ribbon(buffers,matrix,span,eye,rgb,.71f*fade,width,true);
            ribbon(buffers,matrix,span,eye,0xFFEDCB,.66f*fade,width*.13f,false,EnergyGeometry.WHITE);
        } else inkStroke(buffers,matrix,span,eye,rgb,.92f * fade,width,dark);
        if (rain && age < 1) {
            // One leading drop per column. Older segments are tails, even at reduced detail.
            var head = new Matrix4f(matrix).rotate(frame.camera().rotation());
            dot(buffers,head,.048f * size,fade,rgb,dark);
            if (detail > .5f) body(buffers,head.scale(.7f,1.45f,1),ink,.12f * size,fade*.74f,rgb);
        }
        if (detail > .5f) {
            var normal = fullSpan.cross(eye);
            if (normal.lengthSqr() < 1e-8) {
                normal = fullSpan.cross(Math.abs(fullSpan.normalize().y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
            }
            normal = normal.normalize();
            var offset = normal.scale(width * 1.18);
            ribbon(buffers,move(matrix,offset),span.scale(.68),eye,rgb,.45f * fade,width * .23f,dark);
            if (!star) ribbon(buffers,matrix,span,eye,0xfff4db,.78f * fade,width * .27f);
        }
        // Segments are historical strokes. Bright heads would duplicate at turns and penetrations.
        if (detail <= .5f) return;
        int marks = rain ? 1 : detail < 1 ? 2 : 4;
        for (int i = 0; i < marks; i++) {
            double u = (i + .5) / marks;
            float sign = (i & 1) == 0 ? 1 : -1;
            float x = sign * (.045f + age * .026f);
            float y = (float)Math.sin(i * 2.4 + e.worldTick() * .43) * .065f;
            float roll = i * 1.73f + age * .26f;
            switch (ink) {
                case "chi" -> y += age * .054f;
                case "rang" -> y -= age * age * .019f;
                case "ju" -> { x *= 1.5f; roll = .58f; }
                case "man" -> { x *= u; y += .08f * u; }
                case "shi" -> { x *= fade; y *= fade; }
                case "xu" -> { x = sign * .06f; y = 0; roll = 0; }
                case "hun" -> roll *= 3;
                case "yuan" -> { x *= fade * fade; y -= .024f * age; }
                case "yao" -> { x *= 1 + age * .35f; y *= 1 + age; }
                case "an" -> y += .045f * (float)Math.sin(age + i);
                case "xing" -> roll = .7854f;
                default -> { }
            }
            var fleck = move(matrix,span.scale(u)).rotate(frame.camera().rotation()).translate(x,y,0).rotateZ(roll);
            float radius = size * (.024f + .016f * (1 - (float)u));
            if (star) {
                radius *= 1.55f;
                dot(buffers,fleck,radius * .54f,fade,0xfff7e7,false);
                body(buffers,fleck,"ju",radius,fade,rgb);
                body(buffers,fleck.rotateZ(1.5708f),"ju",radius,fade,rgb);
            } else body(buffers,fleck,ink,radius,fade * .8f,rgb);
        }
    }

    static final class LaunchTrace {
        private boolean sampled;
        private Vec3 outlet;

        Vec3 sample(Frame frame, ReworkFxDirector.Cue cue, float age) {
            if (!sampled) {
                sampled = true;
                if (age < 2) outlet = captureOutlet(frame,cue);
            }
            return outlet;
        }
    }

    private static Vec3 captureOutlet(Frame frame, ReworkFxDirector.Cue cue) {
        var event = cue.event();
        if (!cue.style().delivery().equals(WordKey.PROJECT.label())) return null;
        var player = Minecraft.getInstance().player;
        if (player == null || player.getId() != event.casterId()) return null;
        var camera = frame.camera().getPosition();
        var outlet = WandTipEffects.firstPersonWordOutlet(frame.level(), player.getUUID(), event.hand(),
                frame.poseStack(), frame.projection(), camera, frame.partialTick());
        if (outlet == null || event.a().distanceToSqr(outlet) > 2.25) return null;
        // A hand pose can extend around a near block. Preserve the confirmed segment if either ray is blocked.
        if (blocked(frame,player,camera,outlet) || blocked(frame,player,outlet,outlet.lerp(event.b(),.999)))
            return null;
        return outlet;
    }

    private static boolean blocked(Frame frame, LivingEntity caster, Vec3 a, Vec3 b) {
        return frame.level().clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,caster))
                .getType() == HitResult.Type.BLOCK;
    }

    private static Matrix4f move(Matrix4f matrix, Vec3 offset) {
        return new Matrix4f(matrix).translate((float)offset.x,(float)offset.y,(float)offset.z);
    }
}
