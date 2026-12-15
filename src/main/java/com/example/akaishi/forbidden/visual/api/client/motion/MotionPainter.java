package com.example.akaishi.forbidden.visual.api.client.motion;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.VolumeGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualFxRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.timeline.FxCurve;
import com.example.akaishi.forbidden.visual.api.timeline.FxCurve.Key;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** A read-only view of a recorded step. One dark faceted pass, one light pass. */
final class MotionPainter {
    private static final FxCurve SIZE = FxCurve.of(new Key(0, .24f), new Key(.054f, 1.08f),
            new Key(.25f, .87f), new Key(.74f, .79f), new Key(1, 0));
    private static final FxCurve ALPHA = FxCurve.of(new Key(0, .52f), new Key(.08f, 1),
            new Key(.6f, .86f), new Key(1, 0));
    private static final FxCurve MARK = FxCurve.of(new Key(0, .8f), new Key(.09f, 1),
            new Key(.28f, .52f), new Key(1, 0));

    private MotionPainter() { }

    static void paint(PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffer,
                      MotionSequence.Step step, float age, float detail) {
        if (step.spans().isEmpty() && step.marks().isEmpty()) return;
        if (step.spans().stream().anyMatch(span -> !span.trail().isEmpty())) {
            pass(frame, buffer, step, age, detail, false);
        }
        pass(frame, buffer, step, age, detail, true);
    }

    private static void pass(PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffer,
                             MotionSequence.Step step, float age, float detail, boolean light) {
        PoseStack pose = frame.poseStack();
        Vec3 camera = frame.camera().getPosition();
        RenderType type = VisualFxRenderer.material(light ? VisualMaterials.GLOW : VisualMaterials.EMISSIVE,
                EnergyGeometry.WHITE);
        VertexConsumer out = buffer.getBuffer(type);
        try {
            if (light) for (var mark : step.marks()) surface(out, pose, camera, mark, age, detail);
            for (var s : step.spans()) {
                boolean shard = !s.trail().isEmpty();
                if (!shard && !light) continue;
                float life = (age - s.birth()) / s.life();
                float size = s.size() * SIZE.value(life);
                float alpha = ALPHA.value(life);
                Vec3 point = s.from().lerp(s.to(), age - (int) age).subtract(camera);
                if (size < .0005f || point.lengthSqr() < .02) continue;
                if (light && shard && detail > .5f) {
                    streak(out, pose.last().pose(), s, camera, point, age, size, alpha);
                }
                pose.pushPose();
                try {
                    pose.translate(point.x, point.y, point.z);
                    if (shard) {
                        pose.mulPose(Axis.YP.rotation(s.phase() + .18f * age));
                        pose.mulPose(Axis.ZP.rotation(.41f * age - s.phase()));
                        VolumeGeometry.crystal(out, pose, size, size * 2.35f, alpha,
                                light ? 0x56D9FC : s.gold() ? 0xA47B68 : 0x5155A2,
                                s.gold() ? 0xFFF2BD : 0xA3FAFF, light);
                    } else {
                        pose.mulPose(frame.camera().rotation());
                        EnergyGeometry.disc(out, pose.last().pose(), size * 1.65f, 6, alpha, .02f * alpha,
                                s.gold() ? 1 : .38f, s.gold() ? .81f : .94f, s.gold() ? .48f : 1);
                    }
                } finally {
                    pose.popPose();
                }
            }
        } finally {
            buffer.endBatch(type);
        }
    }

    /** Actual positions over a fixed time interval stretch naturally with velocity. Stop at the latest contact. */
    private static void streak(VertexConsumer out, Matrix4f matrix, MotionSequence.Span s, Vec3 camera,
                               Vec3 point, float age, float size, float alpha) {
        Vec3 previous = point, oldSide = null;
        float head = 1;
        for (int i = s.trail().size() - 1; i >= 0; i--) {
            var sample = s.trail().get(i);
            Vec3 tail = sample.position().subtract(camera);
            Vec3 tangent = previous.subtract(tail);
            if (tangent.lengthSqr() < 1e-9) continue;
            Vec3 side = tangent.cross(previous).normalize();
            if (side.lengthSqr() < .5) break;
            if (oldSide != null && side.dot(oldSide) < 0) side = side.scale(-1);
            float weight = Math.max(0, 1 - (age - sample.tick()) / 3);
            Vec3 a = (oldSide == null ? side : oldSide).scale(head * size * .48);
            Vec3 b = side.scale(weight * size * .48);
            edge(out, matrix, previous.add(a), head, 0, alpha, s.gold());
            edge(out, matrix, previous.subtract(a), head, 1, alpha, s.gold());
            edge(out, matrix, tail.subtract(b), weight, 1, alpha, s.gold());
            edge(out, matrix, tail.add(b), weight, 0, alpha, s.gold());
            if (weight == 0) break;
            head = weight;
            oldSide = side;
            previous = tail;
        }
    }

    private static void edge(VertexConsumer out, Matrix4f matrix, Vec3 p, float progress, float v,
                             float alpha, boolean gold) {
        EnergyGeometry.vertex(out, matrix, (float) p.x, (float) p.y, (float) p.z, progress, v,
                gold ? 1f : .28f, gold ? .76f : .86f, gold ? .39f : 1f, .68f * alpha * progress);
    }

    private static void surface(VertexConsumer out, PoseStack pose, Vec3 camera, MotionSequence.Mark mark,
                                float age, float detail) {
        MotionContact hit = mark.hit();
        Vec3 p = hit.point().subtract(camera);
        Vec3 n = hit.normal();
        if (n.dot(p) >= 0) return;
        float t = (age - mark.birth()) / mark.life();
        float alpha = MARK.value(t);
        pose.pushPose();
        try {
            pose.translate(p.x, p.y, p.z);
            pose.mulPose(new Quaternionf().rotationTo(0, 0, 1, (float) n.x, (float) n.y, (float) n.z));
            pose.mulPose(Axis.ZP.rotation(mark.angle()));
            Matrix4f matrix = pose.last().pose();
            int segments = detail > .8f ? 24 : 12;
            if (hit.water()) {
                float radius = hit.radius() * (.12f + .86f * FxCurve.Ease.OUT.apply(t));
                EnergyGeometry.ringBand(out, matrix, radius * .88f, radius, segments, 0, 360,
                        .12f * alpha, .8f * alpha, .56f, .94f, 1);
                if (t > .18f && detail > .7f) {
                    float echo = hit.radius() * .61f * FxCurve.Ease.OUT.apply(t - .18f);
                    EnergyGeometry.ringBand(out, matrix, echo * .86f, echo, segments, 0, 360,
                            0, .51f * alpha, .46f, .78f, 1);
                }
            } else {
                float radius = Math.min(hit.radius(), .24f) * (.38f + .62f * FxCurve.Ease.OUT.apply(t * 5));
                EnergyGeometry.disc(out, matrix, radius, segments / 2, .58f * alpha, 0, .32f, .76f, 1);
                for (int i = 0; i < 3; i++) {
                    EnergyGeometry.ringBand(out, matrix, radius * .62f, radius * .81f, segments,
                            i * 120 + 12 * t, 54 - 31 * t, .88f * alpha, .08f * alpha, 1, .81f, .49f);
                }
            }
        } finally {
            pose.popPose();
        }
    }
}
