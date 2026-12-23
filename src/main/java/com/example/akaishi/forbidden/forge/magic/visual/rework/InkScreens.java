package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkScreen;
import com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** A paid 灞?has one outline. Only confirmed interceptions leave a ripple, in the actual contact plane. */
final class InkScreens {
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final float HALF_PI = (float)(Math.PI / 2);

    private InkScreens() {}

    static boolean bindCage(ReworkFxDescriptor descriptor) {
        return descriptor != null && descriptor.effects().size() == 1
                && descriptor.delivery().equals(WordKey.PLACE.label())
                && descriptor.effects().get(0).word().equals(WordKey.BIND.word().id())
                && descriptor.effects().get(0).space().footprint() == ReworkSpatialPlan.Footprint.DOME;
    }

    static void paint(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, float age) {
        var event = cue.event();
        var effect = cue.style().descriptor().effects().get(0);
        var space = effect.space();
        boolean ripple = event.phase() == ReworkCastFx.Phase.SCREEN_RIPPLE;
        boolean orbit = !ripple && cue.style().delivery().equals(WordKey.ORBIT.label());
        Vec3 at = event.b();
        if (orbit) {
            if (!(frame.level().getEntity(event.casterId()) instanceof LivingEntity owner)
                    || owner.isRemoved() || !owner.isAlive()) return;
            at = owner.getPosition(frame.partialTick());
        }
        float detail = ClientVisualBudget.detailScale(frame.level(), at);
        if (detail <= 0 || !frame.level().hasChunkAt(BlockPos.containing(at))) return;
        var view = at.subtract(frame.camera().getPosition());
        var matrix = new Matrix4f(frame.poseStack().last().pose()).translate((float)view.x, (float)view.y, (float)view.z);
        Vec3 n = event.a().subtract(event.b()).normalize();
        int rgb = cue.style().ink();
        boolean dark = effect.darkBody();
        if (InkFieldShapes.ward(cue.style().descriptor())) {
            InkFieldShapes.ward(frame,buffers,matrix,cue,age,detail);
            return;
        }
        if (ripple) {
            var rotation = new Quaternionf().rotationTo(0, 0, 1, (float)n.x, (float)n.y, (float)n.z);
            ripple(buffers, matrix.rotate(rotation), age / cue.ticks(), rgb, dark, event.reason() == 1, detail);
            return;
        }
        float alpha = Math.min(1, (cue.ticks() - age) / 5);
        float open = Math.min(1, (age + .5f) / 4);
        if (space.footprint() == ReworkSpatialPlan.Footprint.DOME) {
            float radius = ReworkWorldAmounts.hp(space.radius());
            if (bindCage(cue.style().descriptor()))
                snares(frame, buffers, matrix, at, radius, age, alpha * open, rgb, dark, detail);
            else shell(frame, buffers, matrix, at, radius, age, alpha * open, rgb, dark, detail);
            return;
        }
        float height = ReworkWorldAmounts.hp(space.dimensions().get("height"));
        if (!orbit) {
            float yaw = (float)Math.atan2(n.x, n.z);
            plane(buffers, matrix.rotateY(yaw), view.reverse().yRot(-yaw), ReworkWorldAmounts.hp(space.radius()),
                    height, age, open, alpha, rgb, dark, detail);
            return;
        }
        float radius = ReworkWorldAmounts.hp(space.range());
        int count = space.branches();
        double start = Math.atan2(n.z, n.x) + 2 * Math.PI * age / ReworkScreen.ORBIT_PERIOD;
        for (int i = 0; i < count; i++) {
            double angle = start + i * 2 * Math.PI / count;
            float dx = (float)Math.cos(angle) * radius, dz = (float)Math.sin(angle) * radius;
            BlockPos mid = BlockPos.containing(at.add(dx, height / 2, dz));
            if (!frame.level().hasChunkAt(mid)
                    || !frame.level().getBlockState(mid).getCollisionShape(frame.level(), mid).isEmpty()) continue;
            float yaw = HALF_PI - (float)angle;
            var face = new Matrix4f(matrix).translate(dx, 0, dz).rotateY(yaw);
            var eye = view.add(dx, 0, dz).reverse().yRot(-yaw);
            plane(buffers, face, eye, (float)ReworkScreen.ORBIT_HALF_WIDTH, height, age, open, alpha, rgb, dark, detail);
        }
    }

    private static void plane(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f face, Vec3 eye, float half, float height, float age, float open,
                              float alpha, int rgb, boolean dark, float detail) {
        // The centre stays clear. Each side is written upwards, then the two top strokes meet at the seal.
        float top = height - .018f;
        float rise = .025f + (top - .025f) * (1 - (1 - open) * (1 - open));
        for (int s = -1; s <= 1; s += 2) {
            float x = s * half;
            stroke(buffers, face, 0, .025f, x, .025f, .021f, alpha * .80f, rgb, dark);
            // Keep the edge on the paid plane while its small cross-section turns towards the eye.
            var edge = new Matrix4f(face).translate(x, .025f, 0);
            var span = new Vec3(0, rise - .025f, 0);
            var sight = eye.subtract(x, .025f, 0);
            var across = span.cross(sight).normalize();
            if (across.lengthSqr() < 1e-8) across = new Vec3(1, 0, 0);
            border(buffers, edge, span, across.scale(.024), alpha, rgb, dark);
            stroke(buffers, face, x, rise, x * (1 - open), rise, .022f, alpha * .94f, rgb, dark);
        }
        var front = buffers;
        var paint = InkBrush.Paint.from(rgb);
        // A recessed panel on each post. It does not close the window, even on a narrow orbiting screen.
        for (int s=-1; s<=1; s+=2) {
            float k = Math.min(.29f,half*.36f);
            var post = new Matrix4f(face).translate(s*(half-k*.55f),rise*.5f,0).scale(-s*k,rise*.5f,1);
            float beat = (float)Math.sin(.23*age+s*.83);
            InkBrush.gem(front,post,0,beat*.19f,.43f,.57f,paint.bank(),paint.silk(),alpha*.76f);
            InkBrush.gem(front,post,0,beat*.19f,.22f,.39f,paint.body(),paint.light(),alpha);
        }
        float seal = Math.min(.141f, half * .19f);
        InkBrush.gem(front,face,0,rise-seal,seal*.62f,seal,paint.bank(),paint.light(),alpha*open);
        if (detail > .5f && age < 7) {
            float t = age / 7;
            float y = .025f + t * (top - .025f);
            stroke(buffers, face, -half, y, half, y, .035f, .21f * alpha * (1-t), rgb, dark);
        }
        var plates = InkLeaf.surface(buffers);
        for (int side=-1;side<=1;side+=2) {
            float wide = Math.min(.68f,half*.86f) * (.48f+.52f*open);
            for (int sign=-1;sign<=1;sign+=2) {
                float hinge = FxEnvelope.smooth((age+.72f+(sign<0 ? .69f : 0))*.26f);
                float size = Math.min(rise*.39f,.73f)*hinge;
                var corner = new Matrix4f(face).translate(side*(half-wide*.50f),
                        sign>0 ? rise-size*.5f : .025f+size*.5f,0).scale(-side,sign,1);
                InkLeaf.VAULT.stamp(plates,corner,wide,size,paint.silk(),paint.body(),alpha*.90f);
            }
        }
    }

    private static void stroke(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, float x, float y, float endX, float endY,
                               float width, float alpha, int rgb, boolean dark) {
        var span = new Vec3(endX-x, endY-y, 0);
        if (span.lengthSqr() < 1e-6) return;
        border(buffers, new Matrix4f(matrix).translate(x, y, 0), span,
                span.cross(FORWARD).normalize().scale(width), alpha, rgb, dark);
    }

    // Alpha-blended banks keep the ink colour even against sunlit stone. Reserve additive light for accents.
    private static void border(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, Vec3 span, Vec3 across,
                               float alpha, int rgb, boolean dark) {
        int shade = VisualMath.mixRgb(rgb, 0x10142D, dark ? .14f : .57f);
        int lit = highlight(rgb);
        var surface = buffers;
        PathRibbon.emit(surface, matrix, 1, 1, 1, t -> {
            Vec3 point = t == 0 ? Vec3.ZERO : span;
            return new PathRibbon.Section(new PathRibbon.Edge(point.subtract(across), shade, alpha),
                    new PathRibbon.Edge(point.add(across), lit, alpha));
        });
    }

    private static int highlight(int rgb) {
        return VisualMath.mixRgb(rgb, 0xFFF2DA, .56f);
    }

    /** Interrupted twists on the contact sphere distinguish 缂?from the continuous ribs of 灞? */
    private static void snares(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, Vec3 at, float radius, float age,
                               float alpha, int rgb, boolean dark, float detail) {
        InkFields.groundArc(frame, buffers, matrix, at, radius, .109f, alpha, rgb, dark, 0, 360, detail);
        var paint = InkBrush.Paint.from(rgb);
        boolean fine = detail > .5f;
        float rise = FxEnvelope.smooth((age + .4f) / 5.5f);
        float lock = FxEnvelope.smooth((age - 2.5f) / 4);
        var surface = InkLeaf.motion(buffers);
        int corners = 4;
        int steel = VisualMath.mixRgb(paint.silk(),0xECFFF2,.41f);
        for (int i = 0; i < corners; i++) {
            float angle = i * HALF_PI;
            float beat = .5f + .5f * (float)Math.cos(age * .21f - angle);
            var axis = new Matrix4f(matrix).rotateY(angle);
            float height = .31f + .14f * rise + .034f * beat;
            var foot = new Matrix4f(axis).translate(0,radius * height * .42f,radius * .969f)
                    .rotateX(-.23f * rise);
            InkLeaf.TALON.stamp(surface,foot,.28f * radius,height * radius,
                    paint.light(),paint.body(),alpha);
            if (fine) {
                var spray = new Matrix4f(foot).translate(0,.072f * radius,0).rotateZ(.14f * beat);
                InkLeaf.SPRAY.stamp(surface,spray,radius * .6f,radius * .87f,paint.light(),rgb,
                        alpha * (.41f + .42f * beat));
            }
            // The curved chain follows the sphere and leaves the centre open from above.
            for (int j = 0; j < 3; j++) {
                float arc = (j + .5f) * HALF_PI / 3;
                float slope = (.05f + .03f * beat) * (float)Math.cos(arc * 4);
                var link = new Matrix4f(axis).rotateY(arc)
                        .translate(0,radius * (.094f + .05f * beat),radius * .975f).rotateZ(slope);
                InkLeaf.LINK.stamp(surface, link, radius * .68f, radius * .152f,steel,rgb,alpha * rise);
            }
            // Point collections can hover over an edge. Keep both hemispheres on the real boundary.
            for (int sign = -1; sign <= 1; sign += 2) {
                int pole = sign;
                var arc = new Matrix4f(axis).rotateY(.031f);
                InkLeaf.PLUME.mesh(surface,arc,fine ? 14 : 9,2,(u,v) -> {
                    double span = u * (.21 + .97 * rise);
                    double h = .027 + span;
                    double angleOnShell = .79 * u * u + .22 * u + .042 * beat * Math.sin(u * 6.1)
                            + (.5 - v) * (.41 + .31 * u);
                    double depth = radius * Math.cos(h);
                    var point = new Vec3(depth * Math.sin(angleOnShell),pole * radius * Math.sin(h),
                            depth * Math.cos(angleOnShell));
                    int color = VisualMath.mixRgb(paint.body(),steel,u * (.54f + .36f * beat));
                    return new PathRibbon.Edge(point, color, alpha * (.65f + .19f * beat));
                });
                float latitude = 1.18f * rise;
                float turn = 1.02f + .09f * (1 - lock);
                var joint = new Matrix4f(axis).rotateY(turn).rotateX(-pole * latitude).translate(0,0,radius);
                InkLeaf.PETAL.stamp(surface,joint,.28f * radius,.43f * radius,
                        steel,paint.body(),alpha * rise);
                var cap = new Matrix4f(axis).translate(0,pole * radius * .998f,0).rotateX(pole * -HALF_PI);
                if (i == 0) InkLeaf.NOTCH.stamp(surface,cap,radius * .62f,radius * .62f,
                        paint.light(),paint.body(),alpha * lock);
            }
        }
        // A hard face at the load-bearing edge remains legible over snow and at reduced detail.
        var out = InkBrush.paper(buffers);
        for (int i = 0; i < corners; i++) {
            var axis = new Matrix4f(matrix).rotateY(i * HALF_PI);
            for (int sign = -1; sign <= 1; sign += 2) {
                int pole = sign;
                // A folded section with a shared high edge. At grazing incidence the flank is visible.
                for (int face = 0; face < 2; face++) {
                    boolean lit = face == 1;
                    PathRibbon.emit(out,axis,fine ? 14 : 9,1,0,u -> {
                        double latitude = .012 + u * (1.35 * rise + .061);
                        double spin = .79 * u * u + .22 * u;
                        double x = Math.sin(spin), z = Math.cos(spin);
                        var normal = new Vec3(Math.cos(latitude) * x, pole * Math.sin(latitude), Math.cos(latitude) * z);
                        double w = radius * (.048 - .019 * u + .012 * Math.sin(u * 9));
                        var edge = normal.scale(radius);
                        var bank = normal.scale(radius - 1.2 * w).add(new Vec3(z,0,-x).scale(lit ? w : -w));
                        int glint = VisualMath.mixRgb(paint.silk(),paint.light(),
                                (float)Math.pow(.5 + .5 * Math.cos(age * .26 - u * 7.2),4));
                        return new PathRibbon.Section(new PathRibbon.Edge(bank,lit ? paint.body() : paint.bank(),alpha),
                                new PathRibbon.Edge(edge,lit ? glint : paint.silk(),alpha));
                    });
                }
            }
        }
    }

    private static void shell(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f matrix, Vec3 at, float radius, float age, float alpha,
                              int rgb, boolean dark, float detail) {
        InkFields.groundArc(frame, buffers, matrix, at, radius, .085f, alpha, rgb, dark, 0, 360, detail);
        int meridians = detail > .5f ? 3 : 2;
        int lit = highlight(rgb);
        int shade = VisualMath.mixRgb(rgb, 0x13162C, dark ? .15f : .58f);
        var front = buffers;
        // The full sphere can be seen from below. Avoid painting a solid lid or duplicating the equator.
        for (int i = 0; i < meridians; i++) {
            var rib = new Matrix4f(matrix).rotateY(i * (float)Math.PI / meridians);
            double phase = i * Math.PI / meridians - age * .046;
            // Fold a single ridge along the arc. A flat radial strip vanishes when the
            // meridian points straight at the viewer. The two slopes share the outer edge.
            for (int sign = -1; sign <= 1; sign += 2) {
                int face = sign;
                PathRibbon.emit(front, rib, detail > .5f ? 36 : 24, 1, 1, u -> {
                    double a = u * 2 * Math.PI;
                    var radial = new Vec3(Math.cos(a), Math.sin(a), 0);
                    float crest = (float)Math.pow(Math.cos(a + phase), 12);
                    float width = .045f + .019f * crest;
                    var bank = radial.scale(radius - width).add(0, 0, face * width * .56);
                    return new PathRibbon.Section(
                            new PathRibbon.Edge(bank, face > 0 ? rgb : shade, alpha * .82f),
                            new PathRibbon.Edge(radial.scale(radius), lit, alpha * (.84f + .16f * crest)));
                });
            }
        }
        var paint = InkBrush.Paint.from(rgb);
        for (int i = 0; i < meridians*2; i++) {
            var rim = new Matrix4f(matrix).rotateY(i*(float)Math.PI/meridians)
                    .translate(radius,0,0).rotateY(1.5708f);
            float pulse = .5f+.5f*(float)Math.cos(age*.19-i*Math.PI/meridians);
            float size = Math.min(.29f,radius*.12f);
            InkBrush.gem(front,rim,0,0,size*.57f,size,paint.bank(),paint.silk(),alpha);
            InkBrush.glint(front,rim,0,0,size*(.43f+.45f*pulse),alpha,paint);
        }
        // Both poles close along the sphere. Lower cusps arrive later than the crown.
        // The broad opening around the equator preserves vision from either side.
        var surface = InkLeaf.surface(buffers);
        int cuts = detail > .5f ? 4 : 3;
        for (int i=0; i<meridians*2; i++) {
            double axis = Math.PI*i/meridians;
            float beat = (float)Math.pow(.5+.5*Math.cos(age*.17-axis),3);
            for (int s=-1;s<=1;s+=2) {
                float close = FxEnvelope.smooth((age+.56f-(s<0 ? 1 : 0)-.49f*(i%2))*.22f);
                if (close <= 0) continue;
                int pole = s;
                float reach = close*alpha;
                InkLeaf.VAULT.mesh(surface,matrix,cuts,cuts,(u,v) -> {
                    double azimuth = axis + (u-.5)*Math.PI/meridians*(.82+.16*reach);
                    double edge = pole>0 ? .54 : .17;
                    double pitch = edge + (1-v)*((1.566-edge)*reach+.17*(1-reach));
                    double r = Math.cos(pitch)*radius;
                    var point = new Vec3(Math.cos(azimuth)*r,pole*radius*Math.sin(pitch),-Math.sin(azimuth)*r);
                    float shine = (float)(.5+.5*Math.cos(8*v+age*.29-axis));
                    int color = VisualMath.mixRgb(paint.body(),paint.light(),(pole < 0 ? .37f : .17f)+.31f*beat+.28f*shine);
                    float opacity = pole < 0 ? .91f-.12f*v : (.57f+.23f*shine)*(1-.33f*v);
                    return new PathRibbon.Edge(point,color,reach*opacity);
                });
            }
        }
    }

    private static void ripple(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f face, float p, int rgb, boolean dark,
                               boolean spent, float detail) {
        float alpha = 1 - p * p;
        float radius = .065f + p * (2 - p) * (spent ? .66f : .43f);
        float width = Math.min(.078f, radius * .48f) * (1 - .56f * p);
        int count = spent ? 6 : 4;
        var paint = InkBrush.Paint.from(rgb);
        var out = InkBrush.paper(buffers);
        if (ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BARRIER_RIPPLE)) {
            InkBrush.arc(out, face, 16, radius, width * .65f, 0, Math.PI * 2, paint, alpha * .42f);
            return;
        }
        for (int i = 0; i < count; i++) {
            var arm = new Matrix4f(face).rotateZ(i * 6.2831853f / count + .56f*p);
            double sweep = 6.2831853/count*(spent ? .74-.45*p : .91);
            InkBrush.arc(out,arm,6,radius,width*1.13f,0,sweep,paint,alpha);
            if (detail > .5f && spent) {
                var chip = new Matrix4f(arm).translate(radius,.26f*p,0).rotateZ(2.71f*p);
                InkBrush.gem(out,chip,0,0,.045f,.13f,paint.bank(),paint.light(),alpha);
            } else if (detail > .5f) {
                InkBrush.leaf(out,arm,radius,.042f*(1-p),alpha,paint);
            }
        }
        float flash = Math.max(0,1-2*p);
        InkBrush.glint(out,face,0,0,.37f*flash,flash,paint);
        if (detail > .5f) InkBrush.light(buffers,face,.61f,.87f*flash,paint.body());
    }
}
