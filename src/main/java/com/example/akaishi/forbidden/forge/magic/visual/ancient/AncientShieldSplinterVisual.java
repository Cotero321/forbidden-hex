package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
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
 * II11 碎盾连刺（第01轮重做）：壤墨石刺 ×3。
 *
 * <p>服务端每 4t 一刺、共 3 刺，每刺单独一个实例（Cue.SPLINTER / PULSE）：a = 施法者眼位，b = 目标中心，
 * targetId = 目标，p0 = 第几刺（0..2），p1 = 目标是否举盾。本类只读这些。
 * 时序（每刺 11t）：刺 2t 自法杖出口伸出（左右交替偏移 ±.15 同前），刺尖跟随目标当前位置；
 * 2t 起命中：非加色放射裂纹 + 参差冲击小环；第三刺更粗、多一圈大冲击环，6 颗石片沿用原粒子；
 * 举盾时刺停在盾面前，盾面贴蜂窝 + 放射碎裂的护盾命中贴片（不画裂纹）。
 *
 * <p>暗墨特例：刺体与裂纹走 SHADER_ALPHA 非加色，亮边、冲击环、盾面贴片走加色。所有层离相机 .5–2 格淡入。
 * 回退：着色器不可用时整件交给原 {@link AncientFieldActionVisuals} 实例，画面同第01轮前（4t）；石片两条路径相同。
 * 预算：细节 ≤ .5 无亮边、无大冲击环。
 */
final class AncientShieldSplinterVisual implements AncientFxDirector.Effect {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int LIFE = 11;
    private static final float EXTEND = 2f;
    private static final float RING_UV = .85f;
    private static final float MIN_ANGLE = .0045f;
    private static final int GLINT = 0xFFD9A0;

    private final AncientFieldActionVisuals fallback = new AncientFieldActionVisuals();
    private AncientSpellFx event;
    private int ink = 0x8C6239;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        fallback.onEvent(level, next);
        if (next.phase() != AncientSpellFx.Phase.PULSE || Cue.from(next.flags()) != Cue.SPLINTER) return;
        event = next;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        // 第三刺的 6 颗石片沿用原实例的粒子逻辑。
        fallback.tick(level);
        return level.getGameTime() - event.worldTick() < LIFE;
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.SHIELD_SPLINTER)) {
            fallback.render(level, frame, buffers);
            return;
        }
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial;
        if (age < 0 || age >= LIFE) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        int stab = Math.round(event.p0());
        boolean third = stab >= 2, shielded = event.p1() > 0;

        // 目标：跟随当前位置；目标不在时用服务端发包时的中心。
        Vec3 end = event.b();
        double reach = .3;
        if (level.getEntity(event.targetId()) instanceof LivingEntity target && target.isAlive()) {
            end = target.getPosition(partial).add(0, target.getBbHeight() / 2, 0);
            reach = target.getBbWidth() / 2;
        }
        Vec3 outlet = event.a();
        if (level.getEntity(event.casterId()) instanceof LivingEntity caster) {
            Vec3 tip = FxAnchor.outlet(level, caster, event.hand(), frame.poseStack(), frame.projection(),
                    camera, partial);
            if (tip != null) outlet = tip;
        }
        Vec3 path = end.subtract(outlet);
        if (path.lengthSqr() < 1e-4) return;
        Vec3 root = outlet.add(AncientFieldBrush.side(path.normalize()).scale(stab == 1 ? -.15 : .15));
        Vec3 toTarget = end.subtract(root);
        double distance = toTarget.length();
        if (distance < .05) return;
        Vec3 dir = toTarget.scale(1 / distance);
        double surface = distance - reach;
        Vec3 hit = root.add(dir.scale(Math.max(.2, surface - .03)));
        Vec3 plane = root.add(dir.scale(Math.max(.2, surface - .2)));
        double stop = Math.max(.2, shielded ? surface - .22 : surface + reach * .35);

        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        float spin = (float) (event.instance() * .53);
        float out = smooth((age + .5f) / (EXTEND + .5f));
        Vec3 tip = root.add(dir.scale(stop * out));
        float body = .95f * (1 - smooth((age - 5) / 5));
        float width = third ? .17f : .11f;
        float t = age - EXTEND;
        int glint = mix(ink, GLINT, .45f);

        // 1) 非加色：石质刺体、命中裂纹（举盾时不画裂纹）。
        spike(buffers.getBuffer(material(ForbiddenVisualMaterials.SPLINTER_BODY)), view, camera, root, tip, width,
                body, ink);
        if (t >= 0 && !shielded) facing(buffers.getBuffer(material(ForbiddenVisualMaterials.SPLINTER_CRACK)), view,
                camera, hit, third ? .45f : .32f, spin, .85f * smooth(t / .5f) * (1 - smooth((t - 4) / 5)), ink);

        // 2) 加色：暖色亮边、冲击环、盾面贴片。
        if (detail > .5f) spike(buffers.getBuffer(material(ForbiddenVisualMaterials.SPLINTER_RIM)), view, camera,
                root, tip, width * 1.35f, .7f * body, glint);
        if (t < 0) return;
        Vec3 impact = shielded ? plane : hit;
        facing(buffers.getBuffer(material(ForbiddenVisualMaterials.SPLINTER_RING)), view, camera, impact,
                (.12f + .33f * smooth(t / 3)) * (third ? 1.3f : 1f) / RING_UV, spin,
                .8f * smooth(t / .3f) * (1 - smooth((t - 1) / 3)), glint);
        if (third && detail > .5f) facing(buffers.getBuffer(material(ForbiddenVisualMaterials.SPLINTER_RING)), view,
                camera, impact, (.3f + smooth(t / 5)) / RING_UV, -spin,
                .65f * smooth(t / .3f) * (1 - smooth((t - 2) / 4)), glint);
        if (shielded) quad(buffers.getBuffer(material(ForbiddenVisualMaterials.SPLINTER_SHIELD)), view, camera, plane,
                dir.scale(-1), (float) Math.max(.45, reach + .2), spin,
                .9f * smooth(t / .4f) * (1 - smooth((t - 2) / 5)), glint);
    }

    // ==================== 几何 ====================

    /** 锥刺：面向相机的分段条带，U = 根 0 到尖 1，V = 横向 0..1；宽度自根向尖收到 0，远处不细于约 1 像素。 */
    private static void spike(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 root, Vec3 tip, float width,
                              float alpha, int rgb) {
        if (alpha <= .005f) return;
        Vec3 axis = tip.subtract(root);
        if (axis.lengthSqr() < 1e-6) return;
        int segments = 6;
        Vec3 previous = null, previousSide = null;
        float previousU = 0, previousAlpha = 0;
        for (int i = 0; i <= segments; i++) {
            float f = (float) i / segments;
            Vec3 point = root.add(axis.scale(f));
            Vec3 s = axis.cross(camera.subtract(point));
            if (s.lengthSqr() < 1e-10) s = axis.cross(UP);
            if (s.lengthSqr() < 1e-10) s = new Vec3(1, 0, 0);
            float half = width * (float) Math.pow(1 - f, .8) / 2;
            if (i < segments) half = Math.max(half, MIN_ANGLE * (float) point.distanceTo(camera) / 2);
            s = s.normalize().scale(half);
            float a = alpha * near(point, camera) * smooth(f / .08f + .4f);
            if (previous != null) {
                emit(out, view, camera, previous.subtract(previousSide), previousU, 0, rgb, previousAlpha);
                emit(out, view, camera, previous.add(previousSide), previousU, 1, rgb, previousAlpha);
                emit(out, view, camera, point.add(s), f, 1, rgb, a);
                emit(out, view, camera, point.subtract(s), f, 0, rgb, a);
            }
            previous = point;
            previousSide = s;
            previousU = f;
            previousAlpha = a;
        }
    }

    /** 面向相机的方片，UV 0..1，可绕视线旋转。 */
    private static void facing(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, float half, float spin,
                               float alpha, int rgb) {
        quad(out, view, camera, center, camera.subtract(center), half, spin, alpha, rgb);
    }

    /** 以 normal 为法线的方片，UV 0..1，绕法线旋转 spin。 */
    private static void quad(VertexConsumer out, Matrix4f view, Vec3 camera, Vec3 center, Vec3 normal, float half,
                             float spin, float alpha, int rgb) {
        if (half <= .01f || alpha <= .005f || normal.lengthSqr() < 1e-8) return;
        float a = alpha * near(center, camera);
        if (a <= .005f) return;
        Vec3 n = normal.normalize();
        Vec3 right = n.cross(UP);
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(n).normalize();
        double c = Math.cos(spin), s = Math.sin(spin);
        Vec3 ex = right.scale(c).add(up.scale(s)).scale(half);
        Vec3 ey = up.scale(c).subtract(right.scale(s)).scale(half);
        emit(out, view, camera, center.subtract(ex).subtract(ey), 0, 0, rgb, a);
        emit(out, view, camera, center.add(ex).subtract(ey), 1, 0, rgb, a);
        emit(out, view, camera, center.add(ex).add(ey), 1, 1, rgb, a);
        emit(out, view, camera, center.subtract(ex).add(ey), 0, 1, rgb, a);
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

    private static int mix(int from, int to, float k) {
        int r = Math.round(Mth.lerp(k, from >> 16 & 255, to >> 16 & 255));
        int g = Math.round(Mth.lerp(k, from >> 8 & 255, to >> 8 & 255));
        int b = Math.round(Mth.lerp(k, from & 255, to & 255));
        return r << 16 | g << 8 | b;
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
