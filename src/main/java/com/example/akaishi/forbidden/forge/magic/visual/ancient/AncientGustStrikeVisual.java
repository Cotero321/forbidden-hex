package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import java.util.List;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * The strike packet carries the pre-move chest and its actual displacement. Only a real move
 * opens a pressure front or pulls the two strands back towards the wand.
 */
final class AncientGustStrikeVisual {
    private static final float BEAM_LIFE = 4, WAVE_LIFE = 6, PULL_LIFE = 8, TRAIL_LIFE = 10;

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
        Matrix4f view = frame.poseStack().last().pose();
        Vec3 impact = event.a();
        if (outlet != null && age < BEAM_LIFE && outlet.distanceToSqr(impact) > 1e-6)
            beam(buffers, view, camera, outlet, impact, age, ink);
        Vec3 shift = event.b().subtract(impact);
        float half = Math.max(.33f, Math.min(.92f, targetWidth * .57f));
        if (!moving) {
            if (shift.lengthSqr() <= 1e-8 && outlet != null && age < BEAM_LIFE)
                recoil(buffers, view, camera, impact, outlet, half, age, ink);
            return true;
        }
        Vec3 axis = shift.normalize();
        if (event.spell() == AncientSpell.REPULSE && age < WAVE_LIFE)
            wave(buffers, view, camera, impact, event.b(), axis, half, age, ink);
        else if (event.spell() == AncientSpell.PULL && age < PULL_LIFE && outlet != null)
            pull(buffers, view, camera, impact, outlet, half, age, detail, ink);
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

    private static void recoil(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 impact, Vec3 outlet,
                               float half, float age, int ink) {
        Vec3 axis = impact.subtract(outlet).normalize();
        if (axis.lengthSqr() < .5) return;
        float close = smooth((age - 1) / 3);
        Vec3 at = impact.subtract(axis.scale(half + .06 + .12 * close));
        Vec3 upright = side(axis).cross(axis);
        Vec3 across = axis.cross(camera.subtract(impact)).normalize();
        if (across.lengthSqr() < .1) across = upright;
        panel(buffer(buffers, ForbiddenVisualMaterials.GUST_WAVE), view, camera, at,
                across.scale(half * (1.55 - close)), axis.scale(-.27 * (1 - close)),
                .87f * smooth(age) * (1 - close), ink);
    }

    private static void wave(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 impact, Vec3 end, Vec3 axis,
                             float half, float age, int ink) {
        float travel = smooth((age - .35f) / 4.1f);
        float alpha = smooth(age / .85f) * (1 - smooth((age - 2.2f) / (WAVE_LIFE - 2.2f)));
        if (alpha <= .01f) return;
        Vec3 front = impact.lerp(end, travel);
        Vec3 across = side(axis), up = across.cross(axis);
        float radius = half * 1.24f + .7f * smooth(age / 5);
        double bend = Math.min(.56, impact.distanceTo(end) * .44);
        panel(buffer(buffers, ForbiddenVisualMaterials.GUST_WAVE), view, camera, front.subtract(axis.scale(bend)),
                up.scale(radius), axis.scale(bend), .56f * alpha, ink);
        // Swing three crescents out from the moving pressure front, keeping its axis open.
        VertexConsumer out = AncientPrism.glass(buffers);
        float peel = smooth((age - 1.1f) / 4.9f);
        float lift = .4f + .6f * smooth(age / 1.75f);
        int color = VisualMath.mixRgb(ink, 0xD2F9FF, .48f);
        for (int wing = 0; wing < 3; wing++) {
            double angle = wing * (2 * Math.PI / 3) + .65 * peel;
            Vec3 radial = across.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 tangent = radial.cross(axis);
            Vec3 pos = front.add(radial.scale(radius * (.62 + .26 * peel)))
                    .subtract(axis.scale(bend * (.46 - .27 * peel)));
            Vec3 edge = radial.scale(.86 - .26 * peel).add(axis.scale(.39 + .51 * peel)).normalize();
            AncientPrism.GALE.plane(out, view, camera, pos, edge.scale(.69 * radius * lift),
                    tangent.scale(.88 * radius * lift), alpha, color);
        }
    }

    private static void pull(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 impact, Vec3 outlet,
                             float half, float age, float detail, int ink) {
        Vec3 toward = outlet.subtract(impact);
        double length = toward.length();
        if (length < .2) return;
        float front = smooth(age / PULL_LIFE);
        float back = smooth((age - 2.4f) / (PULL_LIFE - 2.4f));
        if (front <= back) return;
        Vec3 axis = toward.scale(1 / length);
        Vec3 side = side(axis), up = side.cross(axis);
        VertexConsumer out = buffer(buffers, ForbiddenVisualMaterials.GUST_BEAM);
        int n = detail > .5f ? 9 : 5;
        Vec3[] points = new Vec3[n + 1];
        float[] alphas = new float[n + 1], widths = new float[n + 1];
        for (int sign = -1; sign <= 1; sign += 2) {
            for (int i = 0; i <= n; i++) {
                float t = (float) i / n, u = back + (front - back) * t;
                double angle = .57 + u * 3.8 + age * .14;
                double spread = sign * half * (1 - u) * (1.45 - .76 * t * t);
                points[i] = impact.lerp(outlet, u).add(side.scale(Math.cos(angle) * spread))
                        .add(up.scale(Math.sin(angle) * spread));
                alphas[i] = smooth(age) * smooth(t * 3) * (1 - smooth((u - .84f) / .16f));
                widths[i] = .025f + .071f * t;
            }
            ribbon(out, view, camera, points, alphas, widths, ink);
        }
        // Hook the leading ends of both ribbons. The last span rolls shut at the real tip.
        float alpha = smooth(age / 1.25f) * (1 - smooth((front - .73f) / .26f));
        if (alpha <= .01f) return;
        var hooks = AncientPrism.glass(buffers);
        float radius = Math.min(.56f, half * 1.23f) * (1 - .59f * front);
        double turn = .57 + front * 3.8 + age * .14;
        Vec3 radial = side.scale(Math.cos(turn)).add(up.scale(Math.sin(turn)));
        Vec3 head = impact.lerp(outlet, front);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 at = head.add(radial.scale(sign * half * (1 - front) * .69));
            Matrix4f hook = AncientPrism.face(view, camera, at).rotateZ((float) turn + (sign < 0 ? 3.14159f : 0f));
            AncientPrism.CROOK.stamp(hooks, hook, radius, alpha * near(at, camera),
                    VisualMath.mixRgb(ink, 0xBAEFFF, sign < 0 ? .72f : .39f));
        }
    }

    private static void streaks(MultiBufferSource buffers, Matrix4f view, Vec3 camera, List<Vec3> path, Vec3 flank,
                                float targetWidth, float age, float detail, int ink) {
        int n = path.size() - 1;
        if (n < 1) return;
        float alpha = .7f * (1 - age / TRAIL_LIFE);
        double spread = Math.max(.18, targetWidth * .4);
        int pale = VisualMath.mixRgb(ink, 0xFFFFFF, .45f);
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
}
