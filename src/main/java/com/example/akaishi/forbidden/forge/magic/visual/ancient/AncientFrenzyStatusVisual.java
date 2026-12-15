package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

/**
 * IV14 恶意收购 · 狂暴态（第01轮重做）。由 {@link AncientStatusVisuals} 的 FRENZY_WAVE 分支委托。
 * <ul>
 *   <li>BEGIN 前 4t：胸口药剂溅射盘 r .4 弹出（SHADER_ALPHA，模式 5）。</li>
 *   <li>持续：头顶炼金漩涡符标（SHADER_ALPHA，模式 4），alpha .6、1.5Hz 脉动；16 格内且细节 &gt; .5 才画。</li>
 *   <li>HIT（服务端每次实际挥击）：挥击方向一道品红短弧 0.5×0.04，4t（加色，复用浪尖材质）。</li>
 * </ul>
 * 眼点、药雾与结束药雾仍由 {@link AncientStatusVisuals} 的 tick / STOP 处理。
 * 着色器不可用时返回 false，调用方回到原 control 写法。
 */
final class AncientFrenzyStatusVisual {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int LIGHT = 0xF6D8F2;
    private static final float MIN_ANGLE = .0045f;

    private AncientFrenzyStatusVisual() { }

    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event,
                          LivingEntity target, Vec3 head, Vec3 chest, double now, float age, float alpha,
                          float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.FRENZY_WAVE)) return false;
        Vec3 camera = frame.camera().getPosition();
        PoseStack pose = frame.poseStack();
        if (event.phase() == AncientSpellFx.Phase.HIT) {
            if (age < 4) swing(buffers, pose.last().pose(), camera, event, chest, age);
            return true;
        }
        boolean nearby = head.distanceToSqr(camera) <= 16 * 16 && detail > .5f;
        if (nearby) {
            float pulse = .6f * (.8f + .2f * Mth.sin((float) (now * Math.PI * 2 * 1.5 / 20)));
            facing(pose, frame, buffers, ForbiddenVisualMaterials.FRENZY_MARK, head, .21f,
                    (float) (now * .05), pulse * alpha, ink);
        }
        if (age < 4 && event.phase() == AncientSpellFx.Phase.BEGIN) {
            float pop = Math.min(1, (age + 1) / 2);
            facing(pose, frame, buffers, ForbiddenVisualMaterials.FRENZY_SPLASH, chest, .4f * pop,
                    event.instance() * .7f, .85f * (1 - age / 4), ink);
        }
        return true;
    }

    private static void facing(PoseStack pose, PostCompositeLayer.Frame frame, MultiBufferSource buffers,
                               ResourceLocation material, Vec3 at, float size, float spin, float alpha, int rgb) {
        if (size <= .01f || alpha <= .01f) return;
        Vec3 camera = frame.camera().getPosition();
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.mulPose(frame.camera().rotation());
        pose.mulPose(Axis.ZP.rotation(spin));
        EnergyGeometry.texturedQuad(buffers.getBuffer(EnergyRenderTypes.material(material, EnergyGeometry.WHITE)),
                pose.last().pose(), size, Mth.clamp(alpha, 0, 1), red(rgb), green(rgb), blue(rgb));
        pose.popPose();
    }

    /** 挥击短弧：位于胸口前 .42，弧面垂直于挥击方向，张角 100° 居上，半径 .5、宽 .04。 */
    private static void swing(MultiBufferSource buffers, Matrix4f view, Vec3 camera, AncientSpellFx event, Vec3 chest,
                              float age) {
        Vec3 d = event.b().subtract(event.a());
        if (d.lengthSqr() < 1e-6) return;
        d = d.normalize();
        Vec3 side = d.cross(UP);
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        Vec3 up = side.cross(d).normalize();
        Vec3 center = chest.add(d.scale(.42));
        int n = 12;
        Vec3[] points = new Vec3[n + 1];
        // 随时间沿弧扫过：前 2t 张开，后 2t 尾端收拢。
        float head = Mth.clamp(age / 2, 0, 1), tail = Mth.clamp((age - 2) / 2, 0, 1);
        for (int i = 0; i <= n; i++) {
            double t = tail + (head - tail) * i / n;
            double theta = Math.toRadians(140 - 100 * t);
            points[i] = center.add(side.scale(.5 * Math.cos(theta))).add(up.scale(.5 * Math.sin(theta)));
        }
        if (head - tail <= .01f) return;
        VertexConsumer out = buffers.getBuffer(EnergyRenderTypes.material(ForbiddenVisualMaterials.FRENZY_CREST,
                EnergyGeometry.WHITE));
        float alpha = .9f * (1 - age / 4);
        Vec3 previous = null, previousSide = null;
        float previousU = 0, previousAlpha = 0;
        double u = 0;
        for (int i = 0; i <= n; i++) {
            Vec3 point = points[i];
            Vec3 tangent = points[Math.min(i + 1, n)].subtract(points[Math.max(i - 1, 0)]);
            Vec3 s = tangent.cross(camera.subtract(point));
            if (s.lengthSqr() < 1e-10) s = tangent.cross(UP);
            if (s.lengthSqr() < 1e-10) s = new Vec3(1, 0, 0);
            s = s.normalize().scale(Math.max(.04, MIN_ANGLE * point.distanceTo(camera)) / 2);
            if (i > 0) u += point.distanceTo(points[i - 1]);
            float a = alpha * (float) Math.sin(Math.PI * i / n);
            if (previous != null) {
                emit(out, view, camera, previous.subtract(previousSide), previousU, 0, previousAlpha);
                emit(out, view, camera, previous.add(previousSide), previousU, 1, previousAlpha);
                emit(out, view, camera, point.add(s), (float) u, 1, a);
                emit(out, view, camera, point.subtract(s), (float) u, 0, a);
            }
            previous = point;
            previousSide = s;
            previousU = (float) u;
            previousAlpha = a;
        }
    }

    private static void emit(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 point, float u, float v, float alpha) {
        EnergyGeometry.vertex(out, view, (float) (point.x - camera.x), (float) (point.y - camera.y),
                (float) (point.z - camera.z), u, v, red(LIGHT), green(LIGHT), blue(LIGHT), Mth.clamp(alpha, 0, 1));
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
