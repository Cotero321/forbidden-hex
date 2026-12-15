package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import java.util.Random;

/**
 * III01 自爆（第01轮重做）：收缩 → 爆发。
 *
 * <p>服务端在施放瞬间结算伤害并发一次 ACTION/PULSE：a = b = 施法者脚下，p0 = 半径 5。本类只读这三项。
 * 时序：0–3t 12 道炽光流痕自半径 2 收向施法者、胸口热芯变大 → 3t 爆发：地面冲击环 .3R→R（6t）、
 * 半球热浪壳 r 5 / h 3（alpha .3→0，8t，菲涅尔边亮）、3t 核闪、16 颗余烬 → 焦痕（非加色）12t 淡出。
 *
 * <p>禁止全屏闪光：施法者第一人称时热壳与核闪压到 30%，核闪离相机近时再淡出。
 * 回退：着色器不可用时调用原 {@link AncientActionRecipes#paint}，画面同第01轮前；余烬两条路径相同。
 * 预算：细节 ≤ .5 流痕 6 道、无焦痕；&lt; .72 热壳网格减半；余烬同第01轮前。
 */
final class AncientSelfBurstVisual implements AncientFxDirector.Effect {
    private static final int SCORCH = 0x2A1510;
    private static final int WHITE_HOT = 0xFFE6C8;
    private static final float CHARGE = 3f, RING = 6f, SHELL = 8f, SCORCH_TICKS = 12f;
    private static final int LIFE = 16;
    private static final int FALLBACK_LIFE = 12;
    private static final float RING_UV = .92f;
    private static final float MIN_ANGLE = .0045f;

    private AncientSpellFx event;
    private long lastTick = Long.MIN_VALUE;
    private int ink = 0xFF6A2A;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() != AncientSpellFx.Phase.PULSE || Cue.from(next.flags()) != Cue.ACTION) return;
        event = next;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        long now = level.getGameTime();
        int elapsed = (int) (now - event.worldTick());
        if (elapsed >= LIFE) return false;
        if (elapsed == (int) CHARGE && now != lastTick) {
            lastTick = now;
            embers(level, now);
        }
        return true;
    }

    /** 余烬：与第01轮前相同（16 颗，细节 ≤ .72 减半，≤ .5 无）。 */
    private void embers(ClientLevel level, long now) {
        Vec3 at = event.a();
        float detail = ClientVisualBudget.detailScale(level, at);
        if (detail <= .5f) return;
        int count = detail <= .72f ? 8 : 16;
        double spread = 1.5;
        Random random = new Random(now ^ event.instance());
        for (int index = 0; index < count; index++) {
            Vec3 offset = AncientFieldBrush.radial(random.nextDouble() * 2 * Math.PI,
                    spread * Math.sqrt(random.nextDouble()), 0);
            Vec3 point = at.add(offset).add(0, .12, 0);
            AkaishiMagicParticles.trail(level, event.spell().source(), event.spell().ink(), SpellCarrierForm.FIELD,
                    ink, point.x, point.y, point.z, 1, .08);
        }
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial;
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        boolean custom = ClientVisualShaders.available(ForbiddenVisualShaders.SELF_BURST);
        PoseStack pose = frame.poseStack();
        Vec3 feet = event.a();
        if (!custom) {
            if (age >= FALLBACK_LIFE) return;
            pose.pushPose();
            try {
                pose.translate(feet.x - camera.x, feet.y - camera.y, feet.z - camera.z);
                var brush = new AncientFieldBrush(pose, buffers, ink, detail, frame.camera().rotation());
                AncientActionRecipes.paint(brush, event, Cue.ACTION, age, Vec3.ZERO, event.b().subtract(feet));
            } finally {
                pose.popPose();
            }
            return;
        }
        boolean firstPerson = false;
        if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            var minecraft = Minecraft.getInstance();
            firstPerson = caster == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        }
        float self = firstPerson ? .3f : 1f;
        Matrix4f view = new Matrix4f(pose.last().pose());
        float radius = event.p0();
        Vec3 center = feet.add(0, .65, 0);
        float spin = (float) (event.instance() * .41);
        if (age < CHARGE) {
            converge(frame, buffers, view, camera, feet, center, age, self, detail);
            return;
        }
        float t = age - CHARGE;
        float reach = .3f + .7f * smooth(t / RING);
        // 1) 焦痕（非加色）先画，加色层叠在上面。
        if (detail > .5f) {
            float scorch = .6f * (1 - smooth((t - 4) / (SCORCH_TICKS - 4)));
            groundQuad(buffers.getBuffer(material(ForbiddenVisualMaterials.BURST_SCORCH)), view, camera,
                    feet.add(0, .04, 0), radius * (.3f + .6f * smooth(t / RING)) / RING_UV, spin, scorch, SCORCH);
        }
        // 2) 地面冲击环 .3R→R，6t 内淡出。
        groundQuad(buffers.getBuffer(material(ForbiddenVisualMaterials.BURST_RING)), view, camera,
                feet.add(0, .07, 0), radius * reach / RING_UV, spin, .85f * (1 - smooth((t - 2) / 4f)), ink);
        // 3) 半球热浪壳 r 5 / h 3，alpha .3→0，8t。
        if (t < SHELL) {
            float grow = .25f + .75f * smooth(t / 4f);
            shell(buffers.getBuffer(material(ForbiddenVisualMaterials.BURST_SHELL)), view, camera, feet,
                    radius * grow, 3f * grow, .3f * (1 - t / SHELL) * self, detail < .72f ? 16 : 28,
                    detail < .72f ? 4 : 7, ink);
        }
        // 4) 核闪 3t；不铺满屏幕。
        if (t < 3) billboard(pose, frame, buffers, ForbiddenVisualMaterials.BURST_CORE, center,
                .9f * (.6f + .4f * smooth(t)), .8f * (1 - t / 3) * near(center, camera) * self, mix(ink, WHITE_HOT, .4f));
    }

    // ==================== 收缩 ====================

    private void converge(PostCompositeLayer.Frame frame, MultiBufferSource buffers, Matrix4f view, Vec3 camera,
                          Vec3 feet, Vec3 center, float age, float self, float detail) {
        float s = smooth(age / CHARGE);
        float a = .85f * smooth(age / .6f);
        int count = detail <= .5f ? 6 : 12;
        Vec3 base = feet.add(0, .6, 0);
        VertexConsumer out = buffers.getBuffer(material(ForbiddenVisualMaterials.BURST_STREAK));
        for (int index = 0; index < count; index++) {
            double angle = index * 2 * Math.PI / count + event.instance() * .3;
            Vec3 dir = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            double head = .15 + 1.85 * (1 - s);
            double tail = head + .55 * (1 - .5 * s);
            Vec3[] points = {base.add(dir.scale(tail)), base.add(dir.scale((tail + head) / 2)), base.add(dir.scale(head))};
            ribbon(out, view, camera, points, new float[]{0, .5f * a, a}, .06f, ink);
        }
        billboard(frame.poseStack(), frame, buffers, ForbiddenVisualMaterials.BURST_CORE, center, .15f + .3f * s,
                (.4f + .4f * s) * near(center, camera) * self, ink);
    }

    // ==================== 几何 ====================

    /** 半球壳：U 绕圈 0..8（整数周期），V 仰角 0..1；alpha 按菲涅尔（边亮、正对视线淡）与近相机淡出。 */
    private static void shell(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 feet, float radius, float height,
                              float alpha, int segments, int rings, int rgb) {
        if (alpha <= .005f || radius <= .05f) return;
        Vec3[][] points = new Vec3[segments + 1][rings + 1];
        float[][] alphas = new float[segments + 1][rings + 1];
        for (int i = 0; i <= segments; i++) {
            double theta = 2 * Math.PI * i / segments;
            for (int j = 0; j <= rings; j++) {
                double phi = Math.PI * .5 * j / rings;
                double c = Math.cos(phi), s = Math.sin(phi);
                Vec3 p = feet.add(Math.cos(theta) * c * radius, s * height, Math.sin(theta) * c * radius);
                Vec3 normal = new Vec3(Math.cos(theta) * c / radius, s / height, Math.sin(theta) * c / radius).normalize();
                Vec3 toCamera = camera.subtract(p);
                double facing = toCamera.lengthSqr() < 1e-8 ? 1 : Math.abs(normal.dot(toCamera.normalize()));
                float rim = (float) Math.pow(1 - facing, 1.5);
                points[i][j] = p;
                alphas[i][j] = alpha * (.25f + .75f * rim) * near(p, camera);
            }
        }
        for (int i = 0; i < segments; i++) {
            float u0 = 8f * i / segments, u1 = 8f * (i + 1) / segments;
            for (int j = 0; j < rings; j++) {
                float v0 = (float) j / rings, v1 = (float) (j + 1) / rings;
                emit(out, view, camera, points[i][j], u0, v0, rgb, alphas[i][j]);
                emit(out, view, camera, points[i + 1][j], u1, v0, rgb, alphas[i + 1][j]);
                emit(out, view, camera, points[i + 1][j + 1], u1, v1, rgb, alphas[i + 1][j + 1]);
                emit(out, view, camera, points[i][j + 1], u0, v1, rgb, alphas[i][j + 1]);
            }
        }
    }

    private static void groundQuad(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, float half, float spin,
                                   float alpha, int rgb) {
        if (half <= .01f || alpha <= .005f) return;
        Vec3 ex = new Vec3(Math.cos(spin), 0, Math.sin(spin)).scale(half);
        Vec3 ez = new Vec3(-Math.sin(spin), 0, Math.cos(spin)).scale(half);
        emit(out, view, camera, center.subtract(ex).subtract(ez), 0, 0, rgb, alpha);
        emit(out, view, camera, center.add(ex).subtract(ez), 1, 0, rgb, alpha);
        emit(out, view, camera, center.add(ex).add(ez), 1, 1, rgb, alpha);
        emit(out, view, camera, center.subtract(ex).add(ez), 0, 1, rgb, alpha);
    }

    private static void billboard(PoseStack pose, PostCompositeLayer.Frame frame, MultiBufferSource buffers,
                                  ResourceLocation id, Vec3 at, float size, float alpha, int rgb) {
        if (size <= .01f || alpha <= .005f) return;
        Vec3 camera = frame.camera().getPosition();
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.mulPose(frame.camera().rotation());
        EnergyGeometry.texturedQuad(buffers.getBuffer(material(id)), pose.last().pose(), size, Mth.clamp(alpha, 0, 1),
                red(rgb), green(rgb), blue(rgb));
        pose.popPose();
    }

    /** 面向相机的条带，逐点 alpha；U = 沿线米数，V = 横向 0..1；远处不细于约 1 像素。 */
    private static void ribbon(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3[] points, float[] alphas,
                               float width, int rgb) {
        int n = points.length - 1;
        Vec3 previous = null, previousSide = null;
        float previousU = 0, previousAlpha = 0;
        double u = 0;
        for (int i = 0; i <= n; i++) {
            Vec3 point = points[i];
            Vec3 tangent = points[Math.min(i + 1, n)].subtract(points[Math.max(i - 1, 0)]);
            Vec3 s = tangent.cross(camera.subtract(point));
            if (s.lengthSqr() < 1e-10) s = tangent.cross(new Vec3(0, 1, 0));
            if (s.lengthSqr() < 1e-10) s = new Vec3(1, 0, 0);
            s = s.normalize().scale(Math.max(width, MIN_ANGLE * point.distanceTo(camera)) / 2);
            if (i > 0) u += point.distanceTo(points[i - 1]);
            float a = alphas[i] * near(point, camera);
            if (previous != null) {
                emit(out, view, camera, previous.subtract(previousSide), previousU, 0, rgb, previousAlpha);
                emit(out, view, camera, previous.add(previousSide), previousU, 1, rgb, previousAlpha);
                emit(out, view, camera, point.add(s), (float) u, 1, rgb, a);
                emit(out, view, camera, point.subtract(s), (float) u, 0, rgb, a);
            }
            previous = point;
            previousSide = s;
            previousU = (float) u;
            previousAlpha = a;
        }
    }

    private static RenderType material(ResourceLocation id) {
        return EnergyRenderTypes.material(id, EnergyGeometry.WHITE);
    }

    private static void emit(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 point, float u, float v, int rgb,
                             float alpha) {
        EnergyGeometry.vertex(out, view, (float) (point.x - camera.x), (float) (point.y - camera.y),
                (float) (point.z - camera.z), u, v, red(rgb), green(rgb), blue(rgb), Mth.clamp(alpha, 0, 1));
    }

    /** 离相机 .5–2 格淡入。 */
    private static float near(Vec3 point, Vec3 camera) {
        return smooth(((float) point.distanceTo(camera) - .5f) / 1.5f);
    }

    private static float smooth(float x) {
        float t = Mth.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static int mix(int from, int to, float amount) {
        float t = Mth.clamp(amount, 0, 1);
        int r = Math.round(Mth.lerp(t, from >> 16 & 255, to >> 16 & 255));
        int g = Math.round(Mth.lerp(t, from >> 8 & 255, to >> 8 & 255));
        int b = Math.round(Mth.lerp(t, from & 255, to & 255));
        return r << 16 | g << 8 | b;
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
