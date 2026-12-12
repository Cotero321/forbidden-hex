package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkSchedule;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.ssakuracotero.umbralib.api.client.render.PostCompositeLayer.Frame;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** Camera-facing ink strokes on authoritative, collision-clipped segments. */
final class InkFlight {
    private InkFlight() {}

    static boolean burst(ReworkFxDescriptor d) {
        return d != null && d.effects().get(0).clock().topology() == ReworkSchedule.Topology.BURST;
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
        for (int i = shot; i < count; i++) {
            float t = i == shot ? peel : 0;
            float length = ramp ? .036f + i * .018f : .052f;
            float fade = (1 - t) * opacity;
            var nib = new Matrix4f(matrix).rotateZ(-.58f + i * .44f)
                    .translate(.105f + t * t * .095f, 0, 0).rotateZ(.55f - t);
            body(buffers,nib,"ju",length,fade,edge);
            dot(buffers,nib.translate(0,length * .54f,0),.009f,fade,hook,false);
        }
    }

    static void paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        var e = cue.event();
        var style = cue.style();
        var d = style.descriptor();
        int rgb = style.ink();
        String ink = style.inkId();
        boolean dark = ReworkFxDescriptor.darkBody(ink);
        float size = burst(d) && d.inks().containsKey(WordKey.RAMP.word().id()) ? .74f + .26f * e.reason() : 1;
        float fade = 1 - age / cue.ticks();
        // A head-on stroke is strongly foreshortened. Keep its silhouette until the tail fades.
        float width = .086f * size * (.45f + .55f * fade);
        var fullSpan = e.a().subtract(e.b());
        float tipProgress = Math.min(1, age / 2);
        var span = fullSpan.scale(tipProgress);
        var tipOffset = fullSpan.scale(1-tipProgress);
        var drawMatrix = move(frame.poseStack().last().pose(),tipOffset);
        var eye = frame.camera().getPosition().subtract(e.b());
        var matrix = drawMatrix;
        ribbon(buffers,matrix,span,eye,rgb,.92f * fade,width,dark);
        if (detail > .5f) {
            var normal = fullSpan.cross(eye);
            if (normal.lengthSqr() < 1e-8) {
                normal = fullSpan.cross(Math.abs(fullSpan.normalize().y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
            }
            normal = normal.normalize();
            var offset = normal.scale(width * 1.18);
            ribbon(buffers,move(matrix,offset),span.scale(.68),eye,rgb,.45f * fade,width * .23f,dark);
            ribbon(buffers,matrix,span,eye,0xfff4db,.78f * fade,width * .27f);
        }
        // Segments are historical strokes. Bright heads would duplicate at turns and penetrations.
        if (detail <= .5f) return;
        int marks = detail < 1 ? 2 : 4;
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
            if (ink.equals("xing")) {
                radius *= 1.55f;
                dot(buffers,fleck,radius * .54f,fade,0xfff7e7,false);
                body(buffers,fleck,"ju",radius,fade,rgb);
                body(buffers,fleck.rotateZ(1.5708f),"ju",radius,fade,rgb);
            } else body(buffers,fleck,ink,radius,fade * .8f,rgb);
        }
    }

    private static Matrix4f move(Matrix4f matrix, Vec3 offset) {
        return new Matrix4f(matrix).translate((float)offset.x,(float)offset.y,(float)offset.z);
    }
}
