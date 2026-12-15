package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

/**
 * III02 恼鬼召唤（第01轮重做）。由 {@link AncientStatusVisuals} 的 VEX_SUMMON 分支委托。
 *
 * <p>服务端事件（状态签名，只读）：COMMIT = 出生（a = b = 出生点，16t）；HIT = 攻击（a = 恼鬼眼位，b = 目标眼位，7t）；
 * RESIST = 消失烟团（b = 恼鬼中心，8t）；BEGIN/UPDATE = 存活（每 8t 刷新）。
 *
 * <p>黯墨 0x5A2070 在加色下几乎不可见：主体（法圈、暗柱、攻击线、烟团、暗雾）走 SHADER_ALPHA 非加色，
 * 亮缘与亮芯走加色。存活期每 16t 的沉降暗烟与出生 / 消失粒子仍由 {@link AncientStatusVisuals} 放出。
 * 着色器不可用时返回 false，调用方回到原写法。
 */
final class AncientVexSummonVisual {
    private static final int RIM = 0xCE9BE3;
    private static final float SIGIL_UV = .92f;
    private static final float MIN_ANGLE = .0045f;

    private AncientVexSummonVisual() { }

    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event,
                          LivingEntity target, Vec3 feet, double now, float age, float alpha, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.VEX_UMBRA)) return false;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        switch (event.phase()) {
            case COMMIT -> birth(frame, buffers, view, camera, event, age, alpha, detail, ink);
            case HIT -> strike(frame, buffers, view, camera, event, age, alpha, ink);
            case RESIST -> vanish(frame, buffers, event, age, alpha, ink);
            case BEGIN, UPDATE -> {
                if (target != null && target.isAlive() && detail > .5f && feet.distanceToSqr(camera) <= 24 * 24) {
                    Vec3 chest = feet.add(0, target.getBbHeight() * .5, 0);
                    float pulse = .85f + .15f * Mth.sin((float) (now * .2));
                    billboard(frame, buffers, ForbiddenVisualMaterials.VEX_HAZE, chest,
                            Math.max(.45f, target.getBbHeight() * .65f), (float) (now * .02),
                            .3f * pulse * alpha * near(chest, camera), ink);
                }
            }
            default -> { }
        }
        return true;
    }

    /** 出生：r .7 暗色法圈（双环 + 五辐）+ 加色亮缘，4t 展开、10–16t 淡出；暗柱 r .3 高 1.5，5t 升起、3t 散去。 */
    private static void birth(PostCompositeLayer.Frame frame, MultiBufferSource buffers, Matrix4f view, Vec3 camera,
                              AncientSpellFx event, float age, float alpha, float detail, int ink) {
        Vec3 at = event.b();
        Vec3 ground = at.add(0, .025, 0);
        float form = smooth(age / 4f);
        float fade = (1 - smooth((age - 10) / 6f)) * alpha;
        float half = .7f / SIGIL_UV * (.6f + .4f * form);
        float spin = (float) (age * .06 + event.instance() * .5);
        groundQuad(buffers.getBuffer(material(ForbiddenVisualMaterials.VEX_SIGIL)), view, camera, ground, half, spin,
                .85f * fade, ink);
        groundQuad(buffers.getBuffer(material(ForbiddenVisualMaterials.VEX_RIM)), view, camera, ground.add(0, .004, 0),
                half, spin, .6f * fade, RIM);
        if (age < 8) {
            float height = 1.5f * smooth(age / 5f);
            float pillar = .7f * (1 - smooth((age - 5) / 3f)) * alpha;
            column(buffers.getBuffer(material(ForbiddenVisualMaterials.VEX_PILLAR)), view, camera, at, .3f, height,
                    pillar, detail <= .5f ? 10 : 16, ink);
        }
    }

    /** 攻击：宽 .04 的非加色暗线 + 宽 .012 的加色亮芯，7t；命中点加色小环 4t。 */
    private static void strike(PostCompositeLayer.Frame frame, MultiBufferSource buffers, Matrix4f view, Vec3 camera,
                               AncientSpellFx event, float age, float alpha, int ink) {
        float k = (1 - age / 7f) * alpha;
        if (k <= .005f) return;
        Vec3 a = event.a(), b = event.b();
        Vec3[] points = new Vec3[6];
        for (int i = 0; i < points.length; i++) points[i] = a.lerp(b, (double) i / (points.length - 1));
        ribbon(buffers.getBuffer(material(ForbiddenVisualMaterials.VEX_LINE)), view, camera, points, .04f, ink, .85f * k);
        ribbon(buffers.getBuffer(material(ForbiddenVisualMaterials.VEX_EDGE)), view, camera, points, .012f, RIM, .72f * k);
        if (age < 4) billboard(frame, buffers, ForbiddenVisualMaterials.VEX_RIM, b, .22f * (1 + .3f * age), 0,
                .7f * (1 - age / 4) * alpha * near(b, camera), RIM);
    }

    /** 消失：两团扩散的暗烟（非加色），8t。 */
    private static void vanish(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event, float age,
                               float alpha, int ink) {
        Vec3 camera = frame.camera().getPosition();
        Vec3 at = event.b();
        float grow = smooth(age / 8f);
        float fade = .75f * (1 - grow) * alpha;
        float spin = (float) (event.instance() * .7);
        billboard(frame, buffers, ForbiddenVisualMaterials.VEX_PUFF, at, .35f + .55f * grow, spin + age * .04f,
                fade * near(at, camera), ink);
        Vec3 upper = at.add(0, .25 + .2 * grow, 0);
        billboard(frame, buffers, ForbiddenVisualMaterials.VEX_PUFF, upper, (.35f + .55f * grow) * .7f,
                -spin - age * .05f, .6f * fade * near(upper, camera), ink);
    }

    // ==================== 几何 ====================

    /** 竖直圆筒：U 绕圈 0..4（整数周期），V 高度 0..1；近相机淡出。 */
    private static void column(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 base, float radius, float height,
                               float alpha, int segments, int rgb) {
        if (alpha <= .005f || height <= .02f) return;
        for (int index = 0; index < segments; index++) {
            double a0 = 2 * Math.PI * index / segments, a1 = 2 * Math.PI * (index + 1) / segments;
            Vec3 b0 = base.add(Math.cos(a0) * radius, 0, Math.sin(a0) * radius);
            Vec3 b1 = base.add(Math.cos(a1) * radius, 0, Math.sin(a1) * radius);
            Vec3 t0 = b0.add(0, height, 0), t1 = b1.add(0, height, 0);
            float u0 = 4f * index / segments, u1 = 4f * (index + 1) / segments;
            emit(out, view, camera, b0, u0, 0, rgb, alpha * near(b0, camera));
            emit(out, view, camera, b1, u1, 0, rgb, alpha * near(b1, camera));
            emit(out, view, camera, t1, u1, 1, rgb, alpha * near(t1, camera));
            emit(out, view, camera, t0, u0, 1, rgb, alpha * near(t0, camera));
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

    private static void billboard(PostCompositeLayer.Frame frame, MultiBufferSource buffers, ResourceLocation id, Vec3 at,
                                  float size, float spin, float alpha, int rgb) {
        if (size <= .01f || alpha <= .005f) return;
        Vec3 camera = frame.camera().getPosition();
        PoseStack pose = frame.poseStack();
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.mulPose(frame.camera().rotation());
        pose.mulPose(Axis.ZP.rotation(spin));
        EnergyGeometry.texturedQuad(buffers.getBuffer(material(id)), pose.last().pose(), size, Mth.clamp(alpha, 0, 1),
                red(rgb), green(rgb), blue(rgb));
        pose.popPose();
    }

    /** 面向相机的条带；U = 沿线米数，V = 横向 0..1；远处不细于约 1 像素；近相机淡出。 */
    private static void ribbon(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3[] points, float width, int rgb,
                               float alpha) {
        int n = points.length - 1;
        if (n < 1 || alpha <= .005f) return;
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
            float a = alpha * near(point, camera);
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

    private static float near(Vec3 point, Vec3 camera) {
        return smooth(((float) point.distanceTo(camera) - .5f) / 1.5f);
    }

    private static float smooth(float x) {
        float t = Mth.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
