package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** 投爆: the three rotating cuts on the shot contract, then break into a short, hollow shell. */
final class InkBlast {
    static final float SINGLE_RADIUS = .39f;
    private record Ray(Vec3 direction, float limit) {}
    private final float radius;
    private final boolean single;
    private final boolean placed;
    private Ray[][] bands;

    static boolean center(ReworkFxDirector.Style style, ReworkCastFx event) {
        boolean projectile = style.delivery().equals(WordKey.PROJECT.label());
        boolean center = projectile ? event.phase() == ReworkCastFx.Phase.HIT && event.targetId() == -1
                : event.phase() == ReworkCastFx.Phase.PULSE;
        return center && event.amountRatio() > 0 && style.descriptor() != null
                && style.descriptor().effects().get(event.effectIndex()).motif().primitive().equals("collapse_then_shell");
    }

    InkBlast(ReworkFxDirector.Style style, ReworkCastFx event) {
        var d = style.descriptor();
        single = d.singleTarget();
        placed = event.phase() == ReworkCastFx.Phase.PULSE && !single;
        // 你 still has a search radius on the server. It never splashes onto neighbours.
        radius = single ? SINGLE_RADIUS : ReworkWorldAmounts.hp(d.effects().get(event.effectIndex()).space().radius());
    }

    /** Clip once on first visibility, with gaps between arcs. Never draw a chord across a blocked ray. */
    private Ray[][] sample(Frame frame, ReworkCastFx event, float detail) {
        // A placed shell blooms up from the floor. Sampling a sphere at floor level loses its lower half.
        Vec3 center = placed ? event.b().add(0,.045,0) : event.b();
        Vec3 axis = event.a().subtract(center).normalize();
        if (axis.lengthSqr() < .5) axis = new Vec3(0, 0, 1);
        Vec3 side = axis.cross(Math.abs(axis.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = side.cross(axis);
        int steps = detail < 1 ? 6 : 10;
        Ray[][] result = new Ray[detail <= .5f || single ? 3 : 6][steps + 1];
        for (int k = 0; k < result.length; k++) {
            boolean inner = k >= 3;
            for (int i = 0; i <= steps; i++) {
                double u = (double)i / steps;
                double angle = Math.toRadians(120 * k + 8 + (inner ? 64 : 0) + 97 * u);
                double lean = inner ? .42 + .84 * Math.sin(Math.PI*u)
                        : (single ? .24 : .68) * Math.sin((2*u-1)*Math.PI);
                Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
                Vec3 dir = radial.scale(Math.cos(lean)).add(axis.scale(Math.sin(lean)));
                if (placed) {
                    // Three low scalloped rims and three lifted, interleaved cuts. All rays stay inside the bought radius.
                    double azimuth = angle + .51 * event.reason();
                    double elevation = inner ? .42 + .78 * Math.sin(u*Math.PI) : .045 + .14 * Math.sin(u*Math.PI);
                    dir = new Vec3(Math.cos(azimuth)*Math.cos(elevation), Math.sin(elevation),
                            Math.sin(azimuth)*Math.cos(elevation));
                }
                Vec3 end = center.add(dir.scale(radius));
                if (!frame.level().hasChunkAt(BlockPos.containing(end))) continue;
                var hit = frame.level().clip(new ClipContext(center, end, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, frame.camera().getEntity()));
                float limit = hit.getType() == HitResult.Type.MISS ? radius : (float)hit.getLocation().distanceTo(center) - .012f;
                result[k][i] = new Ray(dir, limit);
            }
        }
        return result;
    }

    void paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        if (bands == null) bands = sample(frame, cue.event(), detail);
        var d = cue.style().descriptor();
        boolean focus = d.inks().containsKey(WordKey.FOCUS.word().id());
        boolean expand = d.inks().containsKey(WordKey.EXPAND.word().id());
        boolean fine = detail > .5f;
        var paint = Paint.from(cue.style().ink());
        int accent = InkFlight.accent(d, focus ? WordKey.FOCUS : WordKey.EXPAND, paint.silk());
        float opacity = d.inks().containsKey(WordKey.RESTRAIN.word().id()) ? .5f : 1;
        float gather = FxEnvelope.smooth(age / 1.45f);
        float open = Math.max(0, (age - 1.45f) / (cue.ticks() - 1.45f));
        float fade = opacity * (1 - FxEnvelope.smooth((open - .42f) / .58f));
        float travel = Math.min(1, open * 1.36f);
        float spread = 1 - (1 - travel) * (1 - travel);
        float reach = Math.min(radius,.35f - .27f * gather) * (1 - spread) + radius * spread;
        var pose = new Matrix4f(frame.poseStack().last().pose());
        if (placed) pose.translate(0,.045f,0);
        var view = frame.camera().getPosition().subtract(cue.event().b()).add(0,placed ? -.045 : 0,0);
        var out = paper(buffers);
        float peak = opacity * (1 - FxEnvelope.smooth(open / .54f));
        float core = Math.min(single ? radius*.59f : focus ? .72f : .61f, radius*.76f);
        var eye = new Matrix4f(pose).translate(0,placed ? .14f+.23f*core*gather+.17f*spread : 0,0)
                .rotate(frame.camera().rotation());
        // The first flash skims a placed seal. Keep the lower ray above its supporting face.
        if (placed) eye.scale(1,.36f+.43f*spread,1);
        eye.rotateZ(.78f*gather+.48f*open);
        // Three hooks collapse into one white tip. Leave the centre empty in the second half.
        if (peak > 0) {
            float size = core * (.15f + .62f*(1-gather) + spread*.89f);
            for (int i = 0; i < 3; i++) {
                var hook = new Matrix4f(eye).rotateZ(i*2.0944f).scale(size);
                curve(out,hook,10,paint.bank(),paint.body(),peak,.17,
                        .13,-.07,1.32,.06,1.03,.97,-.17,1.16);
                curve(out,hook,9,paint.silk(),paint.light(),peak,.052,
                        .39,.026,1.17,.04,1.25,1.16,-.41,1.08);
                if (fine) gem(out,hook,.85f,.35f,.094f,.19f,paint.silk(),paint.light(),peak);
            }
            glint(out,eye,0,0,core*(.19f+1.19f*gather),peak,paint);
            if (fine && !single && open > 0) {
                for (int k = 0; k < 3; k++) {
                    var ray = bands[k][bands[k].length / 2];
                    if (ray == null || ray.limit() < .12f) continue;
                    float len = Math.min(reach,ray.limit()) * .7f;
                    var tongue = plane(pose,ray.direction(),across(ray.direction(),view));
                    for (int s = -1; s <= 1; s += 2) {
                        var lick = new Matrix4f(tongue).scale(len,s*len,len);
                        curve(out,lick,8,paint.bank(),paint.silk(),peak,.153,
                                .08,.02,.36,.18,.72,.47,.95,.02);
                        curve(out,lick,8,paint.light(),paint.silk(),peak,.069,
                                0,0,.26,.06,.64,.26,.96,.04);
                    }
                }
            }
            if (focus) {
                var brace = new Matrix4f(eye).rotateZ(1.11f);
                gem(out,brace,0,0,core,core*.062f,accent,paint.light(),peak);
            }
        }
        for (int k = 0; k < bands.length; k++) {
            boolean inner = k >= 3;
            if (inner && (open <= .05f || !fine)) continue;
            var rays = bands[k];
            float distance = reach * (inner ? .60f+.35f*open : 1);
            float strength = fade * (inner ? .77f : 1);
            float width = Math.min(distance * .30f, (.087f + .127f * spread) * (1 - .77f * open));
            // The light edge, shaded bank and torn rear wash use the very same collision samples.
            for (int b = 0; b < (fine ? 3 : 1); b++) {
                int band = b;
                PathRibbon.emit(out, pose, rays.length - 1, 1, 0, u -> {
                    var ray = rays[(int)Math.round(u * (rays.length - 1))];
                    if (ray == null || distance > ray.limit()) return null;
                    float taper = (float)Math.sin(u*Math.PI);
                    float alpha = strength*(.24f+.76f*taper);
                    Vec3 dir = ray.direction();
                    float w = width*taper;
                    if (band == 2) {
                        float torn = expand && Math.abs(u-.5) < .08 ? 0 : 1;
                        return new PathRibbon.Section(
                                new PathRibbon.Edge(dir.scale(distance-.40*w),paint.silk(),alpha*torn),
                                new PathRibbon.Edge(dir.scale(distance),inner ? accent : paint.light(),alpha*torn));
                    }
                    if (band == 1) return new PathRibbon.Section(
                            new PathRibbon.Edge(dir.scale(distance-w*(2.44+.72*Math.cos(u*14))),paint.bank(),0),
                            new PathRibbon.Edge(dir.scale(distance-.81*w),paint.body(),alpha*.84f));
                    return new PathRibbon.Section(
                            new PathRibbon.Edge(dir.scale(distance-w),paint.bank(),alpha),
                            new PathRibbon.Edge(dir.scale(distance),fine ? paint.body() : paint.silk(),alpha));
                });
            }
        }
        if (open > 0 && !single) {
            if (placed) debris(frame,buffers,pose,cue,open,detail,fade,paint);
            else fragments(buffers,pose,view,reach,open,detail,fade,paint);
        }
        if (peak <= 0) return;
        float flash = peak * (.16f + .79f*gather);
        light(buffers,eye,single ? radius*.70f : core*(1.38f+spread),flash,paint.body());
        if (fine) light(buffers,eye,core*.69f,flash,paint.light());
    }

    /** Each strip advances along one clipped spoke, shedding a small hot tip as its base retracts. */
    private void fragments(BufferSource buffers, Matrix4f pose, Vec3 view, float reach,
                           float open, float detail, float fade, Paint paint) {
        int count = detail <= .5f ? 1 : detail < 1 ? 2 : 4;
        var out = paper(buffers);
        for (int k = 0; k < 3; k++) for (int i = 0; i < count; i++) {
            Ray ray = bands[k][(2*i+1)*(bands[k].length-1)/(2*count)];
            if (ray == null || ray.limit() <= .09f) continue;
            Vec3 dir = ray.direction();
            float span = Math.min(ray.limit(),reach*(.64f+.106f*i));
            float root = span*(.19f+.69f*open);
            float len = span-root;
            float w = Math.min(.068f,len*.18f)*(1-open*.58f);
            var at = dir.scale(root);
            var point = new Matrix4f(pose).translate((float)at.x,(float)at.y,(float)at.z);
            var line = plane(point,dir,across(dir,view));
            leaf(out,line,len*.82f,w,fade,paint);
            gem(out,line,len*.94f,0,.06f*len,.42f*w,paint.body(),paint.light(),fade);
        }
    }

    /** Fixed birth offsets, a short ballistic rise, then trailing tips. Reuse the clipped shell samples. */
    private void debris(Frame frame, BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue,
                        float open, float detail, float fade, Paint paint) {
        int count = detail <= .5f ? 1 : detail < 1 ? 2 : 4;
        var out = paper(buffers);
        var view = frame.camera().getPosition().subtract(cue.event().b()).add(0,-.045,0);
        for (int i=0; i<count*3; i++) {
            int slot = i/3;
            var low = bands[i%3];
            int index = (2*slot+1)*(low.length-1)/(2*count);
            var ray = low[index];
            if (ray == null || ray.limit() < .2f) continue;
            float seed = ((i*7 + cue.event().reason()*3) % 13) / 13f;
            float t = (open-.14f*seed)/(.64f+.22f*seed);
            if (t <= 0 || t >= 1) continue;
            float span = Math.min(ray.limit(),radius*(.44f+.47f*seed));
            float h = Math.min(.72f*span,.35f+.64f*(1-seed));
            if (bands.length > 3) {
                var upper = bands[i%3+3][index];
                if (upper == null || upper.limit() < .2f) continue;
                h = Math.min(h,.64f*upper.limit());
            }
            Vec3 direction = ray.direction().multiply(1,0,1).normalize();
            Vec3 point = fragment(direction,span,h,t);
            Vec3 tail = fragment(direction,span,h,Math.max(0,t-.13f)).subtract(point);
            var tip = new Matrix4f(matrix).translate((float)point.x,(float)point.y,(float)point.z);
            float a = fade*(1-FxEnvelope.smooth((t-.7f)/.3f));
            Vec3 axis = tail.normalize();
            if (axis.lengthSqr() > .5) {
                var strip = plane(tip,axis,across(axis,view.subtract(point)));
                gem(out,strip,(float)tail.length()*.5f,0,(float)tail.length()*.5f,.031f,paint.bank(),paint.silk(),a);
            }
            tip.rotate(frame.camera().rotation()).rotateZ(seed*5+4*t);
            gem(out,tip,0,0,.086f,.038f,paint.bank(),paint.body(),a);
            glint(out,tip,0,0,.061f,a,paint);
        }
    }

    private static Vec3 fragment(Vec3 direction, float span, float height, float t) {
        return direction.scale(span*(.12+.86*t)).add(0,4*height*t*(1-t),0);
    }
}
