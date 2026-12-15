package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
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

/**
 * II07 闪现（第01轮重做）：起点风隙 → 螺旋风痕 → 终点涡环。
 *
 * <p>服务端只在落点合法、传送完成后发一次 ACTION/PULSE：a = 起点脚下，b = 终点脚下；被拒绝的路径不发包，
 * 所以这里画的都是服务端确认过的两点。本类只读 a、b 与施法者 id。
 * 时序（12t）：起点竖直风隙 1.5t 张开、7t 合拢，地面风环外扩；6 道螺旋风痕 0–3t 由起点追到终点、尾巴随后收拢；
 * 终点风环 0–3t 内收，接三臂涡环外扩；终点较窄的风隙 2t 起张开。
 *
 * <p>施法者第一人称时终点各层压到 30%；所有层离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例，画面同第01轮前（6t）。
 * 预算：细节 ≤ .5 风痕 3 道、无起点风环。
 */
final class AncientBlinkVisual implements AncientFxDirector.Effect {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int LIFE = 12;
    private static final float RING_UV = .88f, VORTEX_UV = .9f;
    private static final float MIN_ANGLE = .0045f;

    private final AncientFieldActionVisuals fallback = new AncientFieldActionVisuals();
    private AncientSpellFx event;
    private int ink = 0x6FD3E8;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        fallback.onEvent(level, next);
        if (next.phase() != AncientSpellFx.Phase.PULSE || Cue.from(next.flags()) != Cue.ACTION) return;
        event = next;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        fallback.tick(level);
        return level.getGameTime() - event.worldTick() < LIFE;
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.BLINK_RIFT)) {
            fallback.render(level, frame, buffers);
            return;
        }
        float age = (float) (level.getGameTime() - event.worldTick()) + frame.partialTick();
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        boolean firstPerson = false;
        if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            var minecraft = Minecraft.getInstance();
            firstPerson = caster == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        }
        float self = firstPerson ? .3f : 1f;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 start = event.a(), end = event.b();
        float spin = (float) (event.instance() * .37);

        // 1) 起点：地面风环外扩 + 竖直风隙（1.5t 张开、7t 合拢）。
        if (detail > .5f) groundQuad(buffers.getBuffer(material(ForbiddenVisualMaterials.BLINK_RING)), view, camera,
                start.add(0, .05, 0), (.4f + 1.2f * smooth(age / 6)) / RING_UV, spin + age * .08f,
                .8f * smooth(age / .8f) * (1 - smooth((age - 2) / 6)), ink);
        float open = smooth(age / 1.5f) * (1 - smooth((age - 1.5f) / 7));
        slit(buffers.getBuffer(material(ForbiddenVisualMaterials.BLINK_SLIT)), view, camera, start,
                .55f * open, 2.1f, .9f * open, ink);

        // 2) 路径：螺旋风痕自起点追向终点，尾巴随后收拢。
        streaks(buffers.getBuffer(material(ForbiddenVisualMaterials.BLINK_STREAK)), view, camera, start, end, age,
                detail <= .5f ? 3 : 6);

        // 3) 终点：风环内收 → 三臂涡环外扩，较窄的风隙。
        groundQuad(buffers.getBuffer(material(ForbiddenVisualMaterials.BLINK_RING)), view, camera,
                end.add(0, .05, 0), (1.4f - 1.1f * smooth(age / 3)) / RING_UV, -spin - age * .1f,
                .8f * smooth(age / .6f) * (1 - smooth((age - 2) / 1.5f)) * self, ink);
        if (age > 2.5f) groundQuad(buffers.getBuffer(material(ForbiddenVisualMaterials.BLINK_VORTEX)), view, camera,
                end.add(0, .07, 0), (.3f + 1f * smooth((age - 2.5f) / 5)) / VORTEX_UV, spin - age * .3f,
                .75f * smooth(age - 2.5f) * (1 - smooth((age - 6) / 5)) * self, ink);
        float openEnd = smooth((age - 2) / 1.5f) * (1 - smooth((age - 3.5f) / 6.5f));
        slit(buffers.getBuffer(material(ForbiddenVisualMaterials.BLINK_SLIT)), view, camera, end,
                .35f * openEnd, 1.9f, .75f * openEnd * self, ink);
    }

    private void streaks(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 start, Vec3 end, float age, int count) {
        Vec3 path = end.subtract(start);
        double length = path.length();
        if (length < .1) return;
        Vec3 axis = path.scale(1 / length);
        Vec3 side = axis.cross(UP);
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 lift = side.cross(axis).normalize();
        float head = smooth(age / 3);
        float tail = smooth((age - 1.5f) / 5);
        float fade = 1 - smooth((age - 7) / 4);
        if (head - tail < .01f || fade <= 0) return;
        int samples = Mth.clamp((int) Math.ceil(length * 3 * (head - tail)) + 2, 3, 40);
        Vec3 base = start.add(0, .9, 0);
        for (int k = 0; k < count; k++) {
            double phase = k * 2 * Math.PI / count + event.instance() * .5;
            Vec3[] points = new Vec3[samples + 1];
            float[] alphas = new float[samples + 1];
            for (int i = 0; i <= samples; i++) {
                float f = (float) i / samples;
                double s = tail + (head - tail) * f;
                double angle = phase + s * length * 1.7;
                double radius = .12 + .28 * Math.sin(Math.PI * s);
                points[i] = base.add(path.scale(s)).add(side.scale(Math.cos(angle) * radius))
                        .add(lift.scale(Math.sin(angle) * radius));
                alphas[i] = .75f * fade * smooth(f / .5f) * (1 - .6f * smooth((f - .9f) / .1f));
            }
            ribbon(out, view, camera, points, alphas, .05f, ink);
        }
    }

    // ==================== 几何 ====================

    /** 竖直风隙：绕 Y 轴朝向相机的方片；U 横向 0..1，V 自下 0 到上 1。中点离相机近时整片淡出（第一人称站在缝里不糊屏）。 */
    private static void slit(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 feet, float halfWidth, float height,
                             float alpha, int rgb) {
        if (halfWidth <= .005f || alpha <= .005f) return;
        Vec3 middle = feet.add(0, height / 2, 0);
        float a = alpha * near(middle, camera);
        if (a <= .005f) return;
        Vec3 toCamera = new Vec3(camera.x - feet.x, 0, camera.z - feet.z);
        Vec3 side = toCamera.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : UP.cross(toCamera).normalize();
        side = side.scale(Math.max(halfWidth, MIN_ANGLE * middle.distanceTo(camera) / 2));
        Vec3 bottom = feet.add(0, -.05, 0), top = feet.add(0, height, 0);
        float low = a * near(bottom, camera), high = a * near(top, camera);
        emit(out, view, camera, bottom.subtract(side), 0, 0, rgb, low);
        emit(out, view, camera, bottom.add(side), 1, 0, rgb, low);
        emit(out, view, camera, top.add(side), 1, 1, rgb, high);
        emit(out, view, camera, top.subtract(side), 0, 1, rgb, high);
    }

    private static void groundQuad(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, float half, float spin,
                                   float alpha, int rgb) {
        if (half <= .01f || alpha <= .005f) return;
        float a = alpha * near(center, camera);
        Vec3 ex = new Vec3(Math.cos(spin), 0, Math.sin(spin)).scale(half);
        Vec3 ez = new Vec3(-Math.sin(spin), 0, Math.cos(spin)).scale(half);
        emit(out, view, camera, center.subtract(ex).subtract(ez), 0, 0, rgb, a);
        emit(out, view, camera, center.add(ex).subtract(ez), 1, 0, rgb, a);
        emit(out, view, camera, center.add(ex).add(ez), 1, 1, rgb, a);
        emit(out, view, camera, center.subtract(ex).add(ez), 0, 1, rgb, a);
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
            if (s.lengthSqr() < 1e-10) s = tangent.cross(UP);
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

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
