package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import java.util.List;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I07 斥退咒 / I08 牵引咒（第01轮重做）。服务端伤害成功后发 STRIKE：a = 目标原胸口，b = a + 目标实际位移；
 * 位移为零（击退抗性满、撞墙）时只画细束。飓墨全加色（gust_lance）。
 * <ul>
 *   <li>细束（模式 0，4t）：出手点 → 目标胸口，1.5t 伸到，全宽 .07，白芯沿线向目标流动；1.5t 起淡出。</li>
 *   <li>斥退推波（模式 1，6t）：原胸口处朝推出方向的前半圆，半径 .3 → 1.2，alpha .75 → 0；
 *       细节 &gt; .5 再加一片竖直半圆，成十字截面，从正后方看也不会压成一条线。</li>
 *   <li>牵引箭纹（模式 2，8t）：3 枚 V 形箭纹，间距 .8，从目标沿连线推向施法者，始终正对相机；离出手点 .5 格内淡出。</li>
 *   <li>风线（模式 3，10t）：沿目标胸口实际轨迹画两条断续风纹（细节 ≤ .5 一条），旧端淡、新端粗。</li>
 * </ul>
 * 目标脱离（超出 8 格或死亡）后与原写法一样只留细束。
 * 着色器不可用时返回 false，{@link AncientStrikeVisual} 回到原 ribbon / arc / chevrons / windLines。
 */
final class AncientGustStrikeVisual {
    private static final float BEAM_LIFE = 4, WAVE_LIFE = 6, CHEVRON_LIFE = 8, TRAIL_LIFE = 10;

    private AncientGustStrikeVisual() { }

    /**
     * outlet 为世界坐标，可为 null（施法者不可见）；path 为目标胸口的世界坐标轨迹（旧 → 新，已去重并接上当前胸口）；
     * moving = 目标确有位移且未脱离。
     */
    static boolean render(PostCompositeLayer.Frame frame, MultiBufferSource buffers, AncientSpellFx event, Vec3 outlet,
                          List<Vec3> path, boolean moving, float targetWidth, float age, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.GUST_LANCE)) return false;
        if (age < 0) return true;
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        Vec3 impact = event.a();
        if (outlet != null && age < BEAM_LIFE && outlet.distanceToSqr(impact) > 1e-6)
            beam(buffers, view, camera, outlet, impact, age, ink);
        if (!moving) return true;
        Vec3 shift = event.b().subtract(impact);
        Vec3 axis = new Vec3(shift.x, 0, shift.z);
        if (axis.lengthSqr() < 1e-8) return true;
        axis = axis.normalize();
        if (event.spell() == AncientSpell.REPULSE && age < WAVE_LIFE)
            wave(buffers, view, camera, impact, axis, age, detail, ink);
        else if (event.spell() == AncientSpell.PULL && age < CHEVRON_LIFE && outlet != null)
            chevrons(buffers, view, camera, impact, outlet, age, ink);
        if (age < TRAIL_LIFE) streaks(buffers, view, camera, path, side(axis), targetWidth, age, detail, ink);
        return true;
    }

    private static void beam(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 outlet, Vec3 impact, float age,
                             int ink) {
        float reach = smooth(age / 1.5f);
        float fade = 1 - smooth((age - 1.5f) / (BEAM_LIFE - 1.5f));
        Vec3 tip = outlet.lerp(impact, reach);
        int n = 10;
        Vec3[] points = new Vec3[n + 1];
        float[] alphas = new float[n + 1], widths = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            float s = (float) i / n;
            points[i] = outlet.lerp(tip, s);
            alphas[i] = .9f * fade * smooth(s / .12f);
            widths[i] = .07f * (1 - .4f * smooth((s - .85f) / .15f));
        }
        ribbon(buffer(buffers, ForbiddenVisualMaterials.GUST_BEAM), view, camera, points, alphas, widths, ink);
    }

    private static void wave(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 impact, Vec3 axis, float age,
                             float detail, int ink) {
        float s = smooth(age / WAVE_LIFE);
        float r = .3f + .9f * s;
        float a = .75f * (1 - s) * smooth(age);
        VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.GUST_WAVE);
        Vec3 center = impact.add(axis.scale(.1));
        panel(out, view, camera, center, side(axis).scale(r), axis.scale(r), a, ink);
        if (detail > .5f) panel(out, view, camera, center, UP.scale(r * .75), axis.scale(r), a * .7f, ink);
    }

    private static void chevrons(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 impact, Vec3 outlet,
                                 float age, int ink) {
        Vec3 toward = outlet.subtract(impact);
        double distance = toward.length();
        if (distance < .2) return;
        toward = toward.scale(1 / distance);
        VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.GUST_CHEVRON);
        for (int index = 0; index < 3; index++) {
            double along = (distance + 1.6) * age / CHEVRON_LIFE - .8 * index;
            if (along < 0 || along > distance) continue;
            Vec3 at = impact.add(toward.scale(along));
            Vec3 across = toward.cross(camera.subtract(at));
            across = across.lengthSqr() < 1e-8 ? side(toward) : across.normalize();
            float edge = smooth((float) along / .3f) * (1 - smooth((float) (along - (distance - .5)) / .5f));
            panel(out, view, camera, at, across.scale(.2), toward.scale(.16), .9f * edge * (1 - .4f * age / CHEVRON_LIFE),
                    ink);
        }
    }

    private static void streaks(MultiBufferSource buffers, Matrix4f view, Vec3 camera, List<Vec3> path, Vec3 flank,
                                float targetWidth, float age, float detail, int ink) {
        int n = path.size() - 1;
        if (n < 1) return;
        float alpha = .7f * (1 - age / TRAIL_LIFE);
        double spread = Math.max(.18, targetWidth * .4);
        int pale = mix(ink, 0xFFFFFF, .45f);
        int lines = detail <= .5f ? 1 : 2;
        VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.GUST_STREAK);
        for (int line = 0; line < lines; line++) {
            Vec3 offset = lines == 1 ? Vec3.ZERO
                    : flank.scale(line == 0 ? spread : -spread).add(0, line == 0 ? .08 : -.08, 0);
            Vec3[] points = new Vec3[n + 1];
            float[] alphas = new float[n + 1], widths = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                float s = (float) i / n;
                points[i] = path.get(i).add(offset);
                alphas[i] = alpha * smooth(s / .6f);
                widths[i] = .03f + .03f * s;
            }
            ribbon(out, view, camera, points, alphas, widths, line == 0 ? ink : pale);
        }
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
