package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkScreen;
import com.example.akaishi.forbidden.magic.rework.ReworkSpatialPlan;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** A paid 屏 has one outline. Only confirmed interceptions leave a ripple, in the actual contact plane. */
final class InkScreens {
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final float HALF_PI = (float)(Math.PI / 2);

    private InkScreens() {}

    static void paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age) {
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
            shell(frame, buffers, matrix, at, ReworkWorldAmounts.hp(space.radius()), age, alpha * open, rgb, dark, detail);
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

    private static void plane(BufferSource buffers, Matrix4f face, Vec3 eye, float half, float height, float age, float open,
                              float alpha, int rgb, boolean dark, float detail) {
        // The centre stays clear. Each side is written upwards, then the two top strokes meet at the seal.
        float top = height - .018f;
        float rise = .025f + (top - .025f) * (1 - (1 - open) * (1 - open));
        float arm = Math.min(half * .32f, .24f);
        float sheen = .72f + .16f * (float)Math.sin(age * .14);
        for (int s = -1; s <= 1; s += 2) {
            float x = s * half;
            stroke(buffers, face, 0, .025f, x, .025f, .014f, alpha * .80f, rgb, dark);
            // Keep the edge on the paid plane while its small cross-section turns towards the eye.
            var edge = new Matrix4f(face).translate(x, .025f, 0);
            var span = new Vec3(0, rise - .025f, 0);
            var sight = eye.subtract(x, .025f, 0);
            var across = span.cross(sight).normalize();
            if (across.lengthSqr() < 1e-8) across = new Vec3(1, 0, 0);
            border(buffers, edge, span, across.scale(.018), alpha, rgb, dark);
            stroke(buffers, face, x, rise, x * (1 - open), rise, .015f, alpha * .94f, rgb, dark);
            float corner = x - s * arm;
            stroke(buffers, face, x, Math.max(.025f, rise - arm), corner, rise, .016f, alpha * sheen, rgb, dark);
            if (detail <= .5f) continue;
            stroke(buffers, face, x, .025f + arm, corner, .025f, .014f, alpha * .72f, rgb, dark);
            // Broken parallel strands and travelling lozenges distinguish this surface from a solid wall.
            float y = .025f + (rise - .025f) * (.5f + .32f * (float)Math.sin(age * .09 + s));
            float rail = x - s * .065f;
            stroke(buffers, face, rail, Math.max(.025f, y - .25f), rail, Math.min(rise, y + .25f),
                    .007f, alpha * .4f, rgb, dark);
            jewel(buffers, new Matrix4f(face).translate(rail, y, 0), .039f, alpha * sheen, rgb, dark);
        }
        if (detail > .5f && open > .3f) {
            // The eyes curl into the corners. The sight line through the centre stays clear.
            var front = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.PULSE_FRONT, EnergyGeometry.WHITE));
            var paint = InkBrush.Paint.from(rgb);
            float scale = Math.min(half*.62f, .55f) * open;
            for (int i = 0; i < 4; i++) {
                boolean topSide = (i & 2) != 0;
                float sign = (i & 1) == 0 ? -1 : 1;
                var curl = new Matrix4f(face).translate(sign*(half-.018f),topSide ? rise-.023f : .045f,0)
                        .scale(-sign*scale,topSide ? -scale : scale,scale);
                InkBrush.curve(front,curl,11,paint.bank(),paint.silk(),alpha,.057,
                        .03,1.57,.28,.53,1.08,.71,.23,.16);
                InkBrush.curve(front,curl,10,paint.body(),paint.light(),alpha*sheen,.039,
                        .24,.26,.31,.94,.83,.07,1.36,.08);
                InkBrush.gem(front,curl,.27f,.32f,.071f,.246f,paint.bank(),paint.light(),alpha);
            }
        }
        float seal = Math.min(.141f, half * .19f);
        jewel(buffers, new Matrix4f(face).translate(0, rise - seal, 0), seal, alpha * open, rgb, dark);
        if (detail > .5f && age < 7) {
            float t = age / 7;
            float y = .025f + t * (top - .025f);
            stroke(buffers, face, -half, y, half, y, .035f, .21f * alpha * (1-t), rgb, dark);
        }
    }

    private static void stroke(BufferSource buffers, Matrix4f matrix, float x, float y, float endX, float endY,
                               float width, float alpha, int rgb, boolean dark) {
        var span = new Vec3(endX-x, endY-y, 0);
        if (span.lengthSqr() < 1e-6) return;
        border(buffers, new Matrix4f(matrix).translate(x, y, 0), span,
                span.cross(FORWARD).normalize().scale(width), alpha, rgb, dark);
    }

    // Alpha-blended banks keep the ink colour even against sunlit stone. Reserve additive light for accents.
    private static void border(BufferSource buffers, Matrix4f matrix, Vec3 span, Vec3 across,
                               float alpha, int rgb, boolean dark) {
        int shade = VisualMath.mixRgb(rgb, 0x10142D, dark ? .14f : .57f);
        int lit = highlight(rgb);
        var surface = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.PULSE_FRONT, EnergyGeometry.WHITE));
        PathRibbon.emit(surface, matrix, 1, 1, 1, t -> {
            Vec3 point = t == 0 ? Vec3.ZERO : span;
            return new PathRibbon.Section(new PathRibbon.Edge(point.subtract(across), shade, alpha),
                    new PathRibbon.Edge(point.add(across), lit, alpha));
        });
    }

    private static void jewel(BufferSource buffers, Matrix4f matrix, float size, float alpha, int rgb, boolean dark) {
        matrix.scale(.75f, 1, 1).rotateZ(HALF_PI * .5f);
        float r = size * .71f;
        for (int i = 0; i < 4; i++) {
            stroke(buffers, matrix, -r, r, r, r, size * .14f, alpha, rgb, dark);
            matrix.rotateZ(HALF_PI);
        }
        var out = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.PULSE_FRONT, EnergyGeometry.WHITE));
        InkBrush.glint(out,matrix,0,0,size*.61f,alpha,InkBrush.Paint.from(rgb));
    }

    private static int highlight(int rgb) {
        return VisualMath.mixRgb(rgb, 0xFFF2DA, .56f);
    }

    private static void shell(Frame frame, BufferSource buffers, Matrix4f matrix, Vec3 at, float radius, float age, float alpha,
                              int rgb, boolean dark, float detail) {
        InkFields.groundArc(frame, buffers, matrix, at, radius, .085f, alpha, rgb, dark, 0, 360, detail);
        int meridians = detail > .5f ? 3 : 2;
        int lit = highlight(rgb);
        int shade = VisualMath.mixRgb(rgb, 0x13162C, dark ? .15f : .58f);
        var front = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.PULSE_FRONT, EnergyGeometry.WHITE));
        // The full sphere can be seen from below. Avoid painting a solid lid or duplicating the equator.
        for (int i = 0; i < meridians; i++) {
            var rib = new Matrix4f(matrix).rotateY(i * (float)Math.PI / meridians);
            double phase = i * Math.PI / meridians - age * .046;
            PathRibbon.emit(front, rib, detail > .5f ? 48 : 32, 1, 1, u -> {
                double a = u * 2 * Math.PI;
                var radial = new Vec3(Math.cos(a), Math.sin(a), 0);
                float crest = (float)Math.pow(Math.cos(a + phase), 12);
                float width = .057f + .029f * crest;
                return new PathRibbon.Section(
                        new PathRibbon.Edge(radial.scale(radius - width), shade, alpha * .77f),
                        new PathRibbon.Edge(radial.scale(radius), lit, alpha * (.84f + .16f * crest)));
            });
        }
        if (detail > .5f) {
            var paint = InkBrush.Paint.from(rgb);
            for (int i = 0; i < meridians*2; i++) {
                var rib = new Matrix4f(matrix).rotateY(i*(float)Math.PI/meridians);
                float pulse = (.5f+.5f*(float)Math.cos(age*.13-i*1.047));
                for (int s = -1; s <= 1; s += 2) {
                    var rune = new Matrix4f(rib).rotateZ(s*.47f).translate(radius-.065f,0,0)
                            .rotateY(1.5708f).scale(Math.min(.39f,radius*.19f));
                    InkBrush.gem(front,rune,0,0,.32f,.79f,paint.bank(),paint.silk(),alpha*.87f);
                    InkBrush.glint(front,rune,0,0,.28f+.24f*pulse,alpha,paint);
                    InkBrush.curve(front,rune,7,paint.body(),paint.light(),alpha,.063,
                            -.22,-.52,-.83,.11,-.45,.49,.08,.96);
                }
            }
            // A short catchlight climbs each rib, alternating across the crown.
            var gleam = buffers.getBuffer(EnergyRenderTypes.glow(EnergyGeometry.WHITE));
            for (int i = 0; i < meridians; i++) {
                var rib = new Matrix4f(matrix).rotateY(i * (float)Math.PI / meridians);
                float angle = (float)Math.toDegrees(age * .046 - i * Math.PI / meridians);
                for (int side = 0; side < 2; side++)
                    EnergyGeometry.ringBand(gleam, rib, radius - .036f, radius, 48, angle + side * 180 - 10, 20,
                            alpha * .14f, alpha * .7f, (lit >> 16 & 255)/255f, (lit >> 8 & 255)/255f, (lit & 255)/255f);
            }
        }
    }

    private static void ripple(BufferSource buffers, Matrix4f face, float p, int rgb, boolean dark,
                               boolean spent, float detail) {
        float alpha = 1 - p * p;
        float radius = .065f + p * (2 - p) * (spent ? .66f : .43f);
        float width = Math.min(.078f, radius * .48f) * (1 - .56f * p);
        int count = spent ? 6 : 4;
        var paint = InkBrush.Paint.from(rgb);
        var out = InkBrush.paper(buffers);
        for (int i = 0; i < count; i++) {
            var arm = new Matrix4f(face).rotateZ(i * 6.2831853f / count + .56f*p);
            double sweep = 6.2831853/count*(spent ? .74-.45*p : .91);
            InkBrush.crescent(out,arm,9,radius,width,0,sweep,paint.bank(),paint.body(),alpha);
            InkBrush.crescent(out,arm,8,radius+.71f*width,width*.32f,0,sweep,paint.silk(),paint.light(),alpha);
            if (detail > .5f && spent) {
                var chip = new Matrix4f(arm).translate(radius,.26f*p,0).rotateZ(2.71f*p);
                InkBrush.gem(out,chip,0,0,.045f,.13f,paint.bank(),paint.light(),alpha);
            } else if (detail > .5f) {
                InkBrush.curve(out,arm,8,paint.silk(),paint.light(),alpha,.018,
                        0,0,radius*.22,.23,radius*.64,-.19,radius,0);
            }
        }
        float flash = Math.max(0,1-2*p);
        InkBrush.glint(out,face,0,0,.37f*flash,flash,paint);
        if (detail > .5f) InkBrush.light(buffers,face,.61f,.87f*flash,paint.body());
    }
}
