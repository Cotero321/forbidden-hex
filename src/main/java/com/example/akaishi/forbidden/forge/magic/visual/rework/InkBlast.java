package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.InkBrush.*;

/** 鎶曠垎: the three rotating cuts on the shot contract, then break into a short, hollow shell. */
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
        // 浣?still has a search radius on the server. It never splashes onto neighbours.
        radius = single ? SINGLE_RADIUS : ReworkWorldAmounts.hp(d.effects().get(event.effectIndex()).space().radius());
    }

    /** Clip once on first visibility, with gaps between arcs. Never draw a chord across a blocked ray. */
    private Ray[][] sample(VisualPipelineFrame frame, ReworkCastFx event, float detail) {
        // A placed shell blooms up from the floor. Sampling a sphere at floor level loses its lower half.
        Vec3 center = placed ? event.b().add(0,.045,0) : event.b();
        Vec3 axis = event.a().subtract(center).normalize();
        if (axis.lengthSqr() < .5) axis = new Vec3(0, 0, 1);
        Vec3 side = axis.cross(Math.abs(axis.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = side.cross(axis);
        int steps = detail < 1 ? 5 : 6;
        boolean envelope = !single && detail > .5f;
        Ray[][] result = new Ray[envelope ? 9 : 3][steps + 1];
        for (int k = 0; k < result.length; k++) {
            int row = k/3;
            for (int i = 0; i <= steps; i++) {
                double u = (double)i / steps;
                double angle = Math.toRadians(120*(k%3) + 3 + 114*u) + .16*row;
                double wave = Math.sin(Math.PI*u);
                double lean = switch (row) {
                    case 1 -> .64+.55*wave;
                    case 2 -> -.44-.71*wave;
                    default -> .13*Math.sin(5.6*u);
                };
                Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
                Vec3 dir = radial.scale(Math.cos(lean)).add(axis.scale(Math.sin(lean)));
                if (placed) {
                    double azimuth = angle + .51*event.reason();
                    double elevation = switch (row) {
                        case 1 -> .74+.65*wave;
                        case 2 -> .37+.24*wave;
                        default -> .037+.16*wave;
                    };
                    dir = new Vec3(Math.cos(azimuth)*Math.cos(elevation),Math.sin(elevation),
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

    void paint(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        if (bands == null) bands = sample(frame, cue.event(), detail);
        var d = cue.style().descriptor();
        boolean focus = d.inks().containsKey(WordKey.FOCUS.word().id());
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
        // When the UE5 blast cataclysm asset is active, keep ONLY the wall-clipped exact radius wireframe
        // on AoE blasts so the hit perimeter remains honest without overlapping center flash/glare/debris.
        if (ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BLAST_CATACLYSM)) {
            if (single || open <= 0 || fade <= .01f) return;
            boundaryShell(buffers, pose, reach, fade * .52f, paint);
            return;
        }
        var view = frame.camera().getPosition().subtract(cue.event().b()).add(0,placed ? -.045 : 0,0);
        float peak = opacity * (1 - FxEnvelope.smooth(open / (placed || single || focus ? .69f : .46f)));
        float core = Math.min(single ? radius*.59f : focus ? .72f : .61f, radius*.76f);
        var eye = new Matrix4f(pose).translate(0,placed ? .14f+.23f*core*gather+.17f*spread : 0,0)
                .rotate(frame.camera().rotation());
        // The first flash skims a placed seal. Keep the lower ray above its supporting face.
        if (placed) eye.scale(1,.36f+.43f*spread,1);
        eye.rotateZ(.78f*gather+.48f*open);
        bloom(buffers,pose,eye,core,gather,spread,open,peak,fade,reach,paint,accent,fine);
        if (peak > 0) {
            var out = paper(buffers);
            float size = core*(.21f+.87f*(1-gather)+.32f*spread);
            for (int i = 0; i < 3; i++) {
                var claw = new Matrix4f(eye).rotateZ(i*2.0944f).scale(size);
                cut(out,claw,peak,paint.bank(),paint.body(),paint.silk(),paint.light(),
                        .09,-.07,.91,.48,-.21,1.16,.34);
            }
            glint(out,eye,0,0,core*(.19f+1.39f*gather),peak,paint);
            if (focus) {
                var brace = new Matrix4f(eye).rotateZ(1.11f);
                gem(out,brace,0,0,core,core*.083f,accent,paint.light(),peak);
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

    /** Crisp terrain-clipped blast boundary wireframe used when UE5 word_blast_cataclysm owns the main visual. */
    private void boundaryShell(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers,
                               Matrix4f pose, float reach, float alpha, Paint p) {
        var out = paper(buffers);
        float rimWidth = Math.min(.065f, radius * .038f);
        for (int k = 0; k < 3; k++) {
            var rays = bands[k];
            int cols = rays.length - 1;
            PathRibbon.emit(out, pose, cols, 1, 0, u -> {
                var ray = rays[Math.round((float) u * cols)];
                if (ray == null || reach > ray.limit()) return null;
                Vec3 outer = ray.direction().scale(reach);
                Vec3 inner = ray.direction().scale(Math.max(0, reach - rimWidth));
                return new PathRibbon.Section(
                        new PathRibbon.Edge(inner, p.body(), alpha * .42f),
                        new PathRibbon.Edge(outer, p.silk(), alpha));
            });
        }
    }

    /** The three crests open outwards, then shred. Refreshes reuse the same clipped samples. */
    private void bloom(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f pose, Matrix4f eye, float core, float gather, float spread,
                       float open, float peak, float fade, float reach, Paint p, int accent, boolean fine) {
        var film = InkLeaf.motion(buffers);
        if (peak > 0) {
            float size = Math.min(radius*1.35f,core*(1.84f-1.38f*gather+3.38f*spread));
            var ignition = new Matrix4f(eye).rotateZ(.81f-.57f*spread);
            InkLeaf.FLARE.stamp(film,ignition,size*1.22f,size,p.light(),p.silk(),peak);
            if (fine) InkLeaf.HAZE.stamp(film,eye,size,size,p.body(),p.bank(),peak*.63f);
            if (!single) {
                float ring = Math.min(radius*1.56f,size*1.34f);
                InkLeaf.RUPTURE.stamp(film,eye,ring,ring,p.silk(),p.body(),peak*gather);
            }
        }
        if (open <= 0) return;
        float launch = FxEnvelope.smooth(open*8.1f);
        float breakUp = FxEnvelope.smooth((open-.26f)*2.21f);
        float hot = fade*launch*(1-.72f*breakUp);
        float vent = placed || single ? 0 : FxEnvelope.smooth((open-.081f)*3.97f);
        for (int k = 0; k < 3; k++) {
            var rays = bands[k];
            int cols = rays.length-1;
            // A tapered, broken lip replaces the old parallel strip around each sector.
            InkLeaf.SURGE.mesh(film,pose,cols,3,(u,v) -> {
                var ray = rays[Math.round(u*cols)];
                if (ray == null || reach > ray.limit()) return null;
                double d = reach*(1-v*(.62-.37*breakUp-.11*vent));
                return new PathRibbon.Edge(ray.direction().scale(d),
                        v < .5f ? p.silk() : p.body(),hot);
            });
            if (!single) {
                // Keep the jet roots behind the tips. Each pair of adjacent clear rays makes a fan.
                for (int index = 0; index < cols; index += fine ? 2 : 3) {
                    int j = (k + index)%3;
                    var left = rays[index];
                    var right = rays[index+1];
                    if (left == null || right == null) continue;
                    float head = reach*(.98f-.087f*j);
                    if (head > Math.min(left.limit(),right.limit())) continue;
                    float root = .11f+.71f*breakUp+.39f*vent*(1-breakUp);
                    InkLeaf.JET.mesh(film,pose,3,2,(u,v) -> {
                        double t = root+u*(1-root);
                        Vec3 direction = left.direction().lerp(right.direction(),v);
                        return new PathRibbon.Edge(direction.scale(head*t),u > .53f ? p.silk() : p.body(),hot*(1-.51f*vent));
                    });
                }
            }
            if (!fine || bands.length < 9) continue;
            // A standing flare rises above a placed impact. A free impact unfolds on both sides.
            for (int j = 1; j <= 2; j++) {
                var end = bands[k+3*j];
                boolean near = j == 1;
                var start = placed && near ? bands[k+6] : rays;
                var texture = near ? InkLeaf.SURGE : InkLeaf.PLUME;
                texture.mesh(film,pose,cols,3,(u,v) -> {
                    int col = Math.round(u*cols);
                    Ray a = start[col], b = end[col];
                    if (a == null || b == null || reach > Math.min(a.limit(),b.limit())) return null;
                    double t = .53 + .37*v + .06*Math.sin(u*8.4 + open*3.82);
                    var point = b.direction().lerp(a.direction(),v).scale(reach*t);
                    int color = v < .52f ? p.silk() : p.body();
                    float window = 1 - vent * (near ? .82f : .56f);
                    return new PathRibbon.Edge(point,color,hot*.72f*window);
                });
                InkLeaf.SPRAY.mesh(film,pose,cols,2,(u,v) -> {
                    int col = Math.round(u*cols);
                    Ray a = start[col], b = end[col];
                    if (a == null || b == null || reach > Math.min(a.limit(),b.limit())) return null;
                    var point = b.direction().lerp(a.direction(),v).scale(reach);
                    return new PathRibbon.Edge(point,v < .5f ? p.light() : accent,fade*launch*(1-.38f*vent));
                });
            }
        }
    }

    /** Each strip advances along one clipped spoke, shedding a small hot tip as its base retracts. */
    private void fragments(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f pose, Vec3 view, float reach,
                           float open, float detail, float fade, Paint paint) {
        int count = detail <= .5f ? 1 : detail < 1 ? 2 : 4;
        var out = paper(buffers);
        for (int k = 0; k < 3; k++) for (int i = 0; i < count; i++) {
            Ray ray = bands[k][(2*i+1)*(bands[k].length-1)/(2*count)];
            if (ray == null || ray.limit() <= .09f) continue;
            Vec3 dir = ray.direction();
            float span = Math.min(ray.limit(),reach*(.68f+.102f*i));
            float retract = FxEnvelope.smooth((open-.09f)*4.4f);
            float root = span*(.12f+.74f*open+.33f*retract*(1-open));
            float len = span-root;
            float w = Math.min(.131f,len*.24f)*(1-open*.47f);
            var at = dir.scale(root);
            var point = new Matrix4f(pose).translate((float)at.x,(float)at.y,(float)at.z);
            var line = plane(point,dir,across(dir,view));
            leaf(out,line,len*.82f,w,fade,paint);
            gem(out,line,len*.94f,0,.06f*len,.42f*w,paint.body(),paint.light(),fade);
        }
    }

    /** Fixed birth offsets, a short ballistic rise, then trailing tips. Reuse the clipped shell samples. */
    private void debris(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, ReworkFxDirector.Cue cue,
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
            float h = Math.min(.84f*span,.47f+.84f*(1-seed));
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
