package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * IV15 瓦解射线（第01轮重做）。
 *
 * <p>层次：着色器束体（亮芯 + 撕裂束鞘 + 外流亮纹，每次脉冲一道前沿）→ 双螺旋细丝 → 杖端法印 → 命中瓦解点。
 * 束体只读服务端 PULSE 的起止点、命中标记与 12° 转向结果，不自行推算命中或伤害。
 *
 * 不可用时束体回到原版双层管体，法印与命中点改用原版发光几何，螺旋两条路径共用原版发光条带。
 *
 * <p>预算：细节 ≤ .5 只留束体、法印、命中点；&lt; .72 螺旋只画一条；碎屑与沿束光点按细节减半或省略。
 */
final class AncientDisintegrationVisual implements AncientFxDirector.GraphEffect {
    private static final int HOT = 0xF2EEFF;
    private static final int WHITE = 0xFFFFFF;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final double TAU = Math.PI * 2;
    /** 每次脉冲的亮前沿从杖端走到命中点所用的 tick 数 */
    private static final float FRONT_TICKS = 3f;
    /** 停止后束体收回、整体淡出的 tick 数 */
    private static final float CLOSE_TICKS = 6f;
    /** 条带最小张角（米/米），远处不细于约 1 像素 */
    private static final float MIN_ANGLE = .0045f;
    /** 服务端整段 50 tick、每 5 tick 一次脉冲，共 10 次 */
    private static final int MAX_PULSES = 10;

    private AncientSpellFx pulse;
    private FxFeedback.Assembly assembly;
    private Vec3 previousAxis;
    private long stop = Long.MAX_VALUE;
    private long emitted = Long.MIN_VALUE;
    private Vec3 source;
    private long firstPulse = Long.MIN_VALUE;
    private int pulses;
    private int ink = 0x7A6FE8;

    private interface Path { Vec3 at(double t); }
    private interface Shade { float at(double t); }

    @Override
    public boolean fadeOnStop() { return true; }

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx event) {
        if (event.phase() == AncientSpellFx.Phase.STOP || event.phase() == AncientSpellFx.Phase.END) {
            stop = Math.min(stop, Math.min(event.worldTick(), level.getGameTime()));
        } else if (event.phase() == AncientSpellFx.Phase.PULSE && stop == Long.MAX_VALUE) {
            previousAxis = pulse == null ? null : pulse.b().subtract(pulse.a()).normalize();
            pulse = event;
            pulses = Math.min(pulses + 1, MAX_PULSES);
            if (firstPulse == Long.MIN_VALUE) {
                firstPulse = event.worldTick();
                assembly = FxFeedback.Assembly.capture(level, event);
            }
            ink = MagicInkTable.get(event.spell().ink()).rgb();
        }
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (pulse == null) return false;
        long now = level.getGameTime();
        if (now >= expiry() + (long) CLOSE_TICKS) return false;
        if (stop != Long.MAX_VALUE || now >= expiry() || now < pulse.worldTick() || emitted == now) return true;
        emitted = now;
        if (now != pulse.worldTick()) return true;
        Vec3 point = pulse.b();
        float detail = ClientVisualBudget.detailScale(level, point);
        if (AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_ABYSSAL_VERDICT)) return true;
        if ((pulse.flags() & 1) != 0) {
            int count = detail <= .5f ? 0 : detail < 1 ? 2 : 4;
            if (count > 0) {
                AkaishiMagicParticles.trail(level, pulse.spell().source(), pulse.spell().ink(), SpellCarrierForm.BEAM,
                        ink, point.x, point.y, point.z, count, .12);
            }
        }
        if (detail >= 1) {
            // 沿束飘散的光点：位置按实例与脉冲序号确定，不在渲染帧里抽随机数。
            Vec3 delta = pulse.b().subtract(pulse.a());
            for (int k = 0; k < 3; k++) {
                double t = .15 + .8 * fract(pulse.instance() * .618 + pulses * .37 + k * .29);
                Vec3 at = pulse.a().add(delta.scale(t));
                double angle = (pulse.instance() + pulses * 3 + k) * 2.39996;
                AkaishiMagicParticles.photon(level, ink, at.x, at.y, at.z,
                        .04 * Math.cos(angle), .02, .04 * Math.sin(angle), .06f, 1);
            }
        }
        return true;
    }

    private long expiry() { return Math.min(stop, pulse.worldTick() + (int) pulse.p0() + 2); }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (pulse == null) return;
        float partial = frame.partialTick();
        double now = level.getGameTime() + partial;
        float age = (float) (now - pulse.worldTick());
        float closing = Mth.clamp((float) (now - expiry()) / CLOSE_TICKS, 0, 1);
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, pulse.nearest(camera));
        if (age < 0 || closing >= 1 || detail <= 0) return;

        boolean feeding = stop == Long.MAX_VALUE && now < expiry();
        if (feeding) source = assembly == null ? null : assembly.sample(level, pulse, frame);
        if (source == null) return;
        var minecraft = Minecraft.getInstance();
        boolean firstPerson = minecraft.player != null && minecraft.player.getId() == pulse.casterId()
                && minecraft.getCameraEntity() == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        Vec3 delta = steered(age).subtract(source).scale(1 - FxEnvelope.smooth((closing - .5f) * 2));
        double length = delta.length();
        if (length < .05) return;
        Vec3 axis = delta.scale(1 / length);
        Vec3 tip = source.add(delta);

        float fade = 1 - FxEnvelope.smooth(closing);
        float open = FxEnvelope.smooth((float) (now - firstPulse) / 4f);
        float charge = Mth.clamp((pulses - 1) / (float) (MAX_PULSES - 1), 0, 1);
        float kick = 1 + .35f * (1 - FxEnvelope.smooth(age / 3f));
        float front = age / FRONT_TICKS;
        int body = mix(ink, HOT, .12f + .22f * charge);
        boolean contact = (pulse.flags() & 1) != 0;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        pass.material(ForbiddenVisualMaterials.DISINTEGRATION_BEAM,
                out -> beam(out, view, camera, source, delta, length, body, open, fade, charge, kick, front));
        if (detail > .5f) {
            float radius = (.2f + .06f * charge) * open;
            pass.facets(out -> helix(out, view, camera, source, delta, length, now, .6f * fade * open, radius, detail));
        }
        float sigilSize = (firstPerson ? .2f : .34f) * open * fade * (1 + .08f * (float) Math.sin(now * .6));
        pass.material(ForbiddenVisualMaterials.DISINTEGRATION_SIGIL,
                out -> sigil(out, view, camera, source, axis, sigilSize, .85f * fade * open, now));
        if (feeding && contact) {
            pass.facets(out -> AncientTempest.unmake(AncientInlay.at(out, view, camera, tip, detail), axis,
                    now - firstPulse, charge, open * fade, body));
            Vec3 toCamera = camera.subtract(tip);
            Vec3 at = toCamera.lengthSqr() > 1e-4 ? tip.add(toCamera.normalize().scale(.12)) : tip;
            float size = (.5f + .18f * charge) * fade;
            float alpha = fade * (.6f + .4f * FxEnvelope.pop(age, 1, 3));
            pass.material(ForbiddenVisualMaterials.DISINTEGRATION_IMPACT,
                    out -> impact(out, view, frame.camera().rotation(), camera, at, size, alpha));
        }
    }

    /** 在上一脉冲轴与本脉冲轴之间按球面插值，表现服务端每次 ≤12° 的转向；长度沿用本脉冲。 */
    private Vec3 steered(float age) {
        Vec3 delta = pulse.b().subtract(pulse.a());
        double length = delta.length();
        if (length < .002 || previousAxis == null || previousAxis.lengthSqr() < .5) return pulse.b();
        Vec3 axis = delta.scale(1 / length);
        double angle = Math.acos(Mth.clamp(previousAxis.dot(axis), -1d, 1d));
        if (angle <= 1e-5 || angle >= Math.PI - 1e-5) return pulse.b();
        double step = FxEnvelope.smooth(age / Math.max(1f, pulse.p0()));
        Vec3 direction = previousAxis.scale(Math.sin((1 - step) * angle)).add(axis.scale(Math.sin(step * angle)))
                .scale(1 / Math.sin(angle));
        return pulse.a().add(direction.scale(length));
    }

    // ==================== 束体 ====================

    private void beam(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 source, Vec3 delta, double length,
                      int rgb, float open, float fade, float charge, float kick, float front) {
        int steps = Mth.clamp(Mth.ceil(length / .4), 6, 80);
        float width = (1f + .3f * charge) * open * fade * (1 + .12f * (kick - 1));
        float base = .8f * fade * open;
        Path line = t -> source.add(delta.scale(t));
        ribbon(out, view, camera, line, steps, width, rgb,
                t -> base * smooth((float) (t * length / .3)) * (.85f + .15f * kick),
                t -> .15f * charge + frontGlow(t, front));
    }

    private static float frontGlow(double t, float front) {
        return front <= 1.2f ? .85f * gauss(t, front, .07) : 0;
    }

    // ==================== 双螺旋 ====================

    private void helix(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 source, Vec3 delta, double length,
                       double now, float alpha, float radius, float detail) {
        if (alpha <= .01f || radius <= .005f) return;
        Vec3 axis = delta.scale(1 / length);
        Vec3 n1 = axis.cross(Math.abs(axis.y) > .94 ? new Vec3(1, 0, 0) : UP).normalize();
        Vec3 n2 = axis.cross(n1);
        int steps = Mth.clamp(Mth.ceil(length / .15), 12, 200);
        int strands = detail > .72f ? 2 : 1;
        double spin = now * .32;
        int rgb = mix(ink, HOT, .35f);
        for (int strand = 0; strand < strands; strand++) {
            double phase = strand * Math.PI;
            Path path = t -> {
                Vec3 base = source.add(delta.scale(t));
                double theta = TAU * (length * t / 1.7) - spin + phase;
                double taper = radius * smooth((float) (t * length / 1.2)) * smooth((float) ((1 - t) * length / .6));
                return base.add(n1.scale(taper * Math.cos(theta))).add(n2.scale(taper * Math.sin(theta)));
            };
            ribbon(out, view, camera, path, steps, .045f, rgb,
                    t -> alpha, t -> .25f);
        }
    }

    // ==================== 杖端法印 ====================

    private void sigil(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 at, Vec3 axis, float size,
                       float alpha, double now) {
        if (size <= .01f || alpha <= .01f) return;
        // 盘面朝向相机所在的一侧，第三人称从背后看也是正面。
        Vec3 facing = axis.dot(camera.subtract(at)) >= 0 ? axis : axis.scale(-1);
        Vec3 offset = at.subtract(camera);
        Matrix4f matrix = new Matrix4f(view).translate((float) offset.x, (float) offset.y, (float) offset.z)
                .rotate(new Quaternionf().rotationTo(0f, 0f, 1f, (float) facing.x, (float) facing.y, (float) facing.z))
                .rotateZ((float) (now * .09));
        EnergyGeometry.texturedQuad(out, matrix, size, alpha, red(ink), green(ink), blue(ink));
    }

    // ==================== 命中瓦解点 ====================

    private void impact(EnergyGeometry.Sink out, Matrix4f view, Quaternionf cameraRotation, Vec3 camera, Vec3 at,
                        float size, float alpha) {
        if (size <= .01f || alpha <= .01f) return;
        Vec3 offset = at.subtract(camera);
        Matrix4f matrix = new Matrix4f(view).translate((float) offset.x, (float) offset.y, (float) offset.z)
                .rotate(cameraRotation);
        EnergyGeometry.texturedQuad(out, matrix, size, alpha, red(ink), green(ink), blue(ink));
    }

    // ==================== 条带与工具 ====================

    /** 面向相机的条带；U = 沿路径的米数，V = 横向 0..1。 */
    private static void ribbon(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Path path, int steps, float width,
                               int rgb, Shade alpha, Shade light) {
        Vec3[] points = new Vec3[steps + 1];
        for (int index = 0; index <= steps; index++) points[index] = path.at((double) index / steps);
        Vec3 previous = null, previousSide = null;
        float previousU = 0, previousAlpha = 0;
        int previousRgb = rgb;
        double u = 0;
        for (int index = 0; index <= steps; index++) {
            Vec3 point = points[index];
            Vec3 tangent = points[Math.min(index + 1, steps)].subtract(points[Math.max(index - 1, 0)]);
            Vec3 side = tangent.cross(camera.subtract(point));
            if (side.lengthSqr() < 1e-10) side = tangent.cross(UP);
            if (side.lengthSqr() < 1e-10) side = new Vec3(1, 0, 0);
            side = side.normalize().scale(Math.max(width, MIN_ANGLE * point.distanceTo(camera)) / 2);
            if (index > 0) u += point.distanceTo(points[index - 1]);
            double t = (double) index / steps;
            float a = Mth.clamp(alpha.at(t), 0, 1);
            int tint = mix(rgb, WHITE, Mth.clamp(light.at(t), 0, 1));
            if (previous != null) {
                emit(out, view, camera, previous.subtract(previousSide), previousU, 0, previousRgb, previousAlpha);
                emit(out, view, camera, previous.add(previousSide), previousU, 1, previousRgb, previousAlpha);
                emit(out, view, camera, point.add(side), (float) u, 1, tint, a);
                emit(out, view, camera, point.subtract(side), (float) u, 0, tint, a);
            }
            previous = point;
            previousSide = side;
            previousU = (float) u;
            previousAlpha = a;
            previousRgb = tint;
        }
    }

    private static void emit(EnergyGeometry.Sink out, Matrix4f view, Vec3 camera, Vec3 point, float u, float v, int rgb,
                             float alpha) {
        EnergyGeometry.vertex(out, view, (float) (point.x - camera.x), (float) (point.y - camera.y),
                (float) (point.z - camera.z), u, v, red(rgb), green(rgb), blue(rgb), alpha);
    }

    private static float smooth(float x) {
        float t = Mth.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static float gauss(double x, double center, double sigma) {
        double d = (x - center) / sigma;
        return (float) Math.exp(-d * d);
    }

    private static double fract(double x) { return x - Math.floor(x); }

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
